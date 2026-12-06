package dev.jmakovicka.fintozzi.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dev.jmakovicka.fintozzi.data.repository.BlotterRepository
import dev.jmakovicka.fintozzi.data.repository.ScheduledTransactionRepository
import dev.jmakovicka.fintozzi.data.repository.SplitDraftForSave
import dev.jmakovicka.fintozzi.data.repository.TransactionDraftForSave
import dev.jmakovicka.fintozzi.data.repository.TransactionRepository
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledExecutionMode
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledFrequency
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledNotificationOptions
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledRecurrence
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.AttributeDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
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
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import dev.jmakovicka.fintozzi.di.AppModule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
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
class ScheduledTransactionsRepositoryTest {

    @get:Rule
    var hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var db: MainDatabase

    @Inject
    lateinit var transactionRepository: TransactionRepository

    @Inject
    lateinit var scheduledTransactionRepository: ScheduledTransactionRepository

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
    lateinit var transactionAttributeDao: TransactionAttributeDao

    @Inject
    lateinit var transactionDao: TransactionDao

    private val t1 = Instant.fromEpochMilliseconds(1_760_000_000_000L)
    private val t2 = Instant.fromEpochMilliseconds(1_760_086_400_000L)

    @Before
    fun setup() {
        hiltRule.inject()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `scheduled transaction CRUD and post now keep balances isolated`() = runBlocking {
        val currencyId = CurrencyId(currencyDao.insert(Currency(name = "EUR", title = "Euro", symbol = "€")))
        val accountId = AccountId(
            accountDao.insert(
                Account(title = "Checking", creationDatetime = t1, currencyId = currencyId, totalAmount = Amount.ZERO),
            ),
        )
        val rentCategory = CategoryId(categoryDao.insert(Category(title = "Rent")))
        val utilsCategory = CategoryId(categoryDao.insert(Category(title = "Utilities")))

        val recurrenceWire = ScheduledRecurrence(
            frequency = ScheduledFrequency.MONTHLY,
            startDate = LocalDate(2026, 5, 1),
            startTime = LocalTime(9, 0),
        ).toWireStringOrNull()

        // 1. Save a scheduled split transaction
        val scheduledId = transactionRepository.saveTransaction(
            TransactionDraftForSave(
                fromAccountId = accountId,
                fromAmount = Amount(-120_000L),
                datetime = t1,
                type = TransactionType.SCHEDULED,
                note = "Monthly housing",
                preservedRecurrence = recurrenceWire,
                preservedNotificationOptions = ScheduledNotificationOptions.OFF_WIRE_VALUE,
                splits = listOf(
                    SplitDraftForSave(categoryId = rentCategory, fromAmount = Amount(-100_000L)),
                    SplitDraftForSave(categoryId = utilsCategory, fromAmount = Amount(-20_000L)),
                ),
            ),
            now = t1,
        )

        // Account balance must remain untouched by scheduled transactions
        assertEquals(Amount.ZERO, accountDao.getById(accountId)?.totalAmount)

        // Observe scheduled transactions returns our parent entry with recurrence metadata
        val scheduledList = blotterRepository.observeScheduledTransactions().first()
        assertEquals(1, scheduledList.size)
        assertEquals(scheduledId, scheduledList.first().transaction.id)
        assertEquals(recurrenceWire, scheduledList.first().transaction.recurrence)
        assertEquals(
            ScheduledNotificationOptions.OFF_WIRE_VALUE,
            scheduledList.first().transaction.notificationOptions,
        )

        // 2. Posting now via duplicateTransaction creates a REGULAR copy & updates account balance
        val postedId = transactionRepository.duplicateTransaction(scheduledId, now = t2)
        assertNotNull(postedId)
        val posted = transactionDao.getTransaction(postedId!!)
        assertNotNull(posted)
        assertEquals(TransactionType.REGULAR, posted!!.type)
        assertNull(posted.recurrence)
        assertEquals(2, transactionDao.getSplitsForTransaction(postedId).size)
        assertEquals(Amount(-120_000L), accountDao.getById(accountId)?.totalAmount)

        // 3. Deleting the scheduled transaction removes it without affecting posted balance
        transactionRepository.deleteTransaction(scheduledId)
        assertTrue(blotterRepository.observeScheduledTransactions().first().isEmpty())
        assertEquals(Amount(-120_000L), accountDao.getById(accountId)?.totalAmount)
    }

    @Test
    fun `execute due scheduled transactions posts splits attributes updates balances and is idempotent`() = runBlocking {
        val utc = TimeZone.UTC
        val currencyId = CurrencyId(currencyDao.insert(Currency(name = "EUR", title = "Euro", symbol = "€")))
        val checkingId = AccountId(
            accountDao.insert(
                Account(title = "Checking", creationDatetime = t1, currencyId = currencyId, totalAmount = Amount.ZERO),
            ),
        )
        val savingsId = AccountId(
            accountDao.insert(
                Account(title = "Savings", creationDatetime = t1, currencyId = currencyId, totalAmount = Amount.ZERO),
            ),
        )
        val rentCategory = CategoryId(categoryDao.insert(Category(title = "Rent")))
        val attrId = AttributeId(attributeDao.insert(Attribute(type = AttributeType.TEXT, title = "Ref")))

        val june1 = LocalDateTime(2026, 6, 1, 9, 0, 0).toInstant(utc)
        val june2 = LocalDateTime(2026, 6, 2, 9, 0, 0).toInstant(utc)
        val june3 = LocalDateTime(2026, 6, 3, 9, 0, 0).toInstant(utc)

        val dailyRecurrence = ScheduledRecurrence(
            frequency = ScheduledFrequency.DAILY,
            startDate = LocalDate(2026, 6, 1),
            startTime = LocalTime(9, 0),
            interval = 1,
        ).toWireStringOrNull()

        val recurringSplitId = transactionRepository.saveTransaction(
            TransactionDraftForSave(
                fromAccountId = checkingId,
                fromAmount = Amount(-15_000L),
                datetime = june1,
                type = TransactionType.SCHEDULED,
                status = TransactionStatus.PENDING,
                note = "Daily split",
                preservedRecurrence = dailyRecurrence,
                preservedNotificationOptions = null,
                splits = listOf(
                    SplitDraftForSave(
                        categoryId = rentCategory,
                        fromAmount = Amount(-10_000L),
                        attributes = mapOf(attrId to "INV-42"),
                    ),
                    SplitDraftForSave(
                        toAccountId = savingsId,
                        fromAmount = Amount(-5_000L),
                        toAmount = Amount(5_000L),
                    ),
                ),
            ),
            now = t1,
        )

        val silentOneTimeId = transactionRepository.saveTransaction(
            TransactionDraftForSave(
                fromAccountId = checkingId,
                fromAmount = Amount(-2_000L),
                datetime = june1,
                type = TransactionType.SCHEDULED,
                note = "Silent one-time",
                preservedRecurrence = null,
                preservedNotificationOptions = ScheduledNotificationOptions.OFF_WIRE_VALUE,
            ),
            now = t1,
        )

        // Execute at June 1 09:10
        val run1Now = LocalDateTime(2026, 6, 1, 9, 10, 0).toInstant(utc)
        val report1 = scheduledTransactionRepository.executeDueScheduledTransactions(
            now = run1Now,
            mode = ScheduledExecutionMode.NORMAL,
            timeZone = utc,
        )

        assertEquals(2, report1.postedTransactions.size)
        assertEquals(1, report1.normalNotifiable.size)
        assertEquals(0, report1.restoredCount)
        assertEquals(june2, report1.nextWakeUpInstant)
        assertNotNull(report1.normalNotifiable.single().summary)

        val postedSplitItem = report1.postedTransactions.first { it.scheduledTransactionId == recurringSplitId }
        val postedSplitParent = transactionDao.getTransaction(postedSplitItem.createdTransactionId)!!
        assertEquals(TransactionType.REGULAR, postedSplitParent.type)
        assertEquals(june1, postedSplitParent.datetime)
        assertEquals(TransactionStatus.PENDING, postedSplitParent.status)
        val postedChildren = transactionDao.getSplitsForTransaction(postedSplitParent.id)
        assertEquals(2, postedChildren.size)
        val copiedAttrs = transactionAttributeDao.getForTransactions(postedChildren.map { it.id })
        assertEquals(1, copiedAttrs.size)
        assertEquals("INV-42", copiedAttrs.single().value)

        // Account balances reflect both posted transactions + split transfer
        assertEquals(Amount(-17_000L), accountDao.getById(checkingId)?.totalAmount)
        assertEquals(Amount(5_000L), accountDao.getById(savingsId)?.totalAmount)
        assertEquals(june1.toEpochMilliseconds(), transactionDao.getTransaction(recurringSplitId)?.lastRecurrence)
        assertEquals(june1.toEpochMilliseconds(), transactionDao.getTransaction(silentOneTimeId)?.lastRecurrence)

        // Re-running immediately is strictly idempotent
        val replayReport = scheduledTransactionRepository.executeDueScheduledTransactions(
            now = LocalDateTime(2026, 6, 1, 9, 30, 0).toInstant(utc),
            mode = ScheduledExecutionMode.NORMAL,
            timeZone = utc,
        )
        assertTrue(replayReport.postedTransactions.isEmpty())
        assertEquals(june2, replayReport.nextWakeUpInstant)
        assertEquals(Amount(-17_000L), accountDao.getById(checkingId)?.totalAmount)

        // Catch up June 2 and June 3 in RESTORE_MISSED mode
        val restoreReport = scheduledTransactionRepository.executeDueScheduledTransactions(
            now = LocalDateTime(2026, 6, 3, 12, 0, 0).toInstant(utc),
            mode = ScheduledExecutionMode.RESTORE_MISSED,
            timeZone = utc,
        )
        assertEquals(2, restoreReport.postedTransactions.size)
        assertEquals(2, restoreReport.restoredCount)
        assertEquals(2, restoreReport.restoredNotifiableCount)
        assertEquals(listOf(june2, june3), restoreReport.postedTransactions.map { it.occurrenceDatetime })
        restoreReport.postedTransactions.forEach { posted ->
            assertEquals(TransactionStatus.RESTORED, transactionDao.getTransaction(posted.createdTransactionId)?.status)
        }
        assertFalse(restoreReport.normalNotifiable.isNotEmpty())
        assertEquals(Amount(-47_000L), accountDao.getById(checkingId)?.totalAmount)
        assertEquals(Amount(15_000L), accountDao.getById(savingsId)?.totalAmount)
    }

    @Test
    fun `delete after expired removes one-time split schedule after posting`() = runBlocking {
        val utc = TimeZone.UTC
        val usdId = CurrencyId(
            currencyDao.insert(Currency(name = "USD", title = "US Dollar", symbol = "$", isDefault = true)),
        )
        val checkingId = AccountId(
            accountDao.insert(Account(title = "Checking", creationDatetime = t1, currencyId = usdId)),
        )
        val foodId = CategoryId(
            categoryDao.insert(Category(title = "Food", type = CategoryType.EXPENSE)),
        )
        val june1 = LocalDateTime(2026, 6, 1, 9, 0, 0).toInstant(utc)

        val oneTimeSplitId = transactionRepository.saveTransaction(
            TransactionDraftForSave(
                fromAccountId = checkingId,
                fromAmount = Amount(-5_000L),
                datetime = june1,
                type = TransactionType.SCHEDULED,
                note = "One-time split bill",
                deleteAfterExpired = true,
                splits = listOf(
                    SplitDraftForSave(categoryId = foodId, fromAmount = Amount(-3_000L)),
                    SplitDraftForSave(categoryId = foodId, fromAmount = Amount(-2_000L)),
                ),
            ),
            now = t1,
        )

        val report = scheduledTransactionRepository.executeDueScheduledTransactions(
            now = LocalDateTime(2026, 6, 1, 9, 5, 0).toInstant(utc),
            mode = ScheduledExecutionMode.NORMAL,
            timeZone = utc,
        )

        assertEquals(1, report.postedTransactions.size)
        val postedId = report.postedTransactions.single().createdTransactionId
        val postedParent = transactionDao.getTransaction(postedId)!!
        assertEquals(TransactionType.REGULAR, postedParent.type)
        assertFalse(postedParent.deleteAfterExpired)
        assertEquals(2, transactionDao.getSplitsForTransaction(postedId).size)
        assertEquals(Amount(-5_000L), accountDao.getById(checkingId)?.totalAmount)

        // Original scheduled parent and its split children were removed atomically
        assertEquals(null, transactionDao.getTransaction(oneTimeSplitId))
        assertTrue(transactionDao.getSplitsForTransaction(oneTimeSplitId).isEmpty())
    }
}
