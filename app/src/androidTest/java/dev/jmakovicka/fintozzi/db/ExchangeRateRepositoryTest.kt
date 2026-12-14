package dev.jmakovicka.fintozzi.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dev.jmakovicka.fintozzi.data.currency.CurrencyPreset
import dev.jmakovicka.fintozzi.data.currency.CurrencySeparator
import dev.jmakovicka.fintozzi.data.currency.ExchangeRateEntry
import dev.jmakovicka.fintozzi.data.repository.CurrencyRepository
import dev.jmakovicka.fintozzi.data.repository.ExchangeRateRepository
import dev.jmakovicka.fintozzi.db.dao.CurrencyExchangeRateDao
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRate
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.SymbolFormat
import dev.jmakovicka.fintozzi.di.AppModule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class ExchangeRateRepositoryTest {

    @get:Rule
    var hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var db: MainDatabase

    @Inject
    lateinit var currencyRepository: CurrencyRepository

    @Inject
    lateinit var exchangeRateRepository: ExchangeRateRepository

    @Inject
    lateinit var exchangeRateDao: CurrencyExchangeRateDao

    private val t0 = Instant.fromEpochMilliseconds(1_700_000_000_000L)

    @Before
    fun setup() {
        hiltRule.inject()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun insertSampleCurrencies() = Pair(
        currencyRepository.createFromPreset(
            CurrencyPreset(
                code = "EUR",
                title = "Euro",
                symbol = "€",
                decimals = 2,
                decimalSeparator = CurrencySeparator.COMMA,
                groupSeparator = CurrencySeparator.SPACE,
                symbolFormat = SymbolFormat.RIGHT_SPACE,
            ),
            now = t0,
        ),
        currencyRepository.createFromPreset(
            CurrencyPreset(
                code = "CZK",
                title = "Czech koruna",
                symbol = "Kč",
                decimals = 2,
                decimalSeparator = CurrencySeparator.COMMA,
                groupSeparator = CurrencySeparator.SPACE,
                symbolFormat = SymbolFormat.RIGHT_SPACE,
            ),
            now = t0,
        ),
    )

    @Test
    fun `save rate stores both directions and observes newest first`() = runBlocking {
        val (eurId, czkId) = insertSampleCurrencies()
        val olderDate = LocalDate(2026, 10, 15)
        val newerDate = LocalDate(2026, 11, 24)

        exchangeRateRepository.saveRate(eurId, czkId, olderDate, 24.5, now = t0)
        exchangeRateRepository.saveRate(eurId, czkId, newerDate, 25.0, now = t0)

        // Both direct and reciprocal rows exist in DB (4 rows total for 2 dates)
        val allRows = exchangeRateDao.getAll()
        assertEquals(4, allRows.size)

        val forwardHistory = exchangeRateRepository.observeRatesForPair(eurId, czkId).first()
        assertEquals(listOf(newerDate, olderDate), forwardHistory.map { it.rateDate })
        assertEquals(25.0, forwardHistory[0].rate, 1e-9)
        assertEquals(24.5, forwardHistory[1].rate, 1e-9)

        val reverseHistory = exchangeRateRepository.observeRatesForPair(czkId, eurId).first()
        assertEquals(listOf(newerDate, olderDate), reverseHistory.map { it.rateDate })
        assertEquals(0.04, reverseHistory[0].rate, 1e-9)
        assertEquals(1.0 / 24.5, reverseHistory[1].rate, 1e-9)

        assertEquals(25.0, exchangeRateRepository.findLatestRate(eurId, czkId)!!, 0.0)
        assertEquals(0.04, exchangeRateRepository.findLatestRate(czkId, eurId)!!, 1e-9)
    }

    @Test
    fun `editing rate date moves both directions and overwrites target date`() = runBlocking {
        val (eurId, czkId) = insertSampleCurrencies()
        val dateA = LocalDate(2026, 11, 1)
        val dateB = LocalDate(2026, 11, 10)

        exchangeRateRepository.saveRate(eurId, czkId, dateA, 25.0, now = t0)
        exchangeRateRepository.saveRate(eurId, czkId, dateB, 25.5, now = t0)

        // Edit the dateA entry, moving it onto dateB with a new rate
        exchangeRateRepository.saveRate(
            fromCurrencyId = eurId,
            toCurrencyId = czkId,
            rateDate = dateB,
            rate = 26.0,
            originalDate = dateA,
            now = t0,
        )

        assertFalse(exchangeRateRepository.hasRateOnDate(eurId, czkId, dateA))
        assertTrue(exchangeRateRepository.hasRateOnDate(eurId, czkId, dateB))
        assertEquals(26.0, exchangeRateRepository.findRate(eurId, czkId, dateB)!!, 0.0)
        assertEquals(1.0 / 26.0, exchangeRateRepository.findRate(czkId, eurId, dateB)!!, 1e-9)
        assertEquals(2, exchangeRateDao.getAll().size)
    }

    @Test
    fun `delete rate removes both directions and one-sided row still resolves`() = runBlocking {
        val (eurId, czkId) = insertSampleCurrencies()
        val date = LocalDate(2026, 11, 20)

        // Simulate a one-sided row from an older backup
        exchangeRateDao.insert(
            CurrencyExchangeRate(
                fromCurrencyId = czkId,
                toCurrencyId = eurId,
                rateDate = date,
                rate = 0.04,
                updateDatetime = t0,
            ),
        )

        assertEquals(25.0, exchangeRateRepository.findRate(eurId, czkId, date)!!, 1e-9)
        val observed = exchangeRateRepository.observeRatesForPair(eurId, czkId).first()
        assertEquals(1, observed.size)
        assertEquals(25.0, observed.first().rate, 1e-9)

        assertTrue(exchangeRateRepository.deleteRate(eurId, czkId, date))
        assertFalse(exchangeRateRepository.deleteRate(eurId, czkId, date))
        assertNull(exchangeRateRepository.findRate(eurId, czkId, date))
        assertTrue(exchangeRateDao.getAll().isEmpty())
    }

    @Test
    fun `save rates persists all direct and inverse pairs atomically`() = runBlocking {
        val (eurId, czkId) = insertSampleCurrencies()
        val d1 = LocalDate(2026, 11, 1)
        val d2 = LocalDate(2026, 11, 2)

        exchangeRateRepository.saveRates(
            entries = listOf(
                ExchangeRateEntry(eurId, czkId, d1, 25.0),
                ExchangeRateEntry(eurId, czkId, d2, 25.5),
            ),
            now = t0,
        )

        assertEquals(4, exchangeRateDao.getAll().size)
        assertEquals(25.0, exchangeRateRepository.findRate(eurId, czkId, d1)!!, 0.0)
        assertEquals(1.0 / 25.0, exchangeRateRepository.findRate(czkId, eurId, d1)!!, 1e-9)
        assertEquals(25.5, exchangeRateRepository.findRate(eurId, czkId, d2)!!, 0.0)
        assertEquals(1.0 / 25.5, exchangeRateRepository.findRate(czkId, eurId, d2)!!, 1e-9)
    }

    @Test
    fun `save rates skips entries referencing deleted currencies without failing valid pairs`() = runBlocking {
        val (eurId, czkId) = insertSampleCurrencies()
        val deletedCurrencyId = CurrencyId(999_999L)
        val date = LocalDate(2026, 11, 5)

        exchangeRateRepository.saveRates(
            entries = listOf(
                ExchangeRateEntry(eurId, czkId, date, 25.0),
                ExchangeRateEntry(eurId, deletedCurrencyId, date, 1.1),
            ),
            now = t0,
        )

        assertEquals(2, exchangeRateDao.getAll().size)
        assertEquals(25.0, exchangeRateRepository.findRate(eurId, czkId, date)!!, 0.0)
        assertEquals(1.0 / 25.0, exchangeRateRepository.findRate(czkId, eurId, date)!!, 1e-9)
    }
}
