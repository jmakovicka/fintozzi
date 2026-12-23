package dev.jmakovicka.fintozzi.data.blotter

import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRate
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Money
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.views.BlotterEntry
import kotlinx.datetime.LocalDate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.time.Instant

class BlotterSubtotalCalculatorTest {

    private val eur = Currency(id = CurrencyId(1), name = "EUR", title = "Euro", symbol = "€", isDefault = true, decimals = 2)
    private val usd = Currency(id = CurrencyId(2), name = "USD", title = "US Dollar", symbol = "$", isDefault = false, decimals = 2)
    private val jpy = Currency(id = CurrencyId(3), name = "JPY", title = "Japanese Yen", symbol = "¥", isDefault = false, decimals = 0)

    private val currencies = mapOf(eur.id to eur, usd.id to usd, jpy.id to jpy)

    @Test
    fun `empty selection returns zero in fallback currency or home currency`() {
        assertEquals(
            BlotterSubtotalResult.Value(Money(Amount.ZERO, usd)),
            BlotterSubtotalCalculator.calculate(
                entries = emptyList(),
                currencies = currencies,
                exchangeRates = emptyList(),
                fallbackCurrencyId = usd.id,
            ),
        )
        assertEquals(
            BlotterSubtotalResult.Value(Money(Amount.ZERO, eur)),
            BlotterSubtotalCalculator.calculate(
                entries = emptyList(),
                currencies = currencies,
                exchangeRates = emptyList(),
                fallbackCurrencyId = null,
            ),
        )
        assertEquals(
            BlotterSubtotalResult.Empty,
            BlotterSubtotalCalculator.calculate(
                entries = emptyList(),
                currencies = emptyMap(),
                exchangeRates = emptyList(),
                fallbackCurrencyId = null,
            ),
        )
    }

    @Test
    fun `single currency selection sums natively without needing exchange rates`() {
        val entries = listOf(
            entry(id = 1, fromAccountId = 10, fromCurrencyId = usd.id, fromAmount = -12_50L),
            entry(id = 2, fromAccountId = 11, fromCurrencyId = usd.id, fromAmount = -7_50L),
            entry(id = 3, fromAccountId = 10, fromCurrencyId = usd.id, fromAmount = 5_00L),
        )

        assertEquals(
            BlotterSubtotalResult.Value(Money(Amount(-15_00L), usd)),
            BlotterSubtotalCalculator.calculate(
                entries = entries,
                currencies = currencies,
                exchangeRates = emptyList(),
            ),
        )
    }

    @Test
    fun `mixed currency selection converts to home currency using latest rates`() {
        val entries = listOf(
            entry(id = 1, fromAccountId = 10, fromCurrencyId = eur.id, fromAmount = -10_00L),
            entry(id = 2, fromAccountId = 11, fromCurrencyId = usd.id, fromAmount = -20_00L),
            entry(id = 3, fromAccountId = 12, fromCurrencyId = jpy.id, fromAmount = -1_000L),
        )
        val rates = listOf(
            // Older USD->EUR rate (0.80) should be superseded by newer rate (0.90)
            CurrencyExchangeRate(fromCurrencyId = usd.id, toCurrencyId = eur.id, rateDate = LocalDate(2026, 1, 1), rate = 0.80),
            CurrencyExchangeRate(fromCurrencyId = usd.id, toCurrencyId = eur.id, rateDate = LocalDate(2026, 12, 1), rate = 0.90),
            // Inverse rate EUR->JPY (100 JPY per EUR => 1000 JPY = 10.00 EUR)
            CurrencyExchangeRate(fromCurrencyId = eur.id, toCurrencyId = jpy.id, rateDate = LocalDate(2026, 12, 1), rate = 100.0),
        )

        // -10.00 EUR + (-20.00 * 0.90 = -18.00 EUR) + (-1000 / 100 = -10.00 EUR) = -38.00 EUR
        assertEquals(
            BlotterSubtotalResult.Value(Money(Amount(-38_00L), eur)),
            BlotterSubtotalCalculator.calculate(
                entries = entries,
                currencies = currencies,
                exchangeRates = rates,
            ),
        )
    }

    @Test
    fun `mixed currency selection returns MissingExchangeRate when rate is unavailable`() {
        val entries = listOf(
            entry(id = 1, fromAccountId = 10, fromCurrencyId = eur.id, fromAmount = -10_00L),
            entry(id = 2, fromAccountId = 11, fromCurrencyId = usd.id, fromAmount = -20_00L),
        )

        assertEquals(
            BlotterSubtotalResult.MissingExchangeRate,
            BlotterSubtotalCalculator.calculate(
                entries = entries,
                currencies = currencies,
                exchangeRates = emptyList(),
            ),
        )
    }

    @Test
    fun `account blotter uses incoming transfer leg when viewedAccountId matches toAccountId`() {
        val transfer = entry(
            id = 1,
            fromAccountId = 10,
            fromCurrencyId = eur.id,
            fromAmount = -100_00L,
            toAccountId = 20,
            toCurrencyId = usd.id,
            toAmount = 110_00L,
        )

        // Viewed from destination USD account -> +110.00 USD
        assertEquals(
            BlotterSubtotalResult.Value(Money(Amount(110_00L), usd)),
            BlotterSubtotalCalculator.calculate(
                entries = listOf(transfer),
                currencies = currencies,
                exchangeRates = emptyList(),
                viewedAccountId = AccountId(20),
            ),
        )
        // Viewed from source EUR account -> -100.00 EUR
        assertEquals(
            BlotterSubtotalResult.Value(Money(Amount(-100_00L), eur)),
            BlotterSubtotalCalculator.calculate(
                entries = listOf(transfer),
                currencies = currencies,
                exchangeRates = emptyList(),
                viewedAccountId = AccountId(10),
            ),
        )
        // Viewed from global blotter -> -100.00 EUR (fromAccount side)
        assertEquals(
            BlotterSubtotalResult.Value(Money(Amount(-100_00L), eur)),
            BlotterSubtotalCalculator.calculate(
                entries = listOf(transfer),
                currencies = currencies,
                exchangeRates = emptyList(),
                viewedAccountId = null,
            ),
        )
    }

    private fun entry(
        id: Long,
        fromAccountId: Long,
        fromCurrencyId: CurrencyId,
        fromAmount: Long,
        toAccountId: Long? = null,
        toCurrencyId: CurrencyId? = null,
        toAmount: Long = 0L,
    ): BlotterEntry = BlotterEntry(
        transaction = Transaction(
            id = TransactionId(id),
            fromAccountId = AccountId(fromAccountId),
            toAccountId = toAccountId?.let(::AccountId),
            datetime = Instant.fromEpochMilliseconds(1_740_000_000_000L),
            fromAmount = Amount(fromAmount),
            toAmount = Amount(toAmount),
        ),
        fromAccount = BlotterEntry.Companion.Account(
            title = "Account $fromAccountId",
            currencyId = fromCurrencyId,
            isIncludeIntoTotals = true,
            isIncludeIntoReports = true,
        ),
        toAccount = if (toAccountId != null && toCurrencyId != null) {
            BlotterEntry.Companion.Account(
                title = "Account $toAccountId",
                currencyId = toCurrencyId,
                isIncludeIntoTotals = true,
                isIncludeIntoReports = true,
            )
        } else {
            null
        },
        category = null,
        tagIdsCsv = null,
        payeeTitle = null,
        fromAccountBalance = null,
        toAccountBalance = null,
    )
}
