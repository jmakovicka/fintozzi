package dev.jmakovicka.fintozzi.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dev.jmakovicka.fintozzi.data.planner.PlannerCalculator
import dev.jmakovicka.fintozzi.data.planner.PlannerPeriod
import dev.jmakovicka.fintozzi.data.planner.PlannerPeriodPreset
import dev.jmakovicka.fintozzi.data.repository.BlotterRepository
import dev.jmakovicka.fintozzi.data.repository.TransactionDraftForSave
import dev.jmakovicka.fintozzi.data.repository.TransactionRepository
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledFrequency
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledRecurrence
import dev.jmakovicka.fintozzi.data.totals.HomeTotalSummary
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyExchangeRateDao
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRate
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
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
class PlannerRepositoryTest {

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
    lateinit var exchangeRateDao: CurrencyExchangeRateDao

    private val utc = TimeZone.UTC

    private fun instant(year: Int, month: Int, day: Int, hour: Int = 9): Instant =
        LocalDateTime(LocalDate(year, month, day), LocalTime(hour, 0, 0)).toInstant(utc)

    @Before
    fun setup() {
        hiltRule.inject()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `planner projects future regular and scheduled entries and computes home currency totals`() = runBlocking {
        val eurId = CurrencyId(currencyDao.insert(Currency(name = "EUR", title = "Euro", symbol = "€", isDefault = true)))
        val usdId = CurrencyId(currencyDao.insert(Currency(name = "USD", title = "US Dollar", symbol = "$")))
        exchangeRateDao.insert(
            CurrencyExchangeRate(
                fromCurrencyId = usdId,
                toCurrencyId = eurId,
                rateDate = LocalDate(2026, 11, 1),
                rate = 0.9,
            ),
        )

        val checkingEur = AccountId(
            accountDao.insert(Account(title = "Checking", creationDatetime = instant(2026, 1, 1), currencyId = eurId)),
        )
        val savingsEur = AccountId(
            accountDao.insert(Account(title = "Savings", creationDatetime = instant(2026, 1, 1), currencyId = eurId)),
        )
        val walletUsd = AccountId(
            accountDao.insert(Account(title = "USD Wallet", creationDatetime = instant(2026, 1, 1), currencyId = usdId)),
        )

        val now = instant(2026, 11, 20, 9)
        val window = PlannerPeriod.Preset(PlannerPeriodPreset.NEXT_MONTH).resolveWindow(now, utc)

        // Past regular transaction -> excluded from NEXT_MONTH
        transactionRepository.saveTransaction(
            TransactionDraftForSave(
                fromAccountId = checkingEur,
                fromAmount = Amount(-50_00L),
                datetime = instant(2026, 11, 10, 9),
                type = TransactionType.REGULAR,
            ),
            now = now,
        )

        // Future regular income in Dec: +100.00 EUR
        transactionRepository.saveTransaction(
            TransactionDraftForSave(
                fromAccountId = checkingEur,
                fromAmount = Amount(100_00L),
                datetime = instant(2026, 12, 5, 10),
                type = TransactionType.REGULAR,
            ),
            now = now,
        )

        // Recurring scheduled expense on Dec 1: -60.00 EUR
        transactionRepository.saveTransaction(
            TransactionDraftForSave(
                fromAccountId = checkingEur,
                fromAmount = Amount(-60_00L),
                datetime = instant(2026, 1, 1, 8),
                type = TransactionType.SCHEDULED,
                preservedRecurrence = ScheduledRecurrence(
                    frequency = ScheduledFrequency.MONTHLY,
                    startDate = LocalDate(2026, 1, 1),
                    startTime = LocalTime(8, 0),
                    monthlyDayOfMonth = 1,
                ).toWireStringOrNull(),
            ),
            now = now,
        )

        // Scheduled transfer between two included EUR accounts -> nets to 0 in totals
        transactionRepository.saveTransaction(
            TransactionDraftForSave(
                fromAccountId = checkingEur,
                toAccountId = savingsEur,
                fromAmount = Amount(-200_00L),
                toAmount = Amount(200_00L),
                datetime = instant(2026, 12, 10, 9),
                type = TransactionType.SCHEDULED,
            ),
            now = now,
        )

        // One-time scheduled USD income in Dec: +100.00 USD -> +90.00 EUR at 0.9 rate
        transactionRepository.saveTransaction(
            TransactionDraftForSave(
                fromAccountId = walletUsd,
                fromAmount = Amount(100_00L),
                datetime = instant(2026, 12, 15, 12),
                type = TransactionType.SCHEDULED,
            ),
            now = now,
        )

        val regular = blotterRepository.observeRegularTransactionsInRange(window.startInclusive, window.endInclusive).first()
        val scheduled = blotterRepository.observeScheduledTransactions().first()
        val currencies = currencyDao.observeAll().first().associateBy { it.id }

        val planned = PlannerCalculator.buildPlannedTransactions(
            regularTransactions = regular,
            scheduledTransactions = scheduled,
            windowStart = window.startInclusive,
            windowEnd = window.endInclusive,
            now = now,
            timeZone = utc,
        )

        assertEquals(4, planned.size)

        val breakdown = blotterRepository.calculateEntriesTotalsBreakdown(
            entries = planned.map { it.toProjectedBlotterEntry() },
            currencies = currencies,
        )
        // Net EUR = (+100 - 60) + (+100 * 0.9) = +130.00 EUR (transfer excluded from net total)
        assertTrue(breakdown.homeTotal is HomeTotalSummary.Value)
        val homeTotal = breakdown.homeTotal as HomeTotalSummary.Value
        assertEquals(eurId, homeTotal.money.currency.id)
        assertEquals(Amount(130_00L), homeTotal.money.amount)
    }
}
