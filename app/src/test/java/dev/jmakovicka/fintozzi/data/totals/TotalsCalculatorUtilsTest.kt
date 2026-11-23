package dev.jmakovicka.fintozzi.data.totals

import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRate
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import kotlinx.datetime.LocalDate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class TotalsCalculatorUtilsTest {

    private val eur = Currency(id = CurrencyId(1), name = "EUR", title = "Euro", symbol = "€", sortOrder = 2)
    private val usd = Currency(id = CurrencyId(2), name = "USD", title = "US Dollar", symbol = "$", sortOrder = 1)
    private val czk = Currency(id = CurrencyId(3), name = "CZK", title = "Czech Koruna", symbol = "Kč", sortOrder = 3)

    @Test
    fun `selectValidRate ignores zero, negative, and non-finite rates`() {
        assertNull(
            TotalsCalculatorUtils.selectValidRate(
                directRate = 0.0,
                directDate = LocalDate(2025, 1, 1),
                inverseRate = -2.0,
                inverseDate = LocalDate(2025, 1, 2),
            ),
        )
        assertNull(
            TotalsCalculatorUtils.selectValidRate(
                directRate = Double.NaN,
                directDate = LocalDate(2025, 1, 1),
                inverseRate = Double.POSITIVE_INFINITY,
                inverseDate = LocalDate(2025, 1, 2),
            ),
        )
    }

    @Test
    fun `selectValidRate falls back to valid inverse when direct is non-positive`() {
        val rate = TotalsCalculatorUtils.selectValidRate(
            directRate = 0.0,
            directDate = LocalDate(2025, 2, 1),
            inverseRate = 2.0,
            inverseDate = LocalDate(2025, 1, 1),
        )
        assertEquals(0.5, rate!!, 1e-9)
    }

    @Test
    fun `selectValidRate prefers newer inverse rate over stale direct rate`() {
        val rate = TotalsCalculatorUtils.selectValidRate(
            directRate = 0.9,
            directDate = LocalDate(2025, 1, 1),
            inverseRate = 1.25,
            inverseDate = LocalDate(2025, 1, 10),
        )
        assertEquals(0.8, rate!!, 1e-9)
    }

    @Test
    fun `selectValidRate prefers direct rate on equal dates`() {
        val date = LocalDate(2025, 1, 10)
        val rate = TotalsCalculatorUtils.selectValidRate(
            directRate = 0.9,
            directDate = date,
            inverseRate = 1.25,
            inverseDate = date,
        )
        assertEquals(0.9, rate!!, 1e-9)
    }

    @Test
    fun `findLatestRate uses most recent rate per direction`() {
        val latest = TotalsCalculatorUtils.buildLatestRateMap(
            listOf(
                CurrencyExchangeRate(eur.id, usd.id, LocalDate(2025, 1, 1), 1.05),
                CurrencyExchangeRate(eur.id, usd.id, LocalDate(2025, 2, 1), 1.10),
                CurrencyExchangeRate(usd.id, eur.id, LocalDate(2025, 1, 15), 0.95),
            ),
        )
        assertEquals(1.10, TotalsCalculatorUtils.findLatestRate(latest, eur.id, usd.id)!!, 1e-9)
        assertEquals(1.0 / 1.10, TotalsCalculatorUtils.findLatestRate(latest, usd.id, eur.id)!!, 1e-9)
    }

    @Test
    fun `resolveHomeCurrency prefers default then single preferred currency then fallback then sortOrder`() {
        val noDefault = listOf(eur, usd, czk).associateBy { it.id }

        assertEquals(
            czk,
            TotalsCalculatorUtils.resolveHomeCurrency(
                currencies = noDefault,
                preferredCurrencies = listOf(czk, czk),
                fallbackCurrency = eur,
            ),
        )
        assertEquals(
            eur,
            TotalsCalculatorUtils.resolveHomeCurrency(
                currencies = noDefault,
                preferredCurrencies = listOf(czk, usd),
                fallbackCurrency = eur,
            ),
        )
        assertEquals(
            usd,
            TotalsCalculatorUtils.resolveHomeCurrency(
                currencies = noDefault,
                preferredCurrencies = listOf(czk, usd),
            ),
        )

        val withDefault = listOf(eur, usd, czk.copy(isDefault = true)).associateBy { it.id }
        assertEquals(
            czk.copy(isDefault = true),
            TotalsCalculatorUtils.resolveHomeCurrency(
                currencies = withDefault,
                preferredCurrencies = listOf(eur),
            ),
        )
    }
}
