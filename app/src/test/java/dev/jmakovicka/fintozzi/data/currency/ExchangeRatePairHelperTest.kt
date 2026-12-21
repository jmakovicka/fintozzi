package dev.jmakovicka.fintozzi.data.currency

import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRate
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import kotlinx.datetime.LocalDate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ExchangeRatePairHelperTest {

    private val czk = Currency(id = CurrencyId(1L), name = "CZK", title = "Czech koruna", symbol = "Kč", isDefault = true)
    private val eur = Currency(id = CurrencyId(2L), name = "EUR", title = "Euro", symbol = "€", isDefault = false)
    private val usd = Currency(id = CurrencyId(3L), name = "USD", title = "US dollar", symbol = "$", isDefault = false)

    @Test
    fun `is valid rate rejects non-positive and overflowing reciprocals`() {
        assertTrue(ExchangeRatePairHelper.isValidRate(25.25))
        assertTrue(ExchangeRatePairHelper.isValidRate(0.00001))
        assertFalse(ExchangeRatePairHelper.isValidRate(0.0))
        assertFalse(ExchangeRatePairHelper.isValidRate(-1.5))
        assertFalse(ExchangeRatePairHelper.isValidRate(Double.NaN))
        assertFalse(ExchangeRatePairHelper.isValidRate(Double.POSITIVE_INFINITY))
        assertFalse(ExchangeRatePairHelper.isValidRate(Double.MIN_VALUE))
    }

    @Test
    fun `resolve pair history deduplicates prefers direct and falls back to reciprocal`() {
        val d1 = LocalDate(2026, 10, 1)
        val d2 = LocalDate(2026, 11, 1)
        val d3 = LocalDate(2026, 11, 20)

        val raw = listOf(
            // Both directions on d2 -> direct should win without rounding drift
            CurrencyExchangeRate(eur.id, czk.id, d2, 25.0),
            CurrencyExchangeRate(czk.id, eur.id, d2, 0.0399999),
            // Only reciprocal on d3 -> should invert to 25.0
            CurrencyExchangeRate(czk.id, eur.id, d3, 0.04),
            // Direct only on d1
            CurrencyExchangeRate(eur.id, czk.id, d1, 24.5),
            // Unrelated pair -> ignored
            CurrencyExchangeRate(usd.id, czk.id, d3, 23.0),
            // Invalid zero rate -> ignored
            CurrencyExchangeRate(eur.id, czk.id, LocalDate(2026, 12, 1), 0.0),
        )

        val resolved = ExchangeRatePairHelper.resolvePairHistory(eur.id, czk.id, raw)
        assertEquals(listOf(d3, d2, d1), resolved.map { it.rateDate })
        assertEquals(25.0, resolved[0].rate, 1e-9)
        assertEquals(25.0, resolved[1].rate, 0.0)
        assertEquals(24.5, resolved[2].rate, 0.0)
    }

    @Test
    fun `resolve rate for date prefers direct over reciprocal`() {
        val date = LocalDate(2026, 11, 24)
        val rows = listOf(
            CurrencyExchangeRate(czk.id, eur.id, date, 0.04),
            CurrencyExchangeRate(eur.id, czk.id, date, 25.12345),
        )
        assertEquals(25.12345, ExchangeRatePairHelper.resolveRateForDate(eur.id, czk.id, rows)!!, 0.0)
        assertEquals(0.04, ExchangeRatePairHelper.resolveRateForDate(czk.id, eur.id, rows)!!, 0.0)

        val inverseOnly = listOf(CurrencyExchangeRate(czk.id, eur.id, date, 0.04))
        assertEquals(25.0, ExchangeRatePairHelper.resolveRateForDate(eur.id, czk.id, inverseOnly)!!, 1e-9)
        assertNull(ExchangeRatePairHelper.resolveRateForDate(eur.id, eur.id, rows))
    }

    @Test
    fun `resolve initial pair uses home currency and handles updates`() {
        assertNull(ExchangeRatePairHelper.resolveInitialPair(emptyList(), null, null))
        assertNull(ExchangeRatePairHelper.resolveInitialPair(listOf(czk), null, null))

        // Home currency (CZK) is picked as From even if not first in list
        val initial = ExchangeRatePairHelper.resolveInitialPair(listOf(eur, czk, usd), null, null)
        assertEquals(czk.id to eur.id, initial)

        // Preserves valid user selection
        val preserved = ExchangeRatePairHelper.resolveInitialPair(listOf(eur, czk, usd), usd.id, eur.id)
        assertEquals(usd.id to eur.id, preserved)

        // Recovers when previously selected To currency is deleted
        val recovered = ExchangeRatePairHelper.resolveInitialPair(listOf(czk, eur), czk.id, usd.id)
        assertEquals(czk.id to eur.id, recovered)

        // Recovers when previously selected From currency is deleted and To was home currency
        val recoveredAfterFromDeleted = ExchangeRatePairHelper.resolveInitialPair(
            currencies = listOf(czk, usd),
            currentFromId = eur.id,
            currentToId = czk.id,
        )
        assertEquals(czk.id to usd.id, recoveredAfterFromDeleted)

        // Preserves surviving To currency when previously selected From currency is deleted
        val preservedSurvivingTo = ExchangeRatePairHelper.resolveInitialPair(
            currencies = listOf(czk, usd),
            currentFromId = eur.id,
            currentToId = usd.id,
        )
        assertEquals(czk.id to usd.id, preservedSurvivingTo)
    }

    @Test
    fun `parse persisted pair validates distinct positive ids`() {
        assertEquals(czk.id to eur.id, ExchangeRatePairHelper.parsePersistedPair(czk.id.value, eur.id.value))
        assertNull(ExchangeRatePairHelper.parsePersistedPair(null, eur.id.value))
        assertNull(ExchangeRatePairHelper.parsePersistedPair(czk.id.value, null))
        assertNull(ExchangeRatePairHelper.parsePersistedPair(0L, eur.id.value))
        assertNull(ExchangeRatePairHelper.parsePersistedPair(czk.id.value, -1L))
        assertNull(ExchangeRatePairHelper.parsePersistedPair(czk.id.value, czk.id.value))
    }

    @Test
    fun `selecting opposite side swaps pair to keep distinct`() {
        val list = listOf(czk, eur, usd)

        // Selecting From = EUR when currently (CZK, EUR) swaps to (EUR, CZK)
        assertEquals(
            eur.id to czk.id,
            ExchangeRatePairHelper.selectFromCurrency(list, eur.id, czk.id, eur.id),
        )
        // Selecting From = USD when currently (CZK, EUR) changes to (USD, EUR)
        assertEquals(
            usd.id to eur.id,
            ExchangeRatePairHelper.selectFromCurrency(list, usd.id, czk.id, eur.id),
        )
        // Selecting To = CZK when currently (CZK, EUR) swaps to (EUR, CZK)
        assertEquals(
            eur.id to czk.id,
            ExchangeRatePairHelper.selectToCurrency(list, czk.id, czk.id, eur.id),
        )
        // Flip swaps cleanly
        assertEquals(eur.id to czk.id, ExchangeRatePairHelper.flipPair(czk.id, eur.id))
    }
}
