package dev.jmakovicka.fintozzi.data.reports

import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.AccountType
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRate
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.RunningBalance
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.ui.reports.impl.computePaddedYRange
import dev.jmakovicka.fintozzi.ui.reports.impl.formatCompactBalanceAxis
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Instant

class TotalsTimeSeriesCalculatorTest {

    private val utc = TimeZone.UTC
    private val epoch = Instant.fromEpochMilliseconds(0)

    private val czk = Currency(
        id = CurrencyId(1L),
        name = "CZK",
        title = "Czech Koruna",
        symbol = "Kč",
        isDefault = true,
    )
    private val eur = Currency(
        id = CurrencyId(2L),
        name = "EUR",
        title = "Euro",
        symbol = "€",
        isDefault = false,
    )
    private val usd = Currency(
        id = CurrencyId(3L),
        name = "USD",
        title = "US Dollar",
        symbol = "$",
        isDefault = false,
    )

    private fun account(
        id: Long,
        title: String,
        currencyId: CurrencyId = czk.id,
        totalAmount: Long = 0L,
        isActive: Boolean = true,
        isIncludeIntoTotals: Boolean = true,
        isIncludeIntoReports: Boolean = true,
        type: AccountType = AccountType.BANK,
    ) = Account(
        id = AccountId(id),
        title = title,
        creationDatetime = epoch,
        currencyId = currencyId,
        totalAmount = Amount(totalAmount),
        type = type,
        isActive = isActive,
        isIncludeIntoTotals = isIncludeIntoTotals,
        isIncludeIntoReports = isIncludeIntoReports,
    )

    private fun rb(
        accountId: Long,
        txId: Long,
        date: LocalDate,
        balance: Long,
    ) = RunningBalance(
        accountId = AccountId(accountId),
        transactionId = TransactionId(txId),
        datetime = date.atTime(12, 0).toInstant(utc),
        balance = Amount(balance),
    )

    @Test
    fun `buildSampleDates produces strictly ascending dates ending at today`() {
        val today = LocalDate(2026, 11, 23)

        for (range in TotalsTimeRange.entries) {
            val dates = TotalsTimeSeriesCalculator.buildSampleDates(
                range = range,
                earliestDate = LocalDate(2015, 3, 10),
                today = today,
            )
            assertTrue(dates.size >= 2, "Expected >=2 dates for $range")
            assertEquals(today, dates.last(), "Last date must equal today for $range")
            for (i in 1 until dates.size) {
                assertTrue(dates[i] > dates[i - 1], "Dates must be strictly ascending for $range")
            }
        }
    }

    @Test
    fun `buildTotalNetWorthChart converts multi-currency accounts historically and preserves continuity across closed zero accounts`() {
        val today = LocalDate(2026, 3, 31)
        val oldBank = account(id = 1L, title = "Old Bank", currencyId = czk.id, totalAmount = 0L, isActive = false)
        val newBank = account(id = 2L, title = "New Bank", currencyId = czk.id, totalAmount = 100_000L, isActive = true)
        val eurWallet = account(id = 3L, title = "EUR Wallet", currencyId = eur.id, totalAmount = 1_000L, isActive = true)
        val excluded = account(
            id = 4L,
            title = "Excluded",
            currencyId = czk.id,
            totalAmount = 999_999L,
            isIncludeIntoTotals = false,
        )
        val closedNonZero = account(
            id = 5L,
            title = "Closed NonZero",
            currencyId = czk.id,
            totalAmount = 50_000L,
            isActive = false,
        )

        val excludedFromReports = account(
            id = 6L,
            title = "Envelope",
            currencyId = czk.id,
            totalAmount = 77_000L,
            isIncludeIntoTotals = true,
            isIncludeIntoReports = false,
        )

        val balances = listOf(
            // Old bank held 100_000 in Jan, transferred to New bank on Feb 15
            rb(1L, 1L, LocalDate(2026, 1, 1), 100_000L),
            rb(1L, 2L, LocalDate(2026, 2, 15), 0L),
            rb(2L, 2L, LocalDate(2026, 2, 15), 100_000L),
            // EUR wallet held 1_000 from Jan 1
            rb(3L, 3L, LocalDate(2026, 1, 1), 1_000L),
            // Excluded & closed non-zero accounts should not affect total
            rb(4L, 4L, LocalDate(2026, 1, 1), 999_999L),
            rb(5L, 5L, LocalDate(2026, 1, 1), 50_000L),
            rb(6L, 6L, LocalDate(2026, 1, 1), 77_000L),
        )

        val rates = listOf(
            // Rate starts Feb 1 (25.0) and changes Mar 15 (26.0)
            // Jan 1 falls back to earliest rate (25.0)
            CurrencyExchangeRate(eur.id, czk.id, LocalDate(2026, 2, 1), 25.0),
            CurrencyExchangeRate(eur.id, czk.id, LocalDate(2026, 3, 15), 26.0),
        )

        assertFalse(TotalsTimeSeriesCalculator.isIncludedInNetWorth(excludedFromReports))

        val chart = TotalsTimeSeriesCalculator.buildTotalNetWorthChart(
            accounts = listOf(oldBank, newBank, eurWallet, excluded, closedNonZero, excludedFromReports),
            runningBalances = balances,
            currencies = mapOf(czk.id to czk, eur.id to eur),
            exchangeRates = rates,
            range = TotalsTimeRange.THREE_MONTHS,
            today = today,
            timeZone = utc,
        )

        assertFalse(chart.hasMissingExchangeRates)
        assertEquals(czk, chart.currency)
        assertEquals(2, chart.includedAccountCount)
        // Start (Dec 31, 2025): 0 before first tx; Jan points: 100_000 + 25_000 = 125_000
        // Today (Mar 31, 2026): 100_000 + 26_000 = 126_000
        assertEquals(Amount(126_000L), chart.currentAmount)
        val midFebPoint = chart.points.first { it.date >= LocalDate(2026, 2, 15) && it.date < LocalDate(2026, 3, 15) }
        assertEquals(Amount(125_000L), midFebPoint.amount)
        val janPoint = chart.points.first { it.date >= LocalDate(2026, 1, 2) && it.date < LocalDate(2026, 2, 1) }
        assertEquals(Amount(125_000L), janPoint.amount)
    }

    @Test
    fun `buildTotalNetWorthChart flags missing exchange rates when currency pair has no rate`() {
        val today = LocalDate(2026, 4, 15)
        val usdAcc = account(id = 1L, title = "USD Account", currencyId = usd.id, totalAmount = 500_00L)
        val chart = TotalsTimeSeriesCalculator.buildTotalNetWorthChart(
            accounts = listOf(usdAcc),
            runningBalances = listOf(rb(1L, 1L, LocalDate(2026, 4, 1), 500_00L)),
            currencies = mapOf(czk.id to czk, usd.id to usd),
            exchangeRates = emptyList(),
            range = TotalsTimeRange.ONE_MONTH,
            today = today,
            timeZone = utc,
        )
        assertTrue(chart.hasMissingExchangeRates)
        assertEquals(czk, chart.currency)
    }

    @Test
    fun `buildSingleAccountChart tracks native currency balances including negative liabilities`() {
        val today = LocalDate(2026, 4, 15)
        val mortgage = account(
            id = 9L,
            title = "Mortgage",
            currencyId = eur.id,
            totalAmount = -180_000_00L,
            type = AccountType.LIABILITY,
        )
        val balances = listOf(
            rb(9L, 1L, LocalDate(2026, 3, 1), -200_000_00L),
            rb(9L, 2L, LocalDate(2026, 4, 1), -180_000_00L),
        )

        val chart = TotalsTimeSeriesCalculator.buildSingleAccountChart(
            account = mortgage,
            runningBalances = balances,
            currency = eur,
            range = TotalsTimeRange.ONE_MONTH,
            today = today,
            timeZone = utc,
        )

        assertEquals(eur, chart.currency)
        assertFalse(chart.hasMissingExchangeRates)
        assertEquals(Amount(-200_000_00L), chart.startAmount)
        assertEquals(Amount(-180_000_00L), chart.currentAmount)
        assertEquals(Amount(20_000_00L), chart.deltaAmount)
        assertEquals(10.0, chart.deltaPercent!!, 0.01)
    }

    @Test
    fun `computePaddedYRange and formatCompactBalanceAxis handle positive, negative, and flat ranges`() {
        val (zeroMin, zeroMax) = computePaddedYRange(listOf(0.0, 0.0))
        assertEquals(0.0, zeroMin)
        assertEquals(1.0, zeroMax)

        val (nearZeroMin, _) = computePaddedYRange(listOf(50.0, 1_000.0))
        assertEquals(0.0, nearZeroMin)

        val (zoomMin, zoomMax) = computePaddedYRange(listOf(800.0, 900.0))
        assertTrue(zoomMin > 0.0 && zoomMin < 800.0)
        assertTrue(zoomMax > 900.0)

        val (negMin, negMax) = computePaddedYRange(listOf(-4_000.0, -3_600.0))
        assertTrue(negMin < -4_000.0)
        assertTrue(negMax > -3_600.0 && negMax <= 0.0)

        val (flatMin, flatMax) = computePaddedYRange(listOf(500.0, 500.0))
        assertTrue(flatMin < 500.0 && flatMax > 500.0)

        assertEquals("0", formatCompactBalanceAxis(0.0))
        assertEquals("46.5M", formatCompactBalanceAxis(46_500_000.0))
        assertEquals("-3.7M", formatCompactBalanceAxis(-3_700_000.0))
        assertEquals("828.5K", formatCompactBalanceAxis(828_500.0))
    }

    @Test
    fun `earliest-rate fallback rejects non-finite reciprocal rates`() {
        val today = LocalDate(2026, 4, 15)
        val eurAccount = account(id = 3L, title = "EUR", currencyId = eur.id, totalAmount = 100_00L)
        val balances = listOf(rb(3L, 1L, LocalDate(2026, 1, 1), 100_00L))
        // Subnormal positive inverse rate whose reciprocal overflows to Infinity
        val badRates = listOf(
            CurrencyExchangeRate(
                fromCurrencyId = czk.id,
                toCurrencyId = eur.id,
                rateDate = LocalDate(2026, 4, 10),
                rate = Double.MIN_VALUE,
            ),
        )

        val chart = TotalsTimeSeriesCalculator.buildTotalNetWorthChart(
            accounts = listOf(eurAccount),
            runningBalances = balances,
            currencies = mapOf(czk.id to czk, eur.id to eur),
            exchangeRates = badRates,
            range = TotalsTimeRange.ONE_MONTH,
            today = today,
            timeZone = utc,
        )

        assertTrue(chart.hasMissingExchangeRates)
        assertTrue(chart.points.all { it.amount.isZero })
    }
}
