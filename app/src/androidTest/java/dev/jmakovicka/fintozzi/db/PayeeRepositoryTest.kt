package dev.jmakovicka.fintozzi.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dev.jmakovicka.fintozzi.data.repository.PayeeRepository
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.PayeeDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import dev.jmakovicka.fintozzi.di.AppModule
import kotlinx.coroutines.flow.first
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
class PayeeRepositoryTest {

    @get:Rule
    var hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var db: MainDatabase

    @Inject
    lateinit var payeeRepository: PayeeRepository

    @Inject
    lateinit var payeeDao: PayeeDao

    @Inject
    lateinit var categoryDao: CategoryDao

    @Inject
    lateinit var currencyDao: CurrencyDao

    @Inject
    lateinit var accountDao: AccountDao

    @Inject
    lateinit var transactionDao: TransactionDao

    private val t0 = Instant.fromEpochMilliseconds(1_700_000_000_000L)
    private val t1 = Instant.fromEpochMilliseconds(1_700_000_060_000L)

    @Before
    fun setup() {
        hiltRule.inject()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun createUpdateAndObserveOrderedPreservesLastCategoryAndSortOrder() = runBlocking {
        val catId = CategoryId(categoryDao.insertAll(Category(title = "Groceries")).single())

        // Insert a pre-existing payee with lastCategoryId & sortOrder set
        val albertId = PayeeId(
            payeeDao.insert(
                Payee(
                    title = "Albert",
                    lastCategoryId = catId,
                    sortOrder = 7,
                    isActive = true,
                    updateDatetime = t0,
                ),
            ),
        )
        val zebraId = payeeRepository.createPayee(title = "  Zebra Cafe  ", isActive = true, now = t0)
        val inactiveId = payeeRepository.createPayee(title = "Alpha Closed", isActive = false, now = t0)

        val initial = payeeRepository.observeAllWithUsage().first()
        // Active payees sorted alphabetically first, then inactive payees
        assertEquals(listOf(albertId, zebraId, inactiveId), initial.map { it.payee.id })
        assertEquals("Zebra Cafe", initial[1].payee.title)

        // Updating editable fields must not clobber lastCategoryId or sortOrder
        payeeRepository.updatePayee(
            payeeId = albertId,
            title = "  Albert Hypermarket  ",
            isActive = false,
            now = t1,
        )

        val updated = payeeRepository.getPayee(albertId)
        assertNotNull(updated)
        assertEquals("Albert Hypermarket", updated!!.title)
        assertFalse(updated.isActive)
        assertEquals(catId.value, updated.lastCategoryId?.value)
        assertEquals(7, updated.sortOrder)
        assertEquals(t1, updated.updateDatetime)

        // Toggle active back on
        payeeRepository.setActive(payeeId = albertId, isActive = true, now = t1)
        assertTrue(payeeRepository.getPayee(albertId)!!.isActive)
    }

    @Test
    fun observeUsageCountAndDeleteClearsTransactionPayeeViaForeignKey() = runBlocking {
        val payeeId = payeeRepository.createPayee(title = "Supermarket", now = t0)

        val currencyId = CurrencyId(currencyDao.insert(Currency(name = "EUR", title = "Euro", symbol = "€")))
        val accountId = AccountId(
            accountDao.insert(
                Account(title = "Wallet", creationDatetime = t0, currencyId = currencyId),
            ),
        )
        val tx1 = transactionDao.insertTransaction(
            Transaction(fromAccountId = accountId, payeeId = payeeId, fromAmount = Amount(-1500L), datetime = t0),
        )
        val tx2 = transactionDao.insertTransaction(
            Transaction(fromAccountId = accountId, payeeId = payeeId, fromAmount = Amount(-2500L), datetime = t1),
        )

        val withUsage = payeeRepository.observeAllWithUsage().first()
        assertEquals(1, withUsage.size)
        assertEquals(2, withUsage[0].transactionCount)

        assertTrue(payeeRepository.deletePayee(payeeId))
        assertFalse(payeeRepository.deletePayee(payeeId))
        assertNull(payeeRepository.getPayee(payeeId))

        // Transactions remain intact with payeeId cleared to null by ON DELETE SET NULL
        val reloaded1 = transactionDao.getTransaction(tx1.id)
        val reloaded2 = transactionDao.getTransaction(tx2.id)
        assertNotNull(reloaded1)
        assertNotNull(reloaded2)
        assertNull(reloaded1!!.payeeId)
        assertNull(reloaded2!!.payeeId)
    }

    @Test
    fun deleteOrphanPayeesRemovesOnlyPayeesWithoutTransactions() = runBlocking {
        val usedActiveId = payeeRepository.createPayee(title = "Used Active", isActive = true, now = t0)
        val usedInactiveId = payeeRepository.createPayee(title = "Used Inactive", isActive = false, now = t0)
        val orphanActiveId = payeeRepository.createPayee(title = "Orphan Active", isActive = true, now = t0)
        val orphanInactiveId = payeeRepository.createPayee(title = "Orphan Inactive", isActive = false, now = t0)

        val currencyId = CurrencyId(currencyDao.insert(Currency(name = "EUR", title = "Euro", symbol = "€")))
        val accountId = AccountId(
            accountDao.insert(
                Account(title = "Wallet", creationDatetime = t0, currencyId = currencyId),
            ),
        )
        transactionDao.insertTransaction(
            Transaction(fromAccountId = accountId, payeeId = usedActiveId, fromAmount = Amount(-1000L), datetime = t0),
        )
        transactionDao.insertTransaction(
            Transaction(fromAccountId = accountId, payeeId = usedInactiveId, fromAmount = Amount(-500L), datetime = t1),
        )

        val deletedCount = payeeRepository.deleteOrphanPayees()
        assertEquals(2, deletedCount)

        assertNotNull(payeeRepository.getPayee(usedActiveId))
        assertNotNull(payeeRepository.getPayee(usedInactiveId))
        assertNull(payeeRepository.getPayee(orphanActiveId))
        assertNull(payeeRepository.getPayee(orphanInactiveId))

        // Running cleanup again with no orphans remaining deletes nothing
        assertEquals(0, payeeRepository.deleteOrphanPayees())
    }

    @Test
    fun getMostRecentlyUsedActiveOrdersByLatestRegularTransactionAndRespectsLimit() = runBlocking {
        val t2 = Instant.fromEpochMilliseconds(1_700_000_120_000L)
        val t3 = Instant.fromEpochMilliseconds(1_700_000_180_000L)

        val olderId = payeeRepository.createPayee(title = "Older Store", isActive = true, now = t0)
        val newestId = payeeRepository.createPayee(title = "IKEA", isActive = true, now = t0)
        val inactiveId = payeeRepository.createPayee(title = "Closed Shop", isActive = false, now = t0)
        val unusedId = payeeRepository.createPayee(title = "Unused Active", isActive = true, now = t1)
        val templateOnlyId = payeeRepository.createPayee(title = "Template Payee", isActive = true, now = t0)

        val currencyId = CurrencyId(currencyDao.insert(Currency(name = "CZK", title = "Czech Koruna", symbol = "Kč")))
        val accountId = AccountId(
            accountDao.insert(
                Account(title = "Card", creationDatetime = t0, currencyId = currencyId),
            ),
        )

        transactionDao.insertTransaction(
            Transaction(fromAccountId = accountId, payeeId = olderId, fromAmount = Amount(-500L), datetime = t1),
        )
        transactionDao.insertTransaction(
            Transaction(fromAccountId = accountId, payeeId = newestId, fromAmount = Amount(-165400L), datetime = t2),
        )
        transactionDao.insertTransaction(
            Transaction(fromAccountId = accountId, payeeId = inactiveId, fromAmount = Amount(-900L), datetime = t3),
        )
        // Template transactions must not elevate recency over regular transactions
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountId,
                payeeId = templateOnlyId,
                fromAmount = Amount(-300L),
                datetime = t3,
                type = TransactionType.TEMPLATE,
                templateName = "Monthly",
            ),
        )

        val top2 = payeeDao.getMostRecentlyUsedActive(limit = 2)
        assertEquals(listOf(newestId, olderId), top2.map { it.id })

        val allActive = payeeDao.getMostRecentlyUsedActive(limit = 10)
        assertEquals(listOf(newestId, olderId, unusedId, templateOnlyId), allActive.map { it.id })
    }
}
