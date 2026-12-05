package dev.jmakovicka.fintozzi.data.account

import dev.jmakovicka.fintozzi.data.totals.CurrencyTotalsBreakdown
import dev.jmakovicka.fintozzi.data.totals.HomeTotalSummary
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.AccountType
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRate
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Money
import dev.jmakovicka.fintozzi.ui.common.AmountSign
import dev.jmakovicka.fintozzi.ui.account.impl.buildAccountSubtitle
import dev.jmakovicka.fintozzi.ui.account.impl.toUiModel
import kotlinx.datetime.LocalDate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Instant

class AccountTotalCalculatorTest {

    private val eur = Currency(
        id = CurrencyId(1),
        name = "EUR",
        title = "Euro",
        symbol = "€",
        isDefault = true,
    )
    private val usd = Currency(
        id = CurrencyId(2),
        name = "USD",
        title = "US Dollar",
        symbol = "$",
        isDefault = false,
    )
    private val gbp = Currency(
        id = CurrencyId(3),
        name = "GBP",
        title = "British Pound",
        symbol = "£",
        isDefault = false,
    )

    @Test
    fun `sums active included accounts using latest direct and inverse rates`() {
        val accounts = listOf(
            sampleAccount(id = 1, currencyId = eur.id, totalAmount = 10_000L),
            sampleAccount(id = 2, currencyId = usd.id, totalAmount = 20_000L),
            sampleAccount(id = 3, currencyId = gbp.id, totalAmount = 10_000L),
            // Excluded from totals
            sampleAccount(id = 4, currencyId = eur.id, totalAmount = 99_999L, isIncludeIntoTotals = false),
            // Closed account
            sampleAccount(id = 5, currencyId = eur.id, totalAmount = 88_888L, isActive = false),
        )
        val rates = listOf(
            // Older direct rate USD -> EUR (should be superseded)
            CurrencyExchangeRate(
                fromCurrencyId = usd.id,
                toCurrencyId = eur.id,
                rateDate = LocalDate(2025, 1, 1),
                rate = 0.5,
            ),
            // Latest direct rate USD -> EUR
            CurrencyExchangeRate(
                fromCurrencyId = usd.id,
                toCurrencyId = eur.id,
                rateDate = LocalDate(2026, 1, 1),
                rate = 0.9,
            ),
            // Inverse rate EUR -> GBP = 0.8 => GBP -> EUR = 1.25
            CurrencyExchangeRate(
                fromCurrencyId = eur.id,
                toCurrencyId = gbp.id,
                rateDate = LocalDate(2026, 2, 1),
                rate = 0.8,
            ),
        )

        val result = AccountTotalCalculator.calculateHomeTotal(
            accounts = accounts,
            currencies = listOf(eur, usd, gbp).associateBy { it.id },
            exchangeRates = rates,
        )

        // 10_000 + 20_000 * 0.9 (18_000) + 10_000 / 0.8 (12_500) = 40_500
        assertEquals(AccountsTotalResult.Value(Money(Amount(40_500L), eur)), result)
    }

    @Test
    fun `returns missing exchange rate when conversion rate is absent`() {
        val accounts = listOf(
            sampleAccount(id = 1, currencyId = eur.id, totalAmount = 10_000L),
            sampleAccount(id = 2, currencyId = usd.id, totalAmount = 5_000L),
        )

        val result = AccountTotalCalculator.calculateHomeTotal(
            accounts = accounts,
            currencies = listOf(eur, usd).associateBy { it.id },
            exchangeRates = emptyList(),
        )

        assertTrue(result is AccountsTotalResult.MissingExchangeRate)
        val missing = result as AccountsTotalResult.MissingExchangeRate
        assertEquals(eur, missing.homeCurrency)
        assertEquals(usd, missing.missingCurrency)
    }

    @Test
    fun `breakdown groups active included accounts by currency with home first and matches home total`() {
        val accounts = listOf(
            sampleAccount(id = 1, currencyId = usd.id, totalAmount = 15_000L),
            sampleAccount(id = 2, currencyId = usd.id, totalAmount = 5_000L),
            sampleAccount(id = 3, currencyId = eur.id, totalAmount = 10_000L),
            sampleAccount(id = 4, currencyId = gbp.id, totalAmount = 10_000L),
            sampleAccount(id = 5, currencyId = eur.id, totalAmount = 99_999L, isIncludeIntoTotals = false),
            sampleAccount(id = 6, currencyId = usd.id, totalAmount = 88_888L, isActive = false),
        )
        val rates = listOf(
            CurrencyExchangeRate(
                fromCurrencyId = usd.id,
                toCurrencyId = eur.id,
                rateDate = LocalDate(2026, 1, 1),
                rate = 0.9,
            ),
            CurrencyExchangeRate(
                fromCurrencyId = eur.id,
                toCurrencyId = gbp.id,
                rateDate = LocalDate(2026, 2, 1),
                rate = 0.8,
            ),
        )
        val currencyMap = listOf(eur, usd, gbp).associateBy { it.id }

        val breakdown = AccountTotalCalculator.calculateTotalsBreakdown(
            accounts = accounts,
            currencies = currencyMap,
            exchangeRates = rates,
        )
        val homeTotal = AccountTotalCalculator.calculateHomeTotal(
            accounts = accounts,
            currencies = currencyMap,
            exchangeRates = rates,
        ) as AccountsTotalResult.Value

        assertEquals(HomeTotalSummary.Value(homeTotal.money), breakdown.homeTotal)
        assertEquals(listOf("EUR", "GBP", "USD"), breakdown.entries.map { it.currency.name })

        val eurEntry = breakdown.entries[0]
        assertTrue(eurEntry.isHomeCurrency)
        assertEquals(Money(Amount(10_000L), eur), eurEntry.total)
        assertEquals(Money(Amount(10_000L), eur), eurEntry.convertedTotal)
        assertEquals(1, eurEntry.itemCount)
        assertNull(eurEntry.exchangeRate)

        val gbpEntry = breakdown.entries[1]
        assertFalse(gbpEntry.isHomeCurrency)
        assertEquals(Money(Amount(10_000L), gbp), gbpEntry.total)
        assertEquals(Money(Amount(12_500L), eur), gbpEntry.convertedTotal)
        assertEquals(1, gbpEntry.itemCount)
        assertEquals(1.25, gbpEntry.exchangeRate!!, 1e-9)

        val usdEntry = breakdown.entries[2]
        assertFalse(usdEntry.isHomeCurrency)
        assertEquals(Money(Amount(20_000L), usd), usdEntry.total)
        assertEquals(Money(Amount(18_000L), eur), usdEntry.convertedTotal)
        assertEquals(2, usdEntry.itemCount)
        assertEquals(0.9, usdEntry.exchangeRate!!, 1e-9)
    }

    @Test
    fun `breakdown preserves per-currency totals when some exchange rates are missing`() {
        val accounts = listOf(
            sampleAccount(id = 1, currencyId = eur.id, totalAmount = 10_000L),
            sampleAccount(id = 2, currencyId = usd.id, totalAmount = 20_000L),
            sampleAccount(id = 3, currencyId = gbp.id, totalAmount = 5_000L),
        )
        val rates = listOf(
            CurrencyExchangeRate(
                fromCurrencyId = usd.id,
                toCurrencyId = eur.id,
                rateDate = LocalDate(2026, 1, 1),
                rate = 0.9,
            ),
        )

        val breakdown = AccountTotalCalculator.calculateTotalsBreakdown(
            accounts = accounts,
            currencies = listOf(eur, usd, gbp).associateBy { it.id },
            exchangeRates = rates,
        )

        assertEquals(
            HomeTotalSummary.MissingExchangeRates(homeCurrency = eur, missingCurrencies = listOf(gbp)),
            breakdown.homeTotal,
        )
        assertEquals(3, breakdown.entries.size)
        val gbpEntry = breakdown.entries.first { it.currency.id == gbp.id }
        assertEquals(Money(Amount(5_000L), gbp), gbpEntry.total)
        assertNull(gbpEntry.convertedTotal)
        assertNull(gbpEntry.exchangeRate)

        val usdEntry = breakdown.entries.first { it.currency.id == usd.id }
        assertEquals(Money(Amount(18_000L), eur), usdEntry.convertedTotal)
    }

    @Test
    fun `breakdown returns zero home total when no accounts are included and empty when no currencies`() {
        val excluded = listOf(
            sampleAccount(id = 1, currencyId = eur.id, totalAmount = 10_000L, isIncludeIntoTotals = false),
        )
        val noIncluded = AccountTotalCalculator.calculateTotalsBreakdown(
            accounts = excluded,
            currencies = mapOf(eur.id to eur),
            exchangeRates = emptyList(),
        )
        assertTrue(noIncluded.entries.isEmpty())
        assertEquals(HomeTotalSummary.Value(Money.zero(eur)), noIncluded.homeTotal)

        assertEquals(
            CurrencyTotalsBreakdown.EMPTY,
            AccountTotalCalculator.calculateTotalsBreakdown(
                accounts = excluded,
                currencies = emptyMap(),
                exchangeRates = emptyList(),
            ),
        )
    }

    @Test
    fun `maps credit card with limit to available credit and progress`() {
        val card = sampleAccount(
            id = 10,
            currencyId = eur.id,
            type = AccountType.CREDIT_CARD,
            totalAmount = -25_000L,
            totalLimit = -100_000L,
        )

        val uiModel = card.toUiModel(eur)
        assertEquals(AmountSign.POSITIVE, uiModel.primaryAmountSign)
        assertEquals(AmountSign.NEGATIVE, uiModel.secondaryAmountSign)
        assertEquals(0.75f, uiModel.creditLimitProgress)
        assertTrue(uiModel.formattedSecondaryAmount != null)

        val normalAccount = sampleAccount(id = 11, currencyId = eur.id, totalAmount = 5_000L)
        val normalUiModel = normalAccount.toUiModel(eur)
        assertNull(normalUiModel.formattedSecondaryAmount)
        assertNull(normalUiModel.creditLimitProgress)
    }

    @Test
    fun `builds account subtitle matching Financisto rules`() {
        assertEquals("Bank #1234", buildAccountSubtitle("Bank", "1234", "Debit card"))
        assertEquals("Bank", buildAccountSubtitle("Bank", "", "Debit card"))
        assertEquals("#1234", buildAccountSubtitle(null, "1234", "Debit card"))
        assertEquals("Debit card", buildAccountSubtitle(null, null, "Debit card"))
        assertEquals("Bank · Closed", buildAccountSubtitle("Bank", null, "Bank", "Closed"))
    }

    private fun sampleAccount(
        id: Long,
        currencyId: CurrencyId,
        type: AccountType = AccountType.BANK,
        totalAmount: Long = 0L,
        totalLimit: Long = 0L,
        isActive: Boolean = true,
        isIncludeIntoTotals: Boolean = true,
    ) = Account(
        id = AccountId(id),
        title = "Account $id",
        creationDatetime = Instant.fromEpochMilliseconds(1700000000000L),
        currencyId = currencyId,
        totalAmount = Amount(totalAmount),
        type = type,
        isActive = isActive,
        isIncludeIntoTotals = isIncludeIntoTotals,
        totalLimit = Amount(totalLimit),
    )
}
