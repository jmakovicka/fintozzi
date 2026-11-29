package dev.jmakovicka.fintozzi.data.currency

import dev.jmakovicka.fintozzi.data.format.MoneyFormatter
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.SymbolFormat
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.util.Locale
import kotlin.time.Instant

class CurrencyPresetParserTest {

    @Test
    fun `parses 7-column headered CSV and clamps decimals to MAX_DECIMALS`() {
        val csv = """
            code,title,symbol,decimals,decimal_separator,group_separator,symbol_format
            USD,United States dollar,$,2,PERIOD,COMMA,LEFT
            KWD,Kuwaiti dinar,KD,3,PERIOD,COMMA,RIGHT_SPACE
            JPY,Japanese yen,¥,0,PERIOD,COMMA,LEFT
            BTC,Bitcoin,₿,8,PERIOD,COMMA,RIGHT_SPACE
        """.trimIndent()

        val presets = CurrencyPresetParser.parse(csv)
        assertEquals(4, presets.size)

        val usd = presets[0]
        assertEquals("USD", usd.code)
        assertEquals("United States dollar", usd.title)
        assertEquals("$", usd.symbol)
        assertEquals(2, usd.decimals)
        assertEquals(CurrencySeparator.PERIOD, usd.decimalSeparator)
        assertEquals(CurrencySeparator.COMMA, usd.groupSeparator)
        assertEquals(SymbolFormat.LEFT, usd.symbolFormat)

        val kwd = presets[1]
        assertEquals(3, kwd.decimals)
        assertEquals(SymbolFormat.RIGHT_SPACE, kwd.symbolFormat)

        val jpy = presets[2]
        assertEquals(0, jpy.decimals)

        val btc = presets[3]
        assertEquals(Currency.MAX_DECIMALS, btc.decimals)
    }

    @Test
    fun `parses legacy 6-column headerless Financisto CSV rows`() {
        val legacyCsv = """
            # legacy comment
            CZK,Czech koruna,Kč,2,COMMA,SPACE
            RUB,Russian ruble,₽,2,PERIOD,NONE
        """.trimIndent()

        val presets = CurrencyPresetParser.parse(legacyCsv)
        assertEquals(2, presets.size)
        assertEquals(SymbolFormat.RIGHT_SPACE, presets[0].symbolFormat)
        assertEquals(CurrencySeparator.COMMA, presets[0].decimalSeparator)
        assertEquals(CurrencySeparator.SPACE, presets[0].groupSeparator)
        assertEquals(CurrencySeparator.NONE, presets[1].groupSeparator)
    }

    @Test
    fun `CurrencySeparator parses both legacy single-quoted and native stored values`() {
        assertEquals(CurrencySeparator.PERIOD, CurrencySeparator.fromStored("'.'", CurrencySeparator.COMMA))
        assertEquals(CurrencySeparator.COMMA, CurrencySeparator.fromStored("','", CurrencySeparator.PERIOD))
        assertEquals(CurrencySeparator.SPACE, CurrencySeparator.fromStored("' '", CurrencySeparator.PERIOD))
        assertEquals(CurrencySeparator.NONE, CurrencySeparator.fromStored("''", CurrencySeparator.COMMA))
        assertEquals(CurrencySeparator.PERIOD, CurrencySeparator.fromStored(".", CurrencySeparator.COMMA))
        assertEquals(CurrencySeparator.NONE, CurrencySeparator.fromStored("", CurrencySeparator.COMMA))
        assertEquals(CurrencySeparator.SPACE, CurrencySeparator.fromStored(null, CurrencySeparator.SPACE))
    }

    @Test
    fun `bundled currencies csv asset is valid and reflects ISO 4217 updates`() {
        val assetFile = listOf(
            File("src/main/assets/currencies.csv"),
            File("app/src/main/assets/currencies.csv"),
        ).first { it.exists() }

        val presets = assetFile.bufferedReader(Charsets.UTF_8).use(CurrencyPresetParser::parse)
        assertTrue(presets.size >= 150, "Expected >= 150 active currencies, got ${presets.size}")

        val codes = presets.map { it.code }
        assertEquals(codes.size, codes.toSet().size, "Duplicate currency codes in currencies.csv")
        assertEquals(codes.sorted(), codes, "currencies.csv should be sorted alphabetically by code")
        assertTrue(presets.all { it.code.length == 3 && it.title.isNotBlank() && it.symbol.isNotBlank() })

        val byCode = presets.associateBy { it.code }

        // Modern active ISO 4217 codes through Amendment 180 (2026)
        for (active in listOf("BYN", "CZK", "EUR", "GBP", "MRU", "SLE", "SSP", "STN", "USD", "VES", "XCG", "XOF", "ZMW", "ZWG")) {
            assertTrue(active in byCode, "Expected active currency $active in currencies.csv")
        }

        // Retired / replaced historical codes should no longer be present
        for (retired in listOf("ANG", "BGN", "BYR", "CUC", "HRK", "LTL", "LVL", "MRO", "SLL", "STD", "VEF", "ZMK", "ZWL")) {
            assertFalse(retired in byCode, "Retired currency $retired should not be in currencies.csv")
        }

        val now = Instant.fromEpochMilliseconds(0)
        assertEquals(
            "$1,000.00",
            MoneyFormatter.formatAmount(Amount(100_000L), byCode.getValue("USD").toCurrency(false, now), locale = Locale.US),
        )
        assertEquals(
            "1 000,00 Kč",
            MoneyFormatter.formatAmount(Amount(100_000L), byCode.getValue("CZK").toCurrency(false, now), locale = Locale.US),
        )
        assertEquals(
            "¥1,000",
            MoneyFormatter.formatAmount(Amount(1_000L), byCode.getValue("JPY").toCurrency(false, now), locale = Locale.US),
        )
        assertEquals(
            "1,000.000 KD",
            MoneyFormatter.formatAmount(Amount(1_000_000L), byCode.getValue("KWD").toCurrency(false, now), locale = Locale.US),
        )
    }
}
