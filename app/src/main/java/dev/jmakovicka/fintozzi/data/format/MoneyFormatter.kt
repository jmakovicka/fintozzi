package dev.jmakovicka.fintozzi.data.format

import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.SymbolFormat
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

object MoneyFormatter {

    fun formatAmount(
        amount: Amount,
        currency: Currency?,
        addPlus: Boolean = false,
        locale: Locale = Locale.getDefault(),
    ): String {
        val decimals = Currency.clampDecimals(currency?.decimals ?: Currency.MAX_DECIMALS)
        val rawValue = BigDecimal.valueOf(amount.value, Currency.MAX_DECIMALS)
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

        val df = DecimalFormat("#,##0", symbols).apply {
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

    fun formatEditableAmount(
        amount: Amount,
        currency: Currency?,
    ): String = formatEditableAmount(amount, currency?.decimals)

    fun formatEditableAmount(
        amount: Amount,
        decimals: Int? = Currency.MAX_DECIMALS,
    ): String {
        val effectiveDecimals = Currency.clampDecimals(decimals ?: Currency.MAX_DECIMALS)
        val rawValue = BigDecimal.valueOf(amount.value, Currency.MAX_DECIMALS)
        val scaled = rawValue.setScale(effectiveDecimals, RoundingMode.HALF_UP)
        return if (scaled.compareTo(BigDecimal.ZERO) == 0) {
            BigDecimal.ZERO.setScale(effectiveDecimals, RoundingMode.UNNECESSARY).toPlainString()
        } else {
            scaled.toPlainString()
        }
    }

    /**
     * Parses a user-entered decimal amount string into Fintozzi's fixed-scale minor units
     * (`amount * [Currency.MINOR_UNIT_MULTIPLIER]`, with scale [Currency.MAX_DECIMALS]).
     * Blank input returns `0L`; malformed or overflowing input returns `null`.
     */
    fun parseAmountToMinorUnits(rawInput: String): Amount? {
        val stripped = rawInput
            .replace('\u2212', '-')
            .filterNot { it.isWhitespace() || it == '_' }
        if (stripped.isEmpty()) return Amount.ZERO

        val sign = when {
            stripped.startsWith('-') -> -1
            stripped.startsWith('+') -> 1
            else -> 1
        }
        val unsigned = if (stripped.startsWith('-') || stripped.startsWith('+')) {
            stripped.substring(1)
        } else {
            stripped
        }
        if (unsigned.isEmpty() || unsigned.any { !it.isDigit() && it != '.' && it != ',' }) {
            return null
        }
        if (unsigned.contains("..") || unsigned.contains(",,") || unsigned.contains(".,") || unsigned.contains(",.")) {
            return null
        }

        val lastDot = unsigned.lastIndexOf('.')
        val lastComma = unsigned.lastIndexOf(',')
        val normalized = when {
            lastDot >= 0 && lastComma >= 0 -> {
                val decimalPos = maxOf(lastDot, lastComma)
                val integerPart = unsigned.substring(0, decimalPos).replace(".", "").replace(",", "")
                val fractionalPart = unsigned.substring(decimalPos + 1)
                if (fractionalPart.any { !it.isDigit() }) return null
                "$integerPart.$fractionalPart"
            }
            lastComma >= 0 -> {
                val commaCount = unsigned.count { it == ',' }
                if (commaCount == 1) {
                    unsigned.replace(',', '.')
                } else {
                    val groups = unsigned.split(',')
                    if (groups.first().isEmpty() || groups.drop(1).any { it.length != 3 }) return null
                    unsigned.replace(",", "")
                }
            }
            lastDot >= 0 -> {
                val dotCount = unsigned.count { it == '.' }
                if (dotCount == 1) {
                    unsigned
                } else {
                    val groups = unsigned.split('.')
                    if (groups.first().isEmpty() || groups.drop(1).any { it.length != 3 }) return null
                    unsigned.replace(".", "")
                }
            }
            else -> unsigned
        }

        if (normalized == "." || normalized.isEmpty()) return null

        return try {
            val decimal = BigDecimal(normalized)
            val minorUnits = decimal
                .movePointRight(Currency.MAX_DECIMALS)
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact()
            Amount(if (sign < 0) Math.negateExact(minorUnits) else minorUnits)
        } catch (_: NumberFormatException) {
            null
        } catch (_: ArithmeticException) {
            null
        }
    }

    private fun signPrefixLength(sb: StringBuilder): Int {
        if (sb.isEmpty()) return 0
        val first = sb[0]
        return if (first == '+' || first == '-' || first == '\u2212') 1 else 0
    }
}
