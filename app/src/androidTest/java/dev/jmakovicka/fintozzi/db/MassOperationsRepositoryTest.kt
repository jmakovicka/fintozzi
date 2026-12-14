package dev.jmakovicka.fintozzi.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterCriteria
import dev.jmakovicka.fintozzi.data.repository.BlotterRepository
import dev.jmakovicka.fintozzi.data.repository.TransactionRepository
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.AttributeDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.RunningBalanceDao
import dev.jmakovicka.fintozzi.db.dao.TransactionAttributeDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Attribute
import dev.jmakovicka.fintozzi.db.entities.AttributeId
import dev.jmakovicka.fintozzi.db.entities.AttributeType
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionAttribute
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.di.AppModule
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import javax.inject.Inject
import kotlin.time.Instant

@RunWith(AndroidJUnit4::class)
@HiltAndroidTest
@UninstallModules(AppModule::class)
class MassOperationsRepositoryTest {

    @get:Rule
    var hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var db: MainDatabase

    @Inject
    lateinit var transactionRepository: TransactionRepository

    @Inject
    lateinit var blotterRepository: BlotterRepository

    @Inject
    lateinit var currencyDao: CurrencyDao

    @Inject
    lateinit var accountDao: AccountDao

    @Inject
    lateinit var categoryDao: CategoryDao

    @Inject
    lateinit var attributeDao: AttributeDao

    @Inject
    lateinit var transactionDao: TransactionDao

    @Inject
    lateinit var transactionAttributeDao: TransactionAttributeDao

    @Inject
    lateinit var runningBalanceDao: RunningBalanceDao

    private val t1 = Instant.fromEpochMilliseconds(1_700_000_000_000L)
    private val t2 = Instant.fromEpochMilliseconds(1_700_000_060_000L)
    private val t3 = Instant.fromEpochMilliseconds(1_700_000_120_000L)
    private val t4 = Instant.fromEpochMilliseconds(1_700_000_180_000L)

    @Before
    fun setup() {
        hiltRule.inject()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `mass update status resolves split children and deduplicates parents`() = runBlocking {
        val currencyId = CurrencyId(currencyDao.insert(Currency(name = "EUR", title = "Euro", symbol = "€")))
        val accountId = AccountId(
            accountDao.insert(Account(title = "Checking", creationDatetime = t1, currencyId = currencyId)),
        )
        val catA = CategoryId(categoryDao.insert(Category(title = "Food")))
        val catB = CategoryId(categoryDao.insert(Category(title = "Home")))

        val regularTx = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountId,
                categoryId = catA,
                fromAmount = Amount(-1000L),
                datetime = t1,
                status = TransactionStatus.UNRECONCILED,
            ),
        )
        val untouchedTx = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountId,
                categoryId = catB,
                fromAmount = Amount(-2000L),
                datetime = t2,
                status = TransactionStatus.UNRECONCILED,
            ),
        )
        val splitParent = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountId,
                fromAmount = Amount(-5000L),
                datetime = t3,
                status = TransactionStatus.UNRECONCILED,
            ),
            splits = listOf(
                Transaction(fromAccountId = accountId, categoryId = catA, fromAmount = Amount(-3000L), datetime = t3),
                Transaction(fromAccountId = accountId, categoryId = catB, fromAmount = Amount(-2000L), datetime = t3),
            ),
        )
        val splits = transactionDao.getSplitsForTransaction(splitParent.id)
        assertEquals(2, splits.size)

        // Passing both split children + regularTx should update 2 distinct parents (and both splits)
        val clearedCount = transactionRepository.massUpdateTransactionStatus(
            transactionIds = listOf(regularTx.id, splits[0].id, splits[1].id),
            status = TransactionStatus.CLEARED,
            now = t4,
        )
        assertEquals(2, clearedCount)

        assertEquals(TransactionStatus.CLEARED, transactionDao.getTransaction(regularTx.id)!!.status)
        assertEquals(TransactionStatus.CLEARED, transactionDao.getTransaction(splitParent.id)!!.status)
        transactionDao.getSplitsForTransaction(splitParent.id).forEach { split ->
            assertEquals(TransactionStatus.CLEARED, split.status)
        }
        assertEquals(TransactionStatus.UNRECONCILED, transactionDao.getTransaction(untouchedTx.id)!!.status)

        // Reconcile the split via one child ID
        val reconciledCount = transactionRepository.massUpdateTransactionStatus(
            transactionIds = listOf(splits[0].id),
            status = TransactionStatus.RECONCILED,
            now = t4,
        )
        assertEquals(1, reconciledCount)
        assertEquals(TransactionStatus.RECONCILED, transactionDao.getTransaction(splitParent.id)!!.status)
        transactionDao.getSplitsForTransaction(splitParent.id).forEach { split ->
            assertEquals(TransactionStatus.RECONCILED, split.status)
        }
    }

    @Test
    fun `mass delete removes splits attributes and rebuilds affected running balances`() = runBlocking {
        val currencyId = CurrencyId(currencyDao.insert(Currency(name = "EUR", title = "Euro", symbol = "€")))
        val checkingId = AccountId(
            accountDao.insert(Account(title = "Checking", creationDatetime = t1, currencyId = currencyId)),
        )
        val savingsId = AccountId(
            accountDao.insert(Account(title = "Savings", creationDatetime = t1, currencyId = currencyId)),
        )
        val untouchedAccId = AccountId(
            accountDao.insert(Account(title = "Cash", creationDatetime = t1, currencyId = currencyId)),
        )
        val catId = CategoryId(categoryDao.insert(Category(title = "Shopping")))
        val attrId = AttributeId(attributeDao.insert(Attribute(type = AttributeType.TEXT, title = "Note")))

        // Checking: +10_000 (t1), transfer -3_000 -> Savings +3_000 (t2), split -2_000 (t3), -1_000 (t4)
        val txDeposit = transactionDao.insertTransaction(
            Transaction(fromAccountId = checkingId, fromAmount = Amount(10_000L), datetime = t1),
        )
        val txTransfer = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = checkingId,
                toAccountId = savingsId,
                fromAmount = Amount(-3_000L),
                toAmount = Amount(3_000L),
                datetime = t2,
            ),
        )
        val txSplitParent = transactionDao.insertTransaction(
            Transaction(fromAccountId = checkingId, fromAmount = Amount(-2_000L), datetime = t3),
            splits = listOf(
                Transaction(fromAccountId = checkingId, categoryId = catId, fromAmount = Amount(-1_500L), datetime = t3),
                Transaction(fromAccountId = checkingId, categoryId = catId, fromAmount = Amount(-500L), datetime = t3),
            ),
        )
        val txSplitChildren = transactionDao.getSplitsForTransaction(txSplitParent.id)
        transactionAttributeDao.insertAll(
            TransactionAttribute(transactionId = txSplitChildren[0].id, attributeId = attrId, value = "receipt"),
        )
        val txFinal = transactionDao.insertTransaction(
            Transaction(fromAccountId = checkingId, categoryId = catId, fromAmount = Amount(-1_000L), datetime = t4),
        )
        val txUntouched = transactionDao.insertTransaction(
            Transaction(fromAccountId = untouchedAccId, fromAmount = Amount(5_000L), datetime = t1),
        )

        // Delete transfer + split (referenced via split child)
        val deletedCount = transactionRepository.massDeleteTransactions(
            listOf(txTransfer.id, txSplitChildren[0].id),
        )
        assertEquals(2, deletedCount)

        assertNull(transactionDao.getTransaction(txTransfer.id))
        assertNull(transactionDao.getTransaction(txSplitParent.id))
        assertTrue(transactionDao.getSplitsForTransaction(txSplitParent.id).isEmpty())
        assertTrue(transactionAttributeDao.getAll().isEmpty())
        assertNotNull(transactionDao.getTransaction(txDeposit.id))
        assertNotNull(transactionDao.getTransaction(txFinal.id))
        assertNotNull(transactionDao.getTransaction(txUntouched.id))

        // Checking remaining: +10_000 (t1), -1_000 (t4) -> total 9_000, lastDatetime = t4
        assertEquals(Amount(9_000L), accountDao.getTotalAmountForAccount(checkingId))
        assertEquals(t4, accountDao.getLastTransactionDatetimeForAccount(checkingId))
        val checkingBalances = runningBalanceDao.getForAccountOrderedUpTo(
            checkingId,
            Instant.fromEpochMilliseconds(Long.MAX_VALUE),
        )
        assertEquals(listOf(Amount(10_000L), Amount(9_000L)), checkingBalances.map { it.balance })

        // Savings remaining: none -> total 0, lastDatetime = null
        assertEquals(Amount.ZERO, accountDao.getTotalAmountForAccount(savingsId))
        assertNull(accountDao.getLastTransactionDatetimeForAccount(savingsId))
        assertTrue(
            runningBalanceDao.getForAccountOrderedUpTo(
                savingsId,
                Instant.fromEpochMilliseconds(Long.MAX_VALUE),
            ).isEmpty(),
        )

        // Untouched Cash account remains completely intact
        assertEquals(Amount(5_000L), accountDao.getTotalAmountForAccount(untouchedAccId))
        assertEquals(t1, accountDao.getLastTransactionDatetimeForAccount(untouchedAccId))
    }

    @Test
    fun `mass delete preserves surviving transfer-in split whose parent is on another account`() = runBlocking {
        val currencyId = CurrencyId(currencyDao.insert(Currency(name = "EUR", title = "Euro", symbol = "€")))
        val checkingId = AccountId(
            accountDao.insert(Account(title = "Checking", creationDatetime = t1, currencyId = currencyId)),
        )
        val savingsId = AccountId(
            accountDao.insert(Account(title = "Savings", creationDatetime = t1, currencyId = currencyId)),
        )
        val catId = CategoryId(categoryDao.insert(Category(title = "Fees")))

        // Savings starts with +10_000 at t1
        transactionDao.insertTransaction(
            Transaction(fromAccountId = savingsId, fromAmount = Amount(10_000L), datetime = t1),
        )
        // Checking has a split parent (+2_000) funded by a transfer-in split from Savings (-3_000 -> +3_000)
        // plus a -1_000 fee split on Checking at t2.
        val splitParent = transactionDao.insertTransaction(
            Transaction(fromAccountId = checkingId, fromAmount = Amount(2_000L), datetime = t2),
            splits = listOf(
                Transaction(
                    fromAccountId = savingsId,
                    toAccountId = checkingId,
                    fromAmount = Amount(-3_000L),
                    toAmount = Amount(3_000L),
                    datetime = t2,
                ),
                Transaction(
                    fromAccountId = checkingId,
                    categoryId = catId,
                    fromAmount = Amount(-1_000L),
                    datetime = t2,
                ),
            ),
        )
        // Unrelated Savings expense at t3
        val savingsExpense = transactionDao.insertTransaction(
            Transaction(fromAccountId = savingsId, categoryId = catId, fromAmount = Amount(-500L), datetime = t3),
        )

        assertEquals(Amount(2_000L), accountDao.getTotalAmountForAccount(checkingId))
        assertEquals(Amount(6_500L), accountDao.getTotalAmountForAccount(savingsId))

        // Mass-deleting only savingsExpense rebuilds ONLY Savings (Checking is not an affected account).
        // The surviving transfer-in split on Checking must still debit Savings by -3_000.
        assertEquals(1, transactionRepository.massDeleteTransactions(listOf(savingsExpense.id)))

        assertEquals(Amount(2_000L), accountDao.getTotalAmountForAccount(checkingId))
        assertEquals(Amount(7_000L), accountDao.getTotalAmountForAccount(savingsId))
        assertEquals(t2, accountDao.getLastTransactionDatetimeForAccount(savingsId))
        val savingsBalances = runningBalanceDao.getForAccountOrderedUpTo(
            savingsId,
            Instant.fromEpochMilliseconds(Long.MAX_VALUE),
        )
        assertEquals(listOf(Amount(10_000L), Amount(7_000L)), savingsBalances.map { it.balance })

        // Deleting the split parent afterwards must cleanly restore Savings back to +10_000 (not +13_000).
        transactionDao.deleteTransaction(splitParent)
        assertEquals(Amount.ZERO, accountDao.getTotalAmountForAccount(checkingId))
        assertEquals(Amount(10_000L), accountDao.getTotalAmountForAccount(savingsId))
    }

    @Test
    fun `get filtered blotter transaction IDs matches filter and expands splits`() = runBlocking {
        val currencyId = CurrencyId(currencyDao.insert(Currency(name = "EUR", title = "Euro", symbol = "€")))
        val accountId = AccountId(
            accountDao.insert(Account(title = "Wallet", creationDatetime = t1, currencyId = currencyId)),
        )
        val catFood = CategoryId(categoryDao.insert(Category(title = "Food")))
        val catOther = CategoryId(categoryDao.insert(Category(title = "Other")))

        val tx1 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountId,
                categoryId = catFood,
                fromAmount = Amount(-500L),
                datetime = t1,
                status = TransactionStatus.UNRECONCILED,
            ),
        )
        val tx2 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountId,
                categoryId = catOther,
                fromAmount = Amount(-800L),
                datetime = t2,
                status = TransactionStatus.CLEARED,
            ),
        )
        val splitParent = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountId,
                fromAmount = Amount(-1500L),
                datetime = t3,
                status = TransactionStatus.UNRECONCILED,
            ),
            splits = listOf(
                Transaction(fromAccountId = accountId, categoryId = catFood, fromAmount = Amount(-1000L), datetime = t3),
                Transaction(fromAccountId = accountId, categoryId = catOther, fromAmount = Amount(-500L), datetime = t3),
            ),
        )
        val foodSplitChild = transactionDao.getSplitsForTransaction(splitParent.id)
            .first { it.categoryId == catFood }

        val today = LocalDate(2023, 11, 14)

        // Unfiltered: returns parent IDs ordered desc
        val allIds = blotterRepository.getFilteredBlotterTransactionIds(
            criteria = BlotterFilterCriteria.EMPTY,
            expandedCategoryIds = emptySet(),
            today = today,
        )
        assertEquals(listOf(splitParent.id, tx2.id, tx1.id), allIds)

        // Category filter expands splits and returns matching child + regular tx
        val foodIds = blotterRepository.getFilteredBlotterTransactionIds(
            criteria = BlotterFilterCriteria(categoryIds = setOf(catFood)),
            expandedCategoryIds = setOf(catFood),
            today = today,
        )
        assertEquals(listOf(foodSplitChild.id, tx1.id), foodIds)
    }
}
