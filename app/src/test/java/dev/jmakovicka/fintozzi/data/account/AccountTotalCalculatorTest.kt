package dev.jmakovicka.fintozzi.data.account

import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.AccountType
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRate
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.ui.account.impl.AmountSign
import dev.jmakovicka.fintozzi.ui.account.impl.buildAccountSubtitle
import dev.jmakovicka.fintozzi.ui.account.impl.toUiModel
import kotlinx.datetime.LocalDate
import org.junit.jupiter.api.Assertions.assertEquals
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
        assertEquals(AccountsTotalResult.Value(amount = 40_500L, currency = eur), result)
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
        totalAmount = totalAmount,
        type = type,
        isActive = isActive,
        isIncludeIntoTotals = isIncludeIntoTotals,
        totalLimit = totalLimit,
    )
}
