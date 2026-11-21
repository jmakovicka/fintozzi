package dev.jmakovicka.fintozzi.data.format

import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.SymbolFormat
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

object MoneyFormatter {

    fun formatAmount(
        amountMinorUnits: Long,
        currency: Currency?,
        addPlus: Boolean = false,
        locale: Locale = Locale.getDefault(),
    ): String {
        val decimals = (currency?.decimals ?: 2).coerceIn(0, 6)
        val rawValue = BigDecimal.valueOf(amountMinorUnits, 2)
        val scaled = rawValue.setScale(decimals, RoundingMode.HALF_UP)
        val normalized = if (scaled.compareTo(BigDecimal.ZERO) == 0) {
            BigDecimal.ZERO.setScale(decimals, RoundingMode.UNNECESSARY)
        } else {
            scaled
        }

        val symbols = DecimalFormatSymbols.getInstance(locale)
        parseSeparator(currency?.decimalSeparator, symbols.decimalSeparator)?.let {
            symbols.decimalSeparator = it
            symbols.monetaryDecimalSeparator = it
        }
        val groupingChar = parseSeparator(currency?.groupSeparator, symbols.groupingSeparator)
        val useGrouping = groupingChar != null
        if (groupingChar != null) {
            symbols.groupingSeparator = groupingChar
        }

        val df = DecimalFormat("#,##0.00", symbols).apply {
            isGroupingUsed = useGrouping
            minimumFractionDigits = decimals
            maximumFractionDigits = decimals
            isDecimalSeparatorAlwaysShown = false
        }

        val sb = StringBuilder()
        if (addPlus && normalized.signum() > 0) {
            sb.append('+')
        }
        sb.append(df.format(normalized))

        val symbol = currency?.symbol.orEmpty()
        if (symbol.isNotEmpty()) {
            val format = currency?.symbolFormat ?: SymbolFormat.RIGHT_SPACE
            appendSymbol(sb, symbol, format)
        }
        return sb.toString()
    }

    /**
     * Parses Financisto's stored separator representations:
     * - `null` -> keep [defaultChar]
     * - `"'.'"` (3-char single-quoted legacy format) -> `'.'`
     * - `"''"` or `""` -> `null` (disabled)
     * - `"."` (1-char native format) -> `'.'`
     */
    internal fun parseSeparator(raw: String?, defaultChar: Char): Char? {
        if (raw == null) return defaultChar
        return when {
            raw.isEmpty() || raw == "''" -> null
            raw.length == 3 && raw[0] == '\'' && raw[2] == '\'' -> raw[1]
            raw.length == 1 -> raw[0]
            else -> raw.firstOrNull()
        }
    }

    private fun appendSymbol(sb: StringBuilder, symbol: String, format: SymbolFormat) {
        when (format) {
            SymbolFormat.RIGHT_SPACE -> sb.append(' ').append(symbol)
            SymbolFormat.RIGHT -> sb.append(symbol)
            SymbolFormat.LEFT_SPACE -> {
                val offset = signPrefixLength(sb)
                sb.insert(offset, ' ').insert(offset, symbol)
            }
            SymbolFormat.LEFT -> {
                val offset = signPrefixLength(sb)
                sb.insert(offset, symbol)
            }
        }
    }

    private fun signPrefixLength(sb: StringBuilder): Int {
        if (sb.isEmpty()) return 0
        val first = sb[0]
        return if (first == '+' || first == '-' || first == '\u2212') 1 else 0
    }
}
