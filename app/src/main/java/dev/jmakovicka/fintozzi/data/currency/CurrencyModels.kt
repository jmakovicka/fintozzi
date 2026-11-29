package dev.jmakovicka.fintozzi.data.currency

import dev.jmakovicka.fintozzi.data.csv.CsvConfig
import dev.jmakovicka.fintozzi.data.csv.CsvParser
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.SymbolFormat
import java.io.Reader
import java.io.StringReader
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.time.Instant

/**
 * Decimal and group separator options stored in Financisto-compatible single-quoted format
 * (`"'.'"`, `"','"`, `"' '"`, `"''"`) so Room entities and `.backup` exports stay compatible.
 */
enum class CurrencySeparator(
    val storedValue: String,
    val csvToken: String,
    val character: Char?,
) {
    PERIOD(storedValue = "'.'", csvToken = "PERIOD", character = '.'),
    COMMA(storedValue = "','", csvToken = "COMMA", character = ','),
    SPACE(storedValue = "' '", csvToken = "SPACE", character = ' '),
    NONE(storedValue = "''", csvToken = "NONE", character = null);

    companion object {
        val decimalOptions: List<CurrencySeparator> = listOf(PERIOD, COMMA, SPACE)
        val groupOptions: List<CurrencySeparator> = listOf(PERIOD, COMMA, SPACE, NONE)

        fun fromCsvToken(token: String?, default: CurrencySeparator = NONE): CurrencySeparator {
            val normalized = token?.trim()?.uppercase(Locale.ROOT) ?: return default
            return entries.firstOrNull { it.csvToken == normalized } ?: default
        }

        /**
         * Resolves both Financisto legacy single-quoted values (`"'.'"`, `"''"`) and native
         * single-character strings (`"."`, `""`).
         */
        fun fromStored(raw: String?, fallback: CurrencySeparator): CurrencySeparator {
            if (raw == null) return fallback
            if (raw.isEmpty() || raw == "''") return NONE
            val ch = when {
                raw.length == 3 && raw[0] == '\'' && raw[2] == '\'' -> raw[1]
                raw.length == 1 -> raw[0]
                else -> raw.firstOrNull()
            } ?: return fallback
            return entries.firstOrNull { it.character == ch } ?: fallback
        }

        fun defaultDecimal(locale: Locale = Locale.getDefault()): CurrencySeparator {
            val ch = DecimalFormatSymbols.getInstance(locale).decimalSeparator
            return decimalOptions.firstOrNull { it.character == ch } ?: PERIOD
        }

        fun defaultGroup(locale: Locale = Locale.getDefault()): CurrencySeparator {
            val ch = DecimalFormatSymbols.getInstance(locale).groupingSeparator
            return groupOptions.firstOrNull { it.character == ch } ?: COMMA
        }
    }
}

data class CurrencyPreset(
    val code: String,
    val title: String,
    val symbol: String,
    val decimals: Int,
    val decimalSeparator: CurrencySeparator,
    val groupSeparator: CurrencySeparator,
    val symbolFormat: SymbolFormat,
) {
    fun toCurrency(
        isDefault: Boolean,
        now: Instant,
    ): Currency = Currency(
        name = code,
        title = title,
        symbol = symbol,
        isDefault = isDefault,
        decimals = Currency.clampDecimals(decimals),
        decimalSeparator = decimalSeparator.storedValue,
        groupSeparator = groupSeparator.storedValue,
        symbolFormat = symbolFormat,
        updateDatetime = now,
    )
}

data class CurrencyEditableFields(
    val title: String,
    val code: String,
    val symbol: String,
    val decimals: Int,
    val decimalSeparator: CurrencySeparator,
    val groupSeparator: CurrencySeparator,
    val symbolFormat: SymbolFormat,
    val isDefault: Boolean,
) {
    fun normalized(): CurrencyEditableFields = copy(
        title = title.trim(),
        code = code.trim().uppercase(Locale.ROOT),
        symbol = symbol.trim(),
        decimals = Currency.clampDecimals(decimals),
        decimalSeparator = if (decimalSeparator == CurrencySeparator.NONE) {
            CurrencySeparator.PERIOD
        } else {
            decimalSeparator
        },
    )

    companion object {
        const val MAX_TITLE_LENGTH: Int = 100
        const val MAX_CODE_LENGTH: Int = 3
        const val MAX_SYMBOL_LENGTH: Int = 5
    }
}

/**
 * Pure-Kotlin parser for `assets/currencies.csv` backed by [CsvParser].
 *
 * Accepts both the modern 7-column headered Fintozzi CSV
 * (`code,title,symbol,decimals,decimal_separator,group_separator,symbol_format`)
 * and legacy 6-column headerless Financisto CSV rows.
 */
object CurrencyPresetParser {

    private val csvConfig = CsvConfig(
        delimiter = ',',
        quote = '"',
        ignoreEmptyLines = true,
        commentPrefix = '#',
    )

    fun parse(text: String): List<CurrencyPreset> =
        StringReader(text).use(::parse)

    fun parse(reader: Reader): List<CurrencyPreset> {
        val rawRows = CsvParser.parseRows(reader, csvConfig)
        if (rawRows.isEmpty()) return emptyList()

        val firstRow = rawRows.first()
        val hasHeader = firstRow.firstOrNull()?.trim()?.equals("code", ignoreCase = true) == true
        val dataRows = if (hasHeader) rawRows.drop(1) else rawRows

        return dataRows.mapNotNull(::parseRow)
    }

    private fun parseRow(columns: List<String>): CurrencyPreset? {
        if (columns.size < 6) return null
        val code = columns[0].trim().uppercase(Locale.ROOT)
        val title = columns[1].trim()
        val symbol = columns[2].trim()
        val rawDecimals = columns[3].trim().toIntOrNull() ?: Currency.DEFAULT_DECIMALS
        if (code.isEmpty() || title.isEmpty() || symbol.isEmpty()) return null

        val decimalSep = CurrencySeparator.fromCsvToken(columns[4], default = CurrencySeparator.PERIOD)
            .let { if (it == CurrencySeparator.NONE) CurrencySeparator.PERIOD else it }
        val groupSep = CurrencySeparator.fromCsvToken(columns[5], default = CurrencySeparator.NONE)
        val symbolFormat = columns.getOrNull(6)?.trim()?.takeIf(String::isNotEmpty)
            ?.let(::parseSymbolFormat)
            ?: SymbolFormat.RIGHT_SPACE

        return CurrencyPreset(
            code = code,
            title = title,
            symbol = symbol,
            decimals = Currency.clampDecimals(rawDecimals),
            decimalSeparator = decimalSep,
            groupSeparator = groupSep,
            symbolFormat = symbolFormat,
        )
    }

    private fun parseSymbolFormat(raw: String): SymbolFormat {
        val upper = raw.uppercase(Locale.ROOT)
        return SymbolFormat.entries.firstOrNull { it.name == upper || it.code == upper }
            ?: SymbolFormat.RIGHT_SPACE
    }
}
