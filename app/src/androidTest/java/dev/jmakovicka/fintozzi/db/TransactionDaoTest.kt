package dev.jmakovicka.fintozzi.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dev.jmakovicka.fintozzi.data.repository.TransactionRepository
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.BlotterDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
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
class TransactionDaoTest {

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
    lateinit var transactionDao: TransactionDao

    @Inject
    lateinit var blotterDao: BlotterDao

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
    fun testCanInsertTransaction() = runBlocking {
        val transactions = transactionDao.getAll()
        assertEquals(0, transactions.size)
    }

    @Test
    fun `blotter entry loads root category with null parentId`() = runBlocking {
        val currencyIds = createCurrencies(
            currencyDao,
            listOf(Currency(title = "Euro", name = "EUR", symbol = "€"))
        )
        val accountIds = createAccounts(accountDao, mapOf("Cash" to "EUR"), currencyIds)
        val categoryIds = createDefaultCategories(categoryDao)

        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash"]!!,
                categoryId = categoryIds["A"],
                fromAmount = -1000
            )
        )

        val entries = blotterDao.getTransactionsForAccount(accountIds["Cash"]!!)
        assertEquals(1, entries.size)
        assertNotNull(entries.single().category)
        assertEquals("A", entries.single().category!!.title)
        assertNull(entries.single().category!!.parentId)
    }

    @Test
    fun updateTransactionStatus_clearsAndReconcilesRegularAndSplitTransactions() = runBlocking {
        val currencyIds = createCurrencies(
            currencyDao,
            listOf(Currency(title = "Euro", name = "EUR", symbol = "€")),
        )
        val accountIds = createAccounts(accountDao, mapOf("Cash" to "EUR"), currencyIds)
        val cash = accountIds["Cash"]!!
        val categoryIds = createDefaultCategories(categoryDao)

        val regular = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = cash,
                categoryId = categoryIds["A"],
                fromAmount = -500L,
                status = TransactionStatus.UNRECONCILED,
                datetime = Instant.fromEpochMilliseconds(1_000L),
            ),
        )

        assertTrue(transactionRepository.updateTransactionStatus(regular.id, TransactionStatus.CLEARED))
        assertEquals(TransactionStatus.CLEARED, transactionDao.getTransaction(regular.id)!!.status)
        assertEquals(-500L, accountDao.getTotalAmountForAccount(cash))

        assertTrue(transactionRepository.updateTransactionStatus(regular.id, TransactionStatus.RECONCILED))
        assertEquals(TransactionStatus.RECONCILED, transactionDao.getTransaction(regular.id)!!.status)

        val splitParent = transactionDao.insertTransaction(
            transaction = Transaction(
                fromAccountId = cash,
                fromAmount = -1_000L,
                status = TransactionStatus.UNRECONCILED,
                datetime = Instant.fromEpochMilliseconds(2_000L),
            ),
            splits = listOf(
                Transaction(
                    fromAccountId = cash,
                    categoryId = categoryIds["A"],
                    fromAmount = -400L,
                    status = TransactionStatus.UNRECONCILED,
                    datetime = Instant.fromEpochMilliseconds(2_000L),
                ),
                Transaction(
                    fromAccountId = cash,
                    categoryId = categoryIds["A"],
                    fromAmount = -600L,
                    status = TransactionStatus.UNRECONCILED,
                    datetime = Instant.fromEpochMilliseconds(2_000L),
                ),
            ),
        )
        val firstChild = transactionDao.getSplitsForTransaction(splitParent.id).first()

        // Updating via split child redirects to parent and updates parent + all splits
        assertTrue(transactionRepository.updateTransactionStatus(firstChild.id, TransactionStatus.CLEARED))
        assertEquals(TransactionStatus.CLEARED, transactionDao.getTransaction(splitParent.id)!!.status)
        assertTrue(
            transactionDao.getSplitsForTransaction(splitParent.id)
                .all { it.status == TransactionStatus.CLEARED },
        )

        assertTrue(transactionRepository.updateTransactionStatus(splitParent.id, TransactionStatus.RECONCILED))
        assertEquals(TransactionStatus.RECONCILED, transactionDao.getTransaction(splitParent.id)!!.status)
        assertTrue(
            transactionDao.getSplitsForTransaction(splitParent.id)
                .all { it.status == TransactionStatus.RECONCILED },
        )

        // Missing transaction returns false
        assertFalse(transactionRepository.updateTransactionStatus(TransactionId(999_999L), TransactionStatus.CLEARED))
    }
}
