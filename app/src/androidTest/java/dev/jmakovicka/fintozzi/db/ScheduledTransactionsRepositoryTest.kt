package dev.jmakovicka.fintozzi.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dev.jmakovicka.fintozzi.data.repository.BlotterRepository
import dev.jmakovicka.fintozzi.data.repository.SplitDraftForSave
import dev.jmakovicka.fintozzi.data.repository.TransactionDraftForSave
import dev.jmakovicka.fintozzi.data.repository.TransactionRepository
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledFrequency
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledNotificationOptions
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledRecurrence
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import dev.jmakovicka.fintozzi.di.AppModule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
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
class ScheduledTransactionsRepositoryTest {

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
    fun scheduledTransactionCrudAndPostNowKeepBalancesIsolated() = runBlocking {
        val currencyId = CurrencyId(currencyDao.insert(Currency(name = "EUR", title = "Euro", symbol = "€")))
        val accountId = AccountId(
            accountDao.insert(
                Account(title = "Checking", creationDatetime = t1, currencyId = currencyId, totalAmount = 0L),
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
                fromAmount = -120_000L,
                datetime = t1,
                type = TransactionType.SCHEDULED,
                note = "Monthly housing",
                preservedRecurrence = recurrenceWire,
                preservedNotificationOptions = ScheduledNotificationOptions.OFF_WIRE_VALUE,
                splits = listOf(
                    SplitDraftForSave(categoryId = rentCategory, fromAmount = -100_000L),
                    SplitDraftForSave(categoryId = utilsCategory, fromAmount = -20_000L),
                ),
            ),
            now = t1,
        )

        // Account balance must remain untouched by scheduled transactions
        assertEquals(0L, accountDao.getById(accountId)?.totalAmount)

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
        assertEquals(-120_000L, accountDao.getById(accountId)?.totalAmount)

        // 3. Deleting the scheduled transaction removes it without affecting posted balance
        transactionRepository.deleteTransaction(scheduledId)
        assertTrue(blotterRepository.observeScheduledTransactions().first().isEmpty())
        assertEquals(-120_000L, accountDao.getById(accountId)?.totalAmount)
    }
}
