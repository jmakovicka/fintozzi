package dev.jmakovicka.fintozzi.data.notification

import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.math.BigDecimal

class NotificationTransactionAmountsTest {

    private val eur = Currency(id = CurrencyId(1), name = "EUR", title = "Euro", symbol = "€", decimals = 2)
    private val usd = Currency(id = CurrencyId(2), name = "USD", title = "US Dollar", symbol = "$", decimals = 2)
    private val jpy = Currency(id = CurrencyId(3), name = "JPY", title = "Japanese Yen", symbol = "¥", decimals = 0)

    @Test
    fun `regular foreign-currency expense populates originalCurrency and zeroes fromAmount`() {
        val result = NotificationTransactionProcessor.resolveTransactionAmounts(
            price = BigDecimal("1500"),
            isIncome = false,
            fromCurrency = eur,
            toCurrency = null,
            matchedCurrency = jpy,
            isTransfer = false,
        )
        assertNotNull(result)
        assertEquals(Amount.ZERO, result!!.fromAmount)
        assertEquals(Amount.ZERO, result.toAmount)
        assertEquals(jpy, result.originalCurrency)
        assertEquals(Amount(-1_500L), result.originalFromAmount)
    }

    @Test
    fun `same-currency transfer with matching currency sets both legs and no originalCurrency`() {
        val result = NotificationTransactionProcessor.resolveTransactionAmounts(
            price = BigDecimal("42.50"),
            isIncome = false,
            fromCurrency = eur,
            toCurrency = eur,
            matchedCurrency = eur,
            isTransfer = true,
        )
        assertNotNull(result)
        assertEquals(Amount(-4_250L), result!!.fromAmount)
        assertEquals(Amount(4_250L), result.toAmount)
        assertNull(result.originalCurrency)
        assertEquals(Amount.ZERO, result.originalFromAmount)
    }

    @Test
    fun `same-currency transfer with unrelated foreign currency is rejected`() {
        val result = NotificationTransactionProcessor.resolveTransactionAmounts(
            price = BigDecimal("1500"),
            isIncome = false,
            fromCurrency = eur,
            toCurrency = eur,
            matchedCurrency = jpy,
            isTransfer = true,
        )
        assertNull(result)
    }

    @Test
    fun `cross-currency transfer with destination currency populates only toAmount and no originalCurrency`() {
        val result = NotificationTransactionProcessor.resolveTransactionAmounts(
            price = BigDecimal("1500"),
            isIncome = false,
            fromCurrency = eur,
            toCurrency = jpy,
            matchedCurrency = jpy,
            isTransfer = true,
        )
        assertNotNull(result)
        assertEquals(Amount.ZERO, result!!.fromAmount)
        assertEquals(Amount(1_500L), result.toAmount)
        assertNull(result.originalCurrency)
        assertEquals(Amount.ZERO, result.originalFromAmount)
    }

    @Test
    fun `cross-currency transfer with source currency populates only fromAmount`() {
        val result = NotificationTransactionProcessor.resolveTransactionAmounts(
            price = BigDecimal("100.00"),
            isIncome = false,
            fromCurrency = eur,
            toCurrency = usd,
            matchedCurrency = eur,
            isTransfer = true,
        )
        assertNotNull(result)
        assertEquals(Amount(-10_000L), result!!.fromAmount)
        assertEquals(Amount.ZERO, result.toAmount)
        assertNull(result.originalCurrency)
        assertEquals(Amount.ZERO, result.originalFromAmount)
    }

    @Test
    fun `cross-currency transfer without currency code avoids 1-to-1 crediting toAccount`() {
        val result = NotificationTransactionProcessor.resolveTransactionAmounts(
            price = BigDecimal("100.00"),
            isIncome = false,
            fromCurrency = eur,
            toCurrency = usd,
            matchedCurrency = null,
            isTransfer = true,
        )
        assertNotNull(result)
        assertEquals(Amount(-10_000L), result!!.fromAmount)
        assertEquals(Amount.ZERO, result.toAmount)
        assertNull(result.originalCurrency)
    }
}
