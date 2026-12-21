package dev.jmakovicka.fintozzi.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dev.jmakovicka.fintozzi.data.repository.PayeeRepository
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.NotificationTemplateDao
import dev.jmakovicka.fintozzi.db.dao.PayeeDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.NotificationTemplate
import dev.jmakovicka.fintozzi.db.entities.NotificationTemplateId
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
    lateinit var currencyDao: CurrencyDao

    @Inject
    lateinit var accountDao: AccountDao

    @Inject
    lateinit var transactionDao: TransactionDao

    @Inject
    lateinit var notificationTemplateDao: NotificationTemplateDao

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
    fun `create update and observe ordered`() = runBlocking {
        val albertId = PayeeId(
            payeeDao.insert(
                Payee(
                    title = "Albert",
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
        assertEquals(t1, updated.updateDatetime)

        // Toggle active back on
        payeeRepository.setActive(payeeId = albertId, isActive = true, now = t1)
        assertTrue(payeeRepository.getPayee(albertId)!!.isActive)
    }

    @Test
    fun `observe usage count and delete clears transaction payee via foreign key`() = runBlocking {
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
    fun `delete orphan payees removes only payees without transactions`() = runBlocking {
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
    fun `get most recently used active orders by latest regular transaction and respects limit`() = runBlocking {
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

    @Test
    fun `aliases persist and match in find or create and last category lookup`() = runBlocking {
        val payeeId = payeeRepository.createPayee(
            title = "Albert",
            aliases = "  ALBERT #42 \nAlbert Online\nalbert #42\n",
            now = t0,
        )
        val created = payeeRepository.getPayee(payeeId)!!
        assertEquals("ALBERT #42\nAlbert Online", created.aliases)

        assertEquals(payeeId, payeeRepository.findByTitleOrAlias("albert #42")?.id)
        assertEquals(payeeId, payeeRepository.findOrCreateByTitleOrAlias("Albert Online", now = t1)?.id)

        val createdNew = payeeRepository.findOrCreateByTitleOrAlias("New Cafe", now = t1)!!
        assertEquals("New Cafe", createdNew.title)

        payeeRepository.updatePayee(
            payeeId = payeeId,
            title = "Albert",
            isActive = true,
            aliases = "ALBERT CZ",
            now = t1,
        )
        assertNull(payeeRepository.findByTitleOrAlias("Albert Online"))
        assertEquals(payeeId, payeeRepository.findByTitleOrAlias("albert cz")?.id)

        // Last category lookup returns the most recent regular transaction's category
        val currencyId = CurrencyId(currencyDao.insert(Currency(name = "CZK", title = "Czech Koruna", symbol = "Kč")))
        val accountId = AccountId(
            accountDao.insert(
                Account(title = "Card", creationDatetime = t0, currencyId = currencyId),
            ),
        )
        val groceriesCatId = CategoryId(db.categoryDao().insert(Category(title = "Groceries")))
        val diningCatId = CategoryId(db.categoryDao().insert(Category(title = "Dining")))

        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountId,
                payeeId = payeeId,
                categoryId = groceriesCatId,
                fromAmount = Amount(-500L),
                datetime = t0,
            ),
        )
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountId,
                payeeId = payeeId,
                categoryId = diningCatId,
                fromAmount = Amount(-800L),
                datetime = t1,
            ),
        )
        assertEquals(diningCatId, payeeRepository.findLastCategoryId(payeeId))
    }

    @Test
    fun `merge payees reassigns transactions and notification templates merges aliases and deletes sources`() = runBlocking {
        val keepId = payeeRepository.createPayee(
            title = "Albert",
            aliases = "ALBERT CZ",
            now = t0,
        )
        val merge1Id = payeeRepository.createPayee(
            title = "ALBERT #42",
            aliases = "AHOLD CR\nalbert cz",
            now = t0,
        )
        val merge2Id = payeeRepository.createPayee(
            title = "Albert Online",
            isActive = false,
            now = t0,
        )
        val unrelatedId = payeeRepository.createPayee(title = "Other Store", now = t0)

        val currencyId = CurrencyId(currencyDao.insert(Currency(name = "CZK", title = "Czech Koruna", symbol = "Kč")))
        val accountId = AccountId(
            accountDao.insert(
                Account(title = "Card", creationDatetime = t0, currencyId = currencyId),
            ),
        )

        val txKeep = transactionDao.insertTransaction(
            Transaction(fromAccountId = accountId, payeeId = keepId, fromAmount = Amount(-1000L), datetime = t0),
        )
        val txMerge1 = transactionDao.insertTransaction(
            Transaction(fromAccountId = accountId, payeeId = merge1Id, fromAmount = Amount(-2000L), datetime = t0),
        )
        val txMerge2Template = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountId,
                payeeId = merge2Id,
                fromAmount = Amount(-3000L),
                datetime = t1,
                type = TransactionType.TEMPLATE,
                templateName = "Online Groceries",
            ),
        )
        val txUnrelated = transactionDao.insertTransaction(
            Transaction(fromAccountId = accountId, payeeId = unrelatedId, fromAmount = Amount(-500L), datetime = t1),
        )

        val tplMergedId = NotificationTemplateId(
            notificationTemplateDao.insert(
                NotificationTemplate(
                    title = "com.example.bank",
                    template = "Paid {{p}} at {{e}}",
                    payeeId = merge1Id,
                    accountId = accountId,
                ),
            ),
        )
        val tplUnrelatedId = NotificationTemplateId(
            notificationTemplateDao.insert(
                NotificationTemplate(
                    title = "com.example.other",
                    template = "Paid {{p}}",
                    payeeId = unrelatedId,
                    accountId = accountId,
                ),
            ),
        )

        val result = payeeRepository.mergePayees(
            keepPayeeId = keepId,
            mergePayeeIds = listOf(keepId, merge1Id, merge2Id, merge1Id),
            includeMergedTitlesAsAliases = true,
            now = t1,
        )

        assertEquals(2, result.mergedPayeeCount)
        assertEquals(2, result.reassignedTransactionCount)
        assertEquals(1, result.reassignedTemplateCount)

        // Merged payees deleted; kept & unrelated remain
        assertNull(payeeRepository.getPayee(merge1Id))
        assertNull(payeeRepository.getPayee(merge2Id))
        assertNotNull(payeeRepository.getPayee(unrelatedId))

        val kept = payeeRepository.getPayee(keepId)!!
        assertEquals("Albert", kept.title)
        assertEquals("ALBERT CZ\nALBERT #42\nAHOLD CR\nAlbert Online", kept.aliases)
        assertEquals(t1, kept.updateDatetime)

        // Transactions reassigned accurately
        assertEquals(keepId, transactionDao.getTransaction(txKeep.id)!!.payeeId)
        assertEquals(keepId, transactionDao.getTransaction(txMerge1.id)!!.payeeId)
        assertEquals(keepId, transactionDao.getTransaction(txMerge2Template.id)!!.payeeId)
        assertEquals(unrelatedId, transactionDao.getTransaction(txUnrelated.id)!!.payeeId)

        // NotificationTemplate reassigned accurately
        assertEquals(keepId, notificationTemplateDao.getById(tplMergedId)!!.payeeId)
        assertEquals(unrelatedId, notificationTemplateDao.getById(tplUnrelatedId)!!.payeeId)

        // Usage count updated and alias resolution now maps merged names to kept payee
        val usageById = payeeRepository.observeAllWithUsage().first().associate { it.payee.id to it.transactionCount }
        assertEquals(3, usageById[keepId])
        assertEquals(1, usageById[unrelatedId])
        assertEquals(keepId, payeeRepository.findByTitleOrAlias("ALBERT #42")?.id)
        assertEquals(keepId, payeeRepository.findByTitleOrAlias("AHOLD CR")?.id)
        assertEquals(keepId, payeeRepository.findByTitleOrAlias("Albert Online")?.id)
    }

    @Test
    fun `merge payees respects includeMergedTitlesAsAliases false and ignores invalid inputs`() = runBlocking {
        val keepId = payeeRepository.createPayee(title = "Albert", now = t0)
        val typoId = payeeRepository.createPayee(title = "Albret", aliases = "ALB-1", now = t0)

        val result = payeeRepository.mergePayees(
            keepPayeeId = keepId,
            mergePayeeIds = listOf(typoId),
            includeMergedTitlesAsAliases = false,
            now = t1,
        )
        assertEquals(1, result.mergedPayeeCount)
        assertNull(payeeRepository.getPayee(typoId))
        // Existing alias preserved, typo title omitted
        assertEquals("ALB-1", payeeRepository.getPayee(keepId)!!.aliases)

        // Edge cases: empty list, self-only, or non-existent target do not delete anything
        val selfOnly = payeeRepository.mergePayees(keepPayeeId = keepId, mergePayeeIds = listOf(keepId), now = t1)
        assertEquals(0, selfOnly.mergedPayeeCount)
        assertNotNull(payeeRepository.getPayee(keepId))

        val missingTarget = payeeRepository.mergePayees(
            keepPayeeId = PayeeId(999_999L),
            mergePayeeIds = listOf(keepId),
            now = t1,
        )
        assertEquals(0, missingTarget.mergedPayeeCount)
        assertNotNull(payeeRepository.getPayee(keepId))
    }
}
