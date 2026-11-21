package dev.jmakovicka.fintozzi.data.format

import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.SymbolFormat
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.util.Locale

class MoneyFormatterTest {

    @Test
    fun `formats right-space euro with legacy quoted separators`() {
        val eur = Currency(
            id = CurrencyId(1),
            name = "EUR",
            title = "Euro",
            symbol = "€",
            decimals = 2,
            decimalSeparator = "','",
            groupSeparator = "' '",
            symbolFormat = SymbolFormat.RIGHT_SPACE,
        )

        assertEquals("1 234,50 €", MoneyFormatter.formatAmount(123450L, eur, locale = Locale.US))
        assertEquals("-45,00 €", MoneyFormatter.formatAmount(-4500L, eur, locale = Locale.US))
        assertEquals("+12,34 €", MoneyFormatter.formatAmount(1234L, eur, addPlus = true, locale = Locale.US))
    }

    @Test
    fun `formats left-side currency symbols after sign`() {
        val usd = Currency(
            id = CurrencyId(2),
            name = "USD",
            title = "US Dollar",
            symbol = "$",
            decimals = 2,
            decimalSeparator = ".",
            groupSeparator = ",",
            symbolFormat = SymbolFormat.LEFT,
        )
        val cad = usd.copy(symbolFormat = SymbolFormat.LEFT_SPACE, symbol = "CA$")

        assertEquals("$1,000.05", MoneyFormatter.formatAmount(100005L, usd, locale = Locale.US))
        assertEquals("-$50.25", MoneyFormatter.formatAmount(-5025L, usd, locale = Locale.US))
        assertEquals("-CA$ 50.25", MoneyFormatter.formatAmount(-5025L, cad, locale = Locale.US))
        assertEquals("+CA$ 50.25", MoneyFormatter.formatAmount(5025L, cad, addPlus = true, locale = Locale.US))
    }

    @Test
    fun `handles disabled group separator and zero decimals`() {
        val jpy = Currency(
            id = CurrencyId(3),
            name = "JPY",
            title = "Yen",
            symbol = "¥",
            decimals = 0,
            decimalSeparator = "'.'",
            groupSeparator = "''",
            symbolFormat = SymbolFormat.RIGHT,
        )

        assertEquals("12345¥", MoneyFormatter.formatAmount(1234500L, jpy, locale = Locale.US))
        // Rounding small negative value to zero should not emit "-0¥"
        assertEquals("0¥", MoneyFormatter.formatAmount(-10L, jpy, locale = Locale.US))
    }

    @Test
    fun `formats editable amounts without symbols or grouping`() {
        val eur = Currency(
            id = CurrencyId(1),
            name = "EUR",
            title = "Euro",
            symbol = "€",
            decimals = 2,
        )
        val jpy = Currency(
            id = CurrencyId(3),
            name = "JPY",
            title = "Yen",
            symbol = "¥",
            decimals = 0,
        )

        assertEquals("2000.00", MoneyFormatter.formatEditableAmount(200000L, eur))
        assertEquals("1234.56", MoneyFormatter.formatEditableAmount(123456L, eur))
        assertEquals("0.00", MoneyFormatter.formatEditableAmount(0L, eur))
        assertEquals("2000", MoneyFormatter.formatEditableAmount(200000L, jpy))
    }

    @Test
    fun `parses decimal and grouped amounts into scale-2 minor units`() {
        assertEquals(0L, MoneyFormatter.parseAmountToMinorUnits(""))
        assertEquals(0L, MoneyFormatter.parseAmountToMinorUnits("   "))
        assertEquals(200000L, MoneyFormatter.parseAmountToMinorUnits("2000"))
        assertEquals(123450L, MoneyFormatter.parseAmountToMinorUnits("1234.5"))
        assertEquals(123450L, MoneyFormatter.parseAmountToMinorUnits("1234,50"))
        assertEquals(123450L, MoneyFormatter.parseAmountToMinorUnits("1 234,50"))
        assertEquals(123450L, MoneyFormatter.parseAmountToMinorUnits("1,234.50"))
        assertEquals(123450L, MoneyFormatter.parseAmountToMinorUnits("1.234,50"))
        assertEquals(100000000L, MoneyFormatter.parseAmountToMinorUnits("1,000,000"))
        assertEquals(-4525L, MoneyFormatter.parseAmountToMinorUnits("-45.25"))
        assertEquals(1235L, MoneyFormatter.parseAmountToMinorUnits("12.345"))

        assertEquals(null, MoneyFormatter.parseAmountToMinorUnits("abc"))
        assertEquals(null, MoneyFormatter.parseAmountToMinorUnits("12..34"))
        assertEquals(null, MoneyFormatter.parseAmountToMinorUnits("1.2.3"))
        assertEquals(null, MoneyFormatter.parseAmountToMinorUnits("."))
    }
}
