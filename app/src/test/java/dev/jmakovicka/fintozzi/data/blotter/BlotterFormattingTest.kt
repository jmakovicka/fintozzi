package dev.jmakovicka.fintozzi.data.blotter

import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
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
    fun `formatRegularTitle combines category with payee, location, and note`() {
        assertEquals(
            "Groceries (Fresh Market: Downtown: Weekly shopping)",
            BlotterFormatting.formatRegularTitle(
                categoryTitle = "Groceries",
                payeeTitle = "Fresh Market",
                locationName = "Downtown",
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
                locationName = "   ",
                note = "",
            ),
        )
        assertEquals(
            "Coffee Roasters: Morning espresso",
            BlotterFormatting.formatRegularTitle(
                categoryTitle = null,
                payeeTitle = "Coffee Roasters",
                locationName = null,
                note = "Morning espresso",
            ),
        )
        assertEquals(
            "",
            BlotterFormatting.formatRegularTitle(
                categoryTitle = null,
                payeeTitle = null,
                locationName = null,
                note = null,
            ),
        )
    }

    @Test
    fun `formatSplitTitle mirrors Financisto split brackets`() {
        assertEquals(
            "[Corner Store...] Main St: Supplies",
            BlotterFormatting.formatSplitTitle(
                payeeTitle = "Corner Store",
                locationName = "Main St",
                note = "Supplies",
            ),
        )
        assertEquals(
            "[Corner Store...]",
            BlotterFormatting.formatSplitTitle(
                payeeTitle = "Corner Store",
                locationName = null,
                note = null,
            ),
        )
        assertEquals(
            "[...] Shared dinner",
            BlotterFormatting.formatSplitTitle(
                payeeTitle = null,
                locationName = null,
                note = "Shared dinner",
            ),
        )
        assertEquals(
            "Split transaction",
            BlotterFormatting.formatSplitTitle(
                payeeTitle = null,
                locationName = null,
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
    fun `formatRegularAmount adds plus sign for income and includes original currency`() {
        assertEquals(
            "+2,500.00 €",
            BlotterFormatting.formatRegularAmount(
                fromAmount = 250_000,
                fromCurrency = eur,
                originalFromAmount = 0,
                originalCurrency = null,
                locale = Locale.US,
            ),
        )
        assertEquals(
            "-$50.00 (-46.20 €)",
            BlotterFormatting.formatRegularAmount(
                fromAmount = -4_620,
                fromCurrency = eur,
                originalFromAmount = -5_000,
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
                fromAmount = -30_000,
                fromCurrency = eur,
                toAmount = 30_000,
                toCurrency = eur,
                locale = Locale.US,
            ),
        )
        assertEquals(
            "100.00 € » $108.50",
            BlotterFormatting.formatTransferAmount(
                fromAmount = -10_000,
                fromCurrency = eur,
                toAmount = 10_850,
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
                fromBalance = 120_000,
                fromCurrency = eur,
                toBalance = 85_000,
                toCurrency = usd,
                locale = Locale.US,
            ),
        )
        assertEquals(
            "1,200.00 €",
            BlotterFormatting.formatTransferBalance(
                fromBalance = 120_000,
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
}
