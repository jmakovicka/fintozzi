package dev.jmakovicka.fintozzi.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dev.jmakovicka.fintozzi.data.repository.AccountRepository
import dev.jmakovicka.fintozzi.data.repository.TransactionRepository
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.AttributeDao
import dev.jmakovicka.fintozzi.db.dao.BlotterDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.TransactionAttributeDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Attribute
import dev.jmakovicka.fintozzi.db.entities.AttributeId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionAttribute
import dev.jmakovicka.fintozzi.di.AppModule
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class DeleteActionsTest {

    @get:Rule
    var hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var db: MainDatabase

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
    lateinit var blotterDao: BlotterDao

    @Inject
    lateinit var accountRepository: AccountRepository

    @Inject
    lateinit var transactionRepository: TransactionRepository

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `delete account orphans transfers and split transfers and cleans splits and attributes`() = runBlocking {
        val currencyIds = createCurrencies(
            currencyDao,
            listOf(Currency(title = "Euro", name = "EUR", symbol = "€")),
        )
        val accountIds = createAccounts(
            accountDao,
            mapOf("AccountA" to "EUR", "AccountB" to "EUR"),
            currencyIds,
        )
        val accountA = accountIds["AccountA"]!!
        val accountB = accountIds["AccountB"]!!
        val categoryIds = createDefaultCategories(categoryDao)
        val attrId = AttributeId(attributeDao.insertAll(Attribute(title = "Tag")).single())

        // 1. Regular expense on A with attribute
        val regularOnA = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountA,
                categoryId = categoryIds["A"],
                fromAmount = Amount(-1_000L),
                datetime = Instant.fromEpochMilliseconds(1_000L),
            ),
        )
        transactionAttributeDao.insertAll(
            TransactionAttribute(transactionId = regularOnA.id, attributeId = attrId, value = "v1"),
        )

        // 2. Transfer from A (-500) to B (+500) -> should survive on B as +500 regular transaction
        val transferAtoB = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountA,
                toAccountId = accountB,
                fromAmount = Amount(-500L),
                toAmount = Amount(500L),
                datetime = Instant.fromEpochMilliseconds(2_000L),
            ),
        )

        // 3. Transfer from B (-200) to A (+200) -> should survive on B as -200 regular transaction
        val transferBtoA = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountB,
                toAccountId = accountA,
                fromAmount = Amount(-200L),
                toAmount = Amount(200L),
                datetime = Instant.fromEpochMilliseconds(3_000L),
            ),
        )

        // 4. Split on A (-800): child1 (-300, category A) + split-transfer child2 (-500 -> B +500)
        val splitOnA = transactionDao.insertTransaction(
            transaction = Transaction(
                fromAccountId = accountA,
                fromAmount = Amount(-800L),
                datetime = Instant.fromEpochMilliseconds(4_000L),
            ),
            splits = listOf(
                Transaction(
                    fromAccountId = accountA,
                    categoryId = categoryIds["A"],
                    fromAmount = Amount(-300L),
                    datetime = Instant.fromEpochMilliseconds(4_000L),
                ),
                Transaction(
                    fromAccountId = accountA,
                    toAccountId = accountB,
                    fromAmount = Amount(-500L),
                    toAmount = Amount(500L),
                    datetime = Instant.fromEpochMilliseconds(4_000L),
                ),
            ),
        )
        val splitTransferFromAToB = transactionDao.getSplitsForTransaction(splitOnA.id)
            .single { it.toAccountId == accountB }

        // 5. Split on B (-400): child1 (-150, category A) + split-transfer child2 (-250 -> A +250)
        val splitOnB = transactionDao.insertTransaction(
            transaction = Transaction(
                fromAccountId = accountB,
                fromAmount = Amount(-400L),
                datetime = Instant.fromEpochMilliseconds(5_000L),
            ),
            splits = listOf(
                Transaction(
                    fromAccountId = accountB,
                    categoryId = categoryIds["A"],
                    fromAmount = Amount(-150L),
                    datetime = Instant.fromEpochMilliseconds(5_000L),
                ),
                Transaction(
                    fromAccountId = accountB,
                    toAccountId = accountA,
                    fromAmount = Amount(-250L),
                    toAmount = Amount(250L),
                    datetime = Instant.fromEpochMilliseconds(5_000L),
                ),
            ),
        )
        val splitTransferFromBToA = transactionDao.getSplitsForTransaction(splitOnB.id)
            .single { it.toAccountId == accountA }

        // Before deletion: B has +500 - 200 + 500 - 400 = +400
        assertEquals(Amount(400L), accountDao.getTotalAmountForAccount(accountB))

        // Delete Account A
        val deleted = accountRepository.deleteAccount(accountA)
        assertTrue(deleted)
        assertNull(accountDao.getById(accountA))

        // Account B balance and running balance must be completely unchanged
        assertEquals(Amount(400L), accountDao.getTotalAmountForAccount(accountB))
        assertEquals(Amount(400L), transactionDao.getAccountRunningBalance(accountB, Instant.fromEpochMilliseconds(10_000L)))

        // Regular tx and split parent on A are deleted, along with A's attributes
        assertNull(transactionDao.getTransaction(regularOnA.id))
        assertNull(transactionDao.getTransaction(splitOnA.id))
        assertTrue(transactionAttributeDao.getAll().isEmpty())

        // Transfer A -> B became regular +500 on B
        val orphanedAtoB = transactionDao.getTransaction(transferAtoB.id)
        assertNotNull(orphanedAtoB)
        assertEquals(accountB, orphanedAtoB!!.fromAccountId)
        assertEquals(Amount(500L), orphanedAtoB.fromAmount)
        assertNull(orphanedAtoB.toAccountId)
        assertEquals(Amount.ZERO, orphanedAtoB.toAmount)
        assertNull(orphanedAtoB.parentId)

        // Transfer B -> A became regular -200 on B
        val orphanedBtoA = transactionDao.getTransaction(transferBtoA.id)
        assertNotNull(orphanedBtoA)
        assertEquals(accountB, orphanedBtoA!!.fromAccountId)
        assertEquals(Amount(-200L), orphanedBtoA.fromAmount)
        assertNull(orphanedBtoA.toAccountId)
        assertEquals(Amount.ZERO, orphanedBtoA.toAmount)

        // Split-transfer A -> B became standalone +500 regular transaction on B
        val orphanedSplitAtoB = transactionDao.getTransaction(splitTransferFromAToB.id)
        assertNotNull(orphanedSplitAtoB)
        assertEquals(accountB, orphanedSplitAtoB!!.fromAccountId)
        assertEquals(Amount(500L), orphanedSplitAtoB.fromAmount)
        assertNull(orphanedSplitAtoB.toAccountId)
        assertNull(orphanedSplitAtoB.parentId)

        // Split-transfer B -> A became regular split child under splitOnB
        val orphanedSplitBtoA = transactionDao.getTransaction(splitTransferFromBToA.id)
        assertNotNull(orphanedSplitBtoA)
        assertEquals(accountB, orphanedSplitBtoA!!.fromAccountId)
        assertEquals(Amount(-250L), orphanedSplitBtoA.fromAmount)
        assertNull(orphanedSplitBtoA.toAccountId)
        assertEquals(Amount.ZERO, orphanedSplitBtoA.toAmount)
        assertEquals(splitOnB.id, orphanedSplitBtoA.parentId!!)

        // Account B's blotter still loads cleanly with all 4 top-level entries
        val blotterB = blotterDao.getTransactionsForAccount(accountB)
        assertEquals(4, blotterB.size)

        // Deleting an already-missing account returns false
        assertFalse(accountRepository.deleteAccount(accountA))
    }

    @Test
    fun `delete transaction redirects split child to parent and reverts all account balances`() = runBlocking {
        val currencyIds = createCurrencies(
            currencyDao,
            listOf(Currency(title = "Euro", name = "EUR", symbol = "€")),
        )
        val accountIds = createAccounts(
            accountDao,
            mapOf("AccountA" to "EUR", "AccountB" to "EUR"),
            currencyIds,
        )
        val accountA = accountIds["AccountA"]!!
        val accountB = accountIds["AccountB"]!!
        val categoryIds = createDefaultCategories(categoryDao)
        val attrId = AttributeId(attributeDao.insertAll(Attribute(title = "Receipt")).single())

        val splitParent = transactionDao.insertTransaction(
            transaction = Transaction(
                fromAccountId = accountA,
                fromAmount = Amount(-1_000L),
                datetime = Instant.fromEpochMilliseconds(2_000L),
            ),
            splits = listOf(
                Transaction(
                    fromAccountId = accountA,
                    categoryId = categoryIds["A"],
                    fromAmount = Amount(-600L),
                    datetime = Instant.fromEpochMilliseconds(2_000L),
                ),
                Transaction(
                    fromAccountId = accountA,
                    toAccountId = accountB,
                    fromAmount = Amount(-400L),
                    toAmount = Amount(400L),
                    datetime = Instant.fromEpochMilliseconds(2_000L),
                ),
            ),
        )
        val children = transactionDao.getSplitsForTransaction(splitParent.id)
        assertEquals(2, children.size)
        val firstChild = children.first()

        transactionAttributeDao.insertAll(
            TransactionAttribute(transactionId = firstChild.id, attributeId = attrId, value = "R1"),
        )

        assertEquals(Amount(-1_000L), accountDao.getTotalAmountForAccount(accountA))
        assertEquals(Amount(400L), accountDao.getTotalAmountForAccount(accountB))

        // Delete via a split child ID -> must delete parent + all splits + revert both accounts
        val deleted = transactionRepository.deleteTransaction(firstChild.id)
        assertTrue(deleted)

        assertNull(transactionDao.getTransaction(splitParent.id))
        assertTrue(transactionDao.getSplitsForTransaction(splitParent.id).isEmpty())
        assertTrue(transactionAttributeDao.getAll().isEmpty())
        assertEquals(Amount.ZERO, accountDao.getTotalAmountForAccount(accountA))
        assertEquals(Amount.ZERO, accountDao.getTotalAmountForAccount(accountB))
        assertEquals(Amount.ZERO, transactionDao.getAccountRunningBalance(accountA, Instant.fromEpochMilliseconds(5_000L)))
        assertEquals(Amount.ZERO, transactionDao.getAccountRunningBalance(accountB, Instant.fromEpochMilliseconds(5_000L)))

        // Deleting a non-existent transaction returns false
        assertFalse(transactionRepository.deleteTransaction(splitParent.id))
    }

    @Test
    fun `delete account handles transfer-in splits when deleting parent or source account`() = runBlocking {
        val currencyIds = createCurrencies(
            currencyDao,
            listOf(Currency(title = "Euro", name = "EUR", symbol = "€")),
        )
        val accountIds = createAccounts(
            accountDao,
            mapOf("AccountA" to "EUR", "AccountB" to "EUR", "AccountC" to "EUR"),
            currencyIds,
        )
        val accountA = accountIds["AccountA"]!!
        val accountB = accountIds["AccountB"]!!
        val accountC = accountIds["AccountC"]!!
        val categoryIds = createDefaultCategories(categoryDao)

        // Case 1: Split on AccountA (+1500) with transfer-in from AccountB (-500 -> +500), then delete AccountA
        val splitOnA = transactionDao.insertTransaction(
            transaction = Transaction(
                fromAccountId = accountA,
                fromAmount = Amount(1_500L),
                datetime = Instant.fromEpochMilliseconds(2_000L),
            ),
            splits = listOf(
                Transaction(
                    fromAccountId = accountA,
                    categoryId = categoryIds["A"],
                    fromAmount = Amount(1_000L),
                    datetime = Instant.fromEpochMilliseconds(2_000L),
                ),
                Transaction(
                    fromAccountId = accountB,
                    toAccountId = accountA,
                    fromAmount = Amount(-500L),
                    toAmount = Amount(500L),
                    datetime = Instant.fromEpochMilliseconds(2_000L),
                ),
            ),
        )
        val transferInBToA = transactionDao.getSplitsForTransaction(splitOnA.id)
            .single { it.toAccountId == accountA }

        // Case 2: Split on AccountC (+1200) with transfer-in from AccountB (-300 -> +300), then delete AccountB
        val splitOnC = transactionDao.insertTransaction(
            transaction = Transaction(
                fromAccountId = accountC,
                fromAmount = Amount(1_200L),
                datetime = Instant.fromEpochMilliseconds(3_000L),
            ),
            splits = listOf(
                Transaction(
                    fromAccountId = accountC,
                    categoryId = categoryIds["A"],
                    fromAmount = Amount(900L),
                    datetime = Instant.fromEpochMilliseconds(3_000L),
                ),
                Transaction(
                    fromAccountId = accountB,
                    toAccountId = accountC,
                    fromAmount = Amount(-300L),
                    toAmount = Amount(300L),
                    datetime = Instant.fromEpochMilliseconds(3_000L),
                ),
            ),
        )
        val transferInBToC = transactionDao.getSplitsForTransaction(splitOnC.id)
            .single { it.toAccountId == accountC }

        assertEquals(Amount(1_500L), accountDao.getTotalAmountForAccount(accountA))
        assertEquals(Amount(-800L), accountDao.getTotalAmountForAccount(accountB))
        assertEquals(Amount(1_200L), accountDao.getTotalAmountForAccount(accountC))

        // Delete AccountA (parent account of transfer-in B -> A)
        assertTrue(accountRepository.deleteAccount(accountA))
        assertNull(accountDao.getById(accountA))
        assertNull(transactionDao.getTransaction(splitOnA.id))

        // Transfer-in B -> A must become standalone -500 on AccountB (parentId cleared, no FK failure)
        val orphanedOnB = transactionDao.getTransaction(transferInBToA.id)!!
        assertEquals(accountB, orphanedOnB.fromAccountId)
        assertEquals(Amount(-500L), orphanedOnB.fromAmount)
        assertNull(orphanedOnB.toAccountId)
        assertEquals(Amount.ZERO, orphanedOnB.toAmount)
        assertNull(orphanedOnB.parentId)
        assertEquals(Amount(-800L), accountDao.getTotalAmountForAccount(accountB))
        assertEquals(2, blotterDao.getTransactionsForAccount(accountB).size)

        // Now delete AccountB (source account of transfer-in B -> C)
        assertTrue(accountRepository.deleteAccount(accountB))
        assertNull(accountDao.getById(accountB))

        // Transfer-in B -> C must remain a split child of splitOnC on AccountC with +300 (no double-count!)
        val convertedChildOnC = transactionDao.getTransaction(transferInBToC.id)!!
        assertEquals(accountC, convertedChildOnC.fromAccountId)
        assertEquals(Amount(300L), convertedChildOnC.fromAmount)
        assertNull(convertedChildOnC.toAccountId)
        assertEquals(Amount.ZERO, convertedChildOnC.toAmount)
        assertEquals(splitOnC.id, convertedChildOnC.parentId!!)

        assertEquals(Amount(1_200L), accountDao.getTotalAmountForAccount(accountC))
        val blotterC = blotterDao.getTransactionsForAccount(accountC)
        assertEquals(1, blotterC.size)
        assertEquals(splitOnC.id, blotterC.single().transaction.id)
    }
}
