package dev.jmakovicka.fintozzi.data.format

import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.Money
import dev.jmakovicka.fintozzi.db.entities.SymbolFormat
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

object MoneyFormatter {

    fun toBigDecimal(
        amount: Amount,
        storageDecimals: Int = Currency.DEFAULT_DECIMALS,
    ): BigDecimal = BigDecimal.valueOf(amount.value, storageDecimals)

    fun toBigDecimal(
        amount: Amount,
        currency: Currency?,
    ): BigDecimal = toBigDecimal(amount, Currency.storageDecimalsOf(currency))

    fun toBigDecimal(money: Money): BigDecimal = toBigDecimal(money.amount, money.currency)

    fun toMajorUnits(
        amount: Amount,
        storageDecimals: Int = Currency.DEFAULT_DECIMALS,
    ): Double = Currency.scaleDoubleByPowerOfTen(amount.value.toDouble(), -storageDecimals)

    fun toMajorUnits(
        amount: Amount,
        currency: Currency?,
    ): Double = toMajorUnits(amount, Currency.storageDecimalsOf(currency))

    fun toMajorUnits(money: Money): Double = toMajorUnits(money.amount, money.currency)

    /**
     * Converts a major-unit [BigDecimal] to scaled minor units at [storageDecimals] using
     * [roundingMode]. Returns `null` if the scaled value overflows [Long].
     */
    fun fromMajorUnits(
        majorUnits: BigDecimal,
        storageDecimals: Int = Currency.DEFAULT_DECIMALS,
        roundingMode: RoundingMode = RoundingMode.HALF_UP,
    ): Amount? = try {
        Amount(
            majorUnits
                .movePointRight(storageDecimals)
                .setScale(0, roundingMode)
                .longValueExact(),
        )
    } catch (_: ArithmeticException) {
        null
    }

    fun fromMajorUnits(
        majorUnits: BigDecimal,
        currency: Currency?,
        roundingMode: RoundingMode = RoundingMode.HALF_UP,
    ): Amount? = fromMajorUnits(
        majorUnits = majorUnits,
        storageDecimals = Currency.storageDecimalsOf(currency),
        roundingMode = roundingMode,
    )

    /**
     * Rescales an [Amount] from [fromDecimals] to [toDecimals] (same currency) using exact
     * decimal arithmetic. Returns `null` if the rescaled value overflows [Long].
     */
    fun rescaleAmount(
        amount: Amount,
        fromDecimals: Int,
        toDecimals: Int,
        roundingMode: RoundingMode = RoundingMode.HALF_UP,
    ): Amount? {
        if (fromDecimals == toDecimals || amount.isZero) return amount
        return fromMajorUnits(
            majorUnits = toBigDecimal(amount, fromDecimals),
            storageDecimals = toDecimals,
            roundingMode = roundingMode,
        )
    }

    /**
     * Formats [amount] using canonical `.` decimal notation with no grouping at [storageDecimals]
     * precision (used for RFC 4180 CSV export and machine-readable decimal output).
     */
    fun formatCanonicalDecimal(
        amount: Amount,
        storageDecimals: Int = Currency.DEFAULT_DECIMALS,
    ): String = toBigDecimal(amount, storageDecimals).toPlainString()

    fun formatCanonicalDecimal(
        amount: Amount,
        currency: Currency?,
    ): String = formatCanonicalDecimal(amount, Currency.storageDecimalsOf(currency))

    fun formatCanonicalDecimal(money: Money): String =
        formatCanonicalDecimal(money.amount, money.currency)

    fun formatAmount(
        money: Money,
        addPlus: Boolean = false,
        locale: Locale = Locale.getDefault(),
    ): String = formatAmount(
        amount = money.amount,
        currency = money.currency,
        addPlus = addPlus,
        locale = locale,
    )

    fun formatAmount(
        amount: Amount,
        currency: Currency?,
        addPlus: Boolean = false,
        locale: Locale = Locale.getDefault(),
        storageDecimals: Int = Currency.storageDecimalsOf(currency),
    ): String {
        val decimals = Currency.clampDecimals(
            decimals = currency?.decimals ?: storageDecimals,
            maxDecimals = storageDecimals,
        )
        val rawValue = toBigDecimal(amount, storageDecimals)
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
     * Formats a major-unit [BigDecimal] (such as a currency preview sample) using [currency]'s
     * display rules, independent of storage scale.
     */
    fun formatMajorUnits(
        majorUnits: BigDecimal,
        currency: Currency?,
        addPlus: Boolean = false,
        locale: Locale = Locale.getDefault(),
    ): String {
        val storageDecimals = Currency.storageDecimalsOf(currency)
        val amount = fromMajorUnits(majorUnits, storageDecimals) ?: Amount.ZERO
        return formatAmount(
            amount = amount,
            currency = currency,
            addPlus = addPlus,
            locale = locale,
            storageDecimals = storageDecimals,
        )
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
        storageDecimals: Int = Currency.storageDecimalsOf(currency),
    ): String = formatEditableAmount(
        amount = amount,
        decimals = currency?.decimals,
        storageDecimals = storageDecimals,
    )

    fun formatEditableAmount(money: Money): String =
        formatEditableAmount(amount = money.amount, currency = money.currency)

    fun formatEditableAmount(
        amount: Amount,
        decimals: Int? = Currency.DEFAULT_DECIMALS,
        storageDecimals: Int = Currency.DEFAULT_DECIMALS,
    ): String {
        val effectiveDecimals = Currency.clampDecimals(
            decimals = decimals ?: storageDecimals,
            maxDecimals = storageDecimals,
        )
        val rawValue = toBigDecimal(amount, storageDecimals)
        val scaled = rawValue.setScale(effectiveDecimals, RoundingMode.HALF_UP)
        return if (scaled.compareTo(BigDecimal.ZERO) == 0) {
            BigDecimal.ZERO.setScale(effectiveDecimals, RoundingMode.UNNECESSARY).toPlainString()
        } else {
            scaled.toPlainString()
        }
    }

    fun parseAmountToMinorUnits(
        rawInput: String,
        currency: Currency?,
    ): Amount? = parseAmountToMinorUnits(
        rawInput = rawInput,
        storageDecimals = Currency.storageDecimalsOf(currency),
    )

    /**
     * Parses [rawInput] into a [Money] value at [currency]'s storage scale.
     * Blank input returns [Money.zero]; malformed or overflowing input returns `null`.
     */
    fun parseMoney(
        rawInput: String,
        currency: Currency,
    ): Money? = parseAmountToMinorUnits(rawInput, currency)?.let { Money(it, currency) }

    /**
     * Parses a user-entered decimal amount string into minor units at [storageDecimals] precision
     * (`amount * 10^storageDecimals`).
     * Blank input returns [Amount.ZERO]; malformed or overflowing input returns `null`.
     */
    fun parseAmountToMinorUnits(
        rawInput: String,
        storageDecimals: Int = Currency.DEFAULT_DECIMALS,
    ): Amount? {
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
                .movePointRight(storageDecimals)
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
