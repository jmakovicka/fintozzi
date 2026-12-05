package dev.jmakovicka.fintozzi.data.format

import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Money
import dev.jmakovicka.fintozzi.db.entities.SymbolFormat
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.math.BigDecimal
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

        assertEquals("1 234,50 €", MoneyFormatter.formatAmount(Amount(123450L), eur, locale = Locale.US))
        assertEquals("-45,00 €", MoneyFormatter.formatAmount(Amount(-4500L), eur, locale = Locale.US))
        assertEquals("+12,34 €", MoneyFormatter.formatAmount(Amount(1234L), eur, addPlus = true, locale = Locale.US))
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

        assertEquals("$1,000.05", MoneyFormatter.formatAmount(Amount(100005L), usd, locale = Locale.US))
        assertEquals("-$50.25", MoneyFormatter.formatAmount(Amount(-5025L), usd, locale = Locale.US))
        assertEquals("-CA$ 50.25", MoneyFormatter.formatAmount(Amount(-5025L), cad, locale = Locale.US))
        assertEquals("+CA$ 50.25", MoneyFormatter.formatAmount(Amount(5025L), cad, addPlus = true, locale = Locale.US))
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

        assertEquals(0, jpy.storageDecimals)
        assertEquals("12345¥", MoneyFormatter.formatAmount(Amount(12345L), jpy, locale = Locale.US))
        // Rounding small negative value to zero when storageDecimals > displayDecimals should not emit "-0¥"
        assertEquals("0¥", MoneyFormatter.formatAmount(Amount(-10L), jpy, locale = Locale.US, storageDecimals = 2))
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
        val kwd = Currency(
            id = CurrencyId(4),
            name = "KWD",
            title = "Kuwaiti Dinar",
            symbol = "KD",
            decimals = 3,
        )

        assertEquals("2000.00", MoneyFormatter.formatEditableAmount(Amount(200_000L), eur))
        assertEquals("1234.56", MoneyFormatter.formatEditableAmount(Amount(123456L), eur))
        assertEquals("0.00", MoneyFormatter.formatEditableAmount(Amount.ZERO, eur))
        assertEquals("2000", MoneyFormatter.formatEditableAmount(Amount(2000L), jpy))
        assertEquals("1234.567", MoneyFormatter.formatEditableAmount(Amount(1_234_567L), kwd))
        assertEquals("0.00", MoneyFormatter.formatEditableAmount(Amount.ZERO, decimals = null))
        assertEquals("0", MoneyFormatter.formatEditableAmount(Amount.ZERO, decimals = 0))
    }

    @Test
    fun `clamps currency decimals to Currency MAX_DECIMALS and defaults to DEFAULT_DECIMALS`() {
        assertEquals(2, Currency.DEFAULT_DECIMALS)
        assertEquals(3, Currency.MAX_DECIMALS)
        assertEquals(0, Currency.clampDecimals(-1))
        assertEquals(1, Currency.clampDecimals(1))
        assertEquals(3, Currency.clampDecimals(3))
        assertEquals(Currency.MAX_DECIMALS, Currency.clampDecimals(Currency.MAX_DECIMALS + 4))

        val overScaled = Currency(
            id = CurrencyId(4),
            name = "TST",
            title = "Test",
            symbol = "T",
            decimals = Currency.MAX_DECIMALS + 3,
            decimalSeparator = ".",
            groupSeparator = ",",
            symbolFormat = SymbolFormat.RIGHT_SPACE,
        )
        assertEquals(Currency.MAX_DECIMALS, overScaled.storageDecimals)
        assertEquals(
            "1.234 T",
            MoneyFormatter.formatAmount(Amount(1234L), overScaled, locale = Locale.US),
        )
        assertEquals("1.234", MoneyFormatter.formatEditableAmount(Amount(1234L), overScaled))
    }

    @Test
    fun `parses decimal and grouped amounts into default-scale minor units`() {
        val defaultMultiplier = Currency.minorUnitMultiplier(Currency.DEFAULT_DECIMALS)
        assertEquals(Amount.ZERO, MoneyFormatter.parseAmountToMinorUnits(""))
        assertEquals(Amount.ZERO, MoneyFormatter.parseAmountToMinorUnits("   "))
        assertEquals(Amount(2000L * defaultMultiplier), MoneyFormatter.parseAmountToMinorUnits("2000"))
        assertEquals(Amount(123450L), MoneyFormatter.parseAmountToMinorUnits("1234.5"))
        assertEquals(Amount(123450L), MoneyFormatter.parseAmountToMinorUnits("1234,50"))
        assertEquals(Amount(123450L), MoneyFormatter.parseAmountToMinorUnits("1 234,50"))
        assertEquals(Amount(123450L), MoneyFormatter.parseAmountToMinorUnits("1,234.50"))
        assertEquals(Amount(123450L), MoneyFormatter.parseAmountToMinorUnits("1.234,50"))
        assertEquals(Amount(1_000_000L * defaultMultiplier), MoneyFormatter.parseAmountToMinorUnits("1,000,000"))
        assertEquals(Amount(-4525L), MoneyFormatter.parseAmountToMinorUnits("-45.25"))
        assertEquals(Amount(1235L), MoneyFormatter.parseAmountToMinorUnits("12.345"))

        assertEquals(null, MoneyFormatter.parseAmountToMinorUnits("abc"))
        assertEquals(null, MoneyFormatter.parseAmountToMinorUnits("12..34"))
        assertEquals(null, MoneyFormatter.parseAmountToMinorUnits("1.2.3"))
        assertEquals(null, MoneyFormatter.parseAmountToMinorUnits("."))
    }

    @Test
    fun `currency power of ten helpers handle exact multipliers and scaling`() {
        assertEquals(1L, Currency.minorUnitMultiplier(0))
        assertEquals(100L, Currency.minorUnitMultiplier(2))
        assertEquals(1_000L, Currency.minorUnitMultiplier(3))
        assertEquals(100_000_000L, Currency.minorUnitMultiplier(8))
        assertEquals(1_000_000_000_000_000_000L, Currency.minorUnitMultiplier(18))
        assertThrows(IllegalArgumentException::class.java) { Currency.minorUnitMultiplier(-1) }
        assertThrows(IllegalArgumentException::class.java) { Currency.minorUnitMultiplier(19) }

        assertEquals(12.34, Currency.scaleDoubleByPowerOfTen(12.34, 0), 1e-12)
        assertEquals(1234.0, Currency.scaleDoubleByPowerOfTen(12.34, 2), 1e-12)
        assertEquals(0.307, Currency.scaleDoubleByPowerOfTen(3.07, -1), 1e-12)
    }

    @Test
    fun `formats, parses, and converts amounts across arbitrary storage decimals`() {
        val jpy = Currency(
            id = CurrencyId(10),
            name = "JPY",
            title = "Japanese Yen",
            symbol = "¥",
            decimals = 0,
            decimalSeparator = ".",
            groupSeparator = ",",
            symbolFormat = SymbolFormat.LEFT,
        )
        val kwd = Currency(
            id = CurrencyId(11),
            name = "KWD",
            title = "Kuwaiti Dinar",
            symbol = "KD",
            decimals = 3,
            decimalSeparator = ".",
            groupSeparator = ",",
            symbolFormat = SymbolFormat.RIGHT_SPACE,
        )
        val btc = Currency(
            id = CurrencyId(12),
            name = "BTC",
            title = "Bitcoin",
            symbol = "₿",
            decimals = 8,
            decimalSeparator = ".",
            groupSeparator = ",",
            symbolFormat = SymbolFormat.RIGHT_SPACE,
        )

        // Formatting with explicit storageDecimals
        assertEquals("¥1,500", MoneyFormatter.formatAmount(Amount(1500L), jpy, locale = Locale.US, storageDecimals = 0))
        assertEquals("1,234.567 KD", MoneyFormatter.formatAmount(Amount(1_234_567L), kwd, locale = Locale.US, storageDecimals = 3))
        assertEquals("0.01234567 ₿", MoneyFormatter.formatAmount(Amount(1_234_567L), btc, locale = Locale.US, storageDecimals = 8))

        // Editable & canonical decimal formatting with explicit storageDecimals
        assertEquals("1500", MoneyFormatter.formatEditableAmount(Amount(1500L), jpy, storageDecimals = 0))
        assertEquals("1234.567", MoneyFormatter.formatEditableAmount(Amount(1_234_567L), kwd, storageDecimals = 3))
        assertEquals("0.01234567", MoneyFormatter.formatEditableAmount(Amount(1_234_567L), btc, storageDecimals = 8))
        assertEquals("1500", MoneyFormatter.formatCanonicalDecimal(Amount(1500L), storageDecimals = 0))
        assertEquals("1234.567", MoneyFormatter.formatCanonicalDecimal(Amount(1_234_567L), storageDecimals = 3))
        assertEquals("0.01234567", MoneyFormatter.formatCanonicalDecimal(Amount(1_234_567L), storageDecimals = 8))

        // Parsing with explicit storageDecimals
        assertEquals(Amount(1500L), MoneyFormatter.parseAmountToMinorUnits("1500", storageDecimals = 0))
        assertEquals(Amount(1500L), MoneyFormatter.parseAmountToMinorUnits("1 500", storageDecimals = 0))
        assertEquals(Amount(2L), MoneyFormatter.parseAmountToMinorUnits("1.5", storageDecimals = 0))
        assertEquals(Amount(1_234_567L), MoneyFormatter.parseAmountToMinorUnits("1,234.567", storageDecimals = 3))
        assertEquals(Amount(1_234_568L), MoneyFormatter.parseAmountToMinorUnits("1,234.5675", storageDecimals = 3))
        assertEquals(Amount(1_234_567L), MoneyFormatter.parseAmountToMinorUnits("0.01234567", storageDecimals = 8))
        assertEquals(Amount(-500_000_000L), MoneyFormatter.parseAmountToMinorUnits("-5", storageDecimals = 8))
        assertNull(MoneyFormatter.parseAmountToMinorUnits("99999999999999999999", storageDecimals = 8))

        // Major-unit conversion helpers
        assertEquals(1500.0, MoneyFormatter.toMajorUnits(Amount(1500L), storageDecimals = 0), 1e-12)
        assertEquals(1234.567, MoneyFormatter.toMajorUnits(Amount(1_234_567L), storageDecimals = 3), 1e-12)
        assertEquals(0.01234567, MoneyFormatter.toMajorUnits(Amount(1_234_567L), storageDecimals = 8), 1e-12)
        assertEquals(BigDecimal("1234.567"), MoneyFormatter.toBigDecimal(Amount(1_234_567L), storageDecimals = 3))
        assertEquals(Amount(1_234_567L), MoneyFormatter.fromMajorUnits(BigDecimal("1234.567"), storageDecimals = 3))
        assertEquals("¥1,000", MoneyFormatter.formatMajorUnits(BigDecimal("1000"), jpy, locale = Locale.US))
    }

    @Test
    fun `rescales amounts cleanly between decimal scales and guards overflow`() {
        assertEquals(Amount(12_340L), MoneyFormatter.rescaleAmount(Amount(12_34L), fromDecimals = 2, toDecimals = 3))
        assertEquals(Amount(1_234_000_000L), MoneyFormatter.rescaleAmount(Amount(12_34L), fromDecimals = 2, toDecimals = 8))
        assertEquals(Amount(12_35L), MoneyFormatter.rescaleAmount(Amount(12_345L), fromDecimals = 3, toDecimals = 2))
        assertEquals(Amount(-12_35L), MoneyFormatter.rescaleAmount(Amount(-12_345L), fromDecimals = 3, toDecimals = 2))
        assertEquals(Amount(12_34L), MoneyFormatter.rescaleAmount(Amount(12_34L), fromDecimals = 2, toDecimals = 2))
        assertEquals(Amount.ZERO, MoneyFormatter.rescaleAmount(Amount.ZERO, fromDecimals = 2, toDecimals = 8))
        assertNull(MoneyFormatter.rescaleAmount(Amount(Long.MAX_VALUE), fromDecimals = 2, toDecimals = 3))
    }

    @Test
    fun `Money overloads mirror amount-and-currency formatting and conversions`() {
        val kwd = Currency(
            id = CurrencyId(4),
            name = "KWD",
            title = "Kuwaiti Dinar",
            symbol = "KD",
            decimals = 3,
            symbolFormat = SymbolFormat.RIGHT_SPACE,
        )
        val money = Money(Amount(1_234_567L), kwd)

        assertEquals("1,234.567 KD", MoneyFormatter.formatAmount(money, locale = Locale.US))
        assertEquals("+1,234.567 KD", MoneyFormatter.formatAmount(money, addPlus = true, locale = Locale.US))
        assertEquals("1234.567", MoneyFormatter.formatEditableAmount(money))
        assertEquals("1234.567", MoneyFormatter.formatCanonicalDecimal(money))
        assertEquals(BigDecimal("1234.567"), MoneyFormatter.toBigDecimal(money))
        assertEquals(1234.567, MoneyFormatter.toMajorUnits(money), 1e-12)
        assertEquals(money, MoneyFormatter.parseMoney("1,234.567", kwd))
        assertEquals(Money.zero(kwd), MoneyFormatter.parseMoney("  ", kwd))
        assertNull(MoneyFormatter.parseMoney("abc", kwd))
    }
}
