package dev.jmakovicka.fintozzi.data.blotter

import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Money
import dev.jmakovicka.fintozzi.db.entities.SymbolFormat
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.util.Locale

class BlotterFormattingTest {

    private val eur = Currency(
        id = CurrencyId(1),
        name = "EUR",
        title = "Euro",
        symbol = "€",
        isDefault = true,
        decimals = 2,
        decimalSeparator = "'.'",
        groupSeparator = "','",
        symbolFormat = SymbolFormat.RIGHT_SPACE,
    )

    private val usd = Currency(
        id = CurrencyId(2),
        name = "USD",
        title = "US Dollar",
        symbol = "$",
        isDefault = false,
        decimals = 2,
        decimalSeparator = "'.'",
        groupSeparator = "','",
        symbolFormat = SymbolFormat.LEFT,
    )

    @Test
    fun `formatRegularTitle combines category with payee and note`() {
        assertEquals(
            "Groceries (Fresh Market: Weekly shopping)",
            BlotterFormatting.formatRegularTitle(
                categoryTitle = "Groceries",
                payeeTitle = "Fresh Market",
                note = "Weekly shopping",
            ),
        )
    }

    @Test
    fun `formatRegularTitle omits blank parts and parentheses when no extras exist`() {
        assertEquals(
            "Salary",
            BlotterFormatting.formatRegularTitle(
                categoryTitle = "Salary",
                payeeTitle = null,
                note = "",
            ),
        )
        assertEquals(
            "Coffee Roasters: Morning espresso",
            BlotterFormatting.formatRegularTitle(
                categoryTitle = null,
                payeeTitle = "Coffee Roasters",
                note = "Morning espresso",
            ),
        )
        assertEquals(
            "",
            BlotterFormatting.formatRegularTitle(
                categoryTitle = null,
                payeeTitle = null,
                note = null,
            ),
        )
    }

    @Test
    fun `formatSplitTitle mirrors Financisto split brackets`() {
        assertEquals(
            "[Corner Store...] Supplies",
            BlotterFormatting.formatSplitTitle(
                payeeTitle = "Corner Store",
                note = "Supplies",
            ),
        )
        assertEquals(
            "[Corner Store...]",
            BlotterFormatting.formatSplitTitle(
                payeeTitle = "Corner Store",
                note = null,
            ),
        )
        assertEquals(
            "[...] Shared dinner",
            BlotterFormatting.formatSplitTitle(
                payeeTitle = null,
                note = "Shared dinner",
            ),
        )
        assertEquals(
            "Split transaction",
            BlotterFormatting.formatSplitTitle(
                payeeTitle = null,
                note = null,
                fallbackLabel = "Split transaction",
            ),
        )
    }

    @Test
    fun `formatTransferTitle joins source and destination with guillemet`() {
        assertEquals(
            "Checking » Savings",
            BlotterFormatting.formatTransferTitle("Checking", "Savings"),
        )
    }

    @Test
    fun `formatTransferTitle omits viewed account on account blotter`() {
        val bank = AccountId(1)
        val wallet = AccountId(2)
        val savings = AccountId(3)

        assertEquals(
            "Bank » Wallet",
            BlotterFormatting.formatTransferTitle(bank, "Bank", wallet, "Wallet", viewedAccountId = null),
        )
        assertEquals(
            "Bank »",
            BlotterFormatting.formatTransferTitle(bank, "Bank", wallet, "Wallet", viewedAccountId = wallet),
        )
        assertEquals(
            "» Wallet",
            BlotterFormatting.formatTransferTitle(bank, "Bank", wallet, "Wallet", viewedAccountId = bank),
        )
        assertEquals(
            "Bank » Wallet",
            BlotterFormatting.formatTransferTitle(bank, "Bank", wallet, "Wallet", viewedAccountId = savings),
        )
        assertEquals(
            "Bank » Bank",
            BlotterFormatting.formatTransferTitle(bank, "Bank", bank, "Bank", viewedAccountId = bank),
        )
    }

    @Test
    fun `formatRegularAmount adds plus sign for income and includes original currency`() {
        assertEquals(
            "+2,500.00 €",
            BlotterFormatting.formatRegularAmount(
                fromAmount = Amount(250_000),
                fromCurrency = eur,
                originalFromAmount = Amount.ZERO,
                originalCurrency = null,
                locale = Locale.US,
            ),
        )
        assertEquals(
            "-$50.00 (-46.20 €)",
            BlotterFormatting.formatRegularAmount(
                fromAmount = Amount(-4_620),
                fromCurrency = eur,
                originalFromAmount = Amount(-5_000),
                originalCurrency = usd,
                locale = Locale.US,
            ),
        )
    }

    @Test
    fun `formatTransferAmount renders single amount for same currency and pair for multi-currency`() {
        assertEquals(
            "300.00 €",
            BlotterFormatting.formatTransferAmount(
                fromAmount = Amount(-30_000),
                fromCurrency = eur,
                toAmount = Amount(30_000),
                toCurrency = eur,
                locale = Locale.US,
            ),
        )
        assertEquals(
            "100.00 € » $108.50",
            BlotterFormatting.formatTransferAmount(
                fromAmount = Amount(-10_000),
                fromCurrency = eur,
                toAmount = Amount(10_850),
                toCurrency = usd,
                locale = Locale.US,
            ),
        )
    }

    @Test
    fun `formatTransferBalance handles both, single, and missing running balances`() {
        assertEquals(
            "1,200.00 € » $850.00",
            BlotterFormatting.formatTransferBalance(
                fromBalance = Amount(120_000),
                fromCurrency = eur,
                toBalance = Amount(85_000),
                toCurrency = usd,
                locale = Locale.US,
            ),
        )
        assertEquals(
            "1,200.00 €",
            BlotterFormatting.formatTransferBalance(
                fromBalance = Amount(120_000),
                fromCurrency = eur,
                toBalance = null,
                toCurrency = usd,
                locale = Locale.US,
            ),
        )
        assertNull(
            BlotterFormatting.formatTransferBalance(
                fromBalance = null,
                fromCurrency = eur,
                toBalance = null,
                toCurrency = usd,
                locale = Locale.US,
            ),
        )
    }

    @Test
    fun `Money overloads format regular, transfer, and balance values`() {
        assertEquals(
            "+$20.00 (+18.50 €)",
            BlotterFormatting.formatRegularAmount(
                from = Money(Amount(1_850), eur),
                original = Money(Amount(2_000), usd),
                locale = Locale.US,
            ),
        )
        assertEquals(
            "100.00 € » $108.50",
            BlotterFormatting.formatTransferAmount(
                from = Money(Amount(-10_000), eur),
                to = Money(Amount(10_850), usd),
                locale = Locale.US,
            ),
        )
        assertEquals(
            "1,200.00 € » $850.00",
            BlotterFormatting.formatTransferBalance(
                fromBalance = Money(Amount(120_000), eur),
                toBalance = Money(Amount(85_000), usd),
                locale = Locale.US,
            ),
        )
    }
}
