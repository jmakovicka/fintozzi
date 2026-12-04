package dev.jmakovicka.fintozzi.data.notification

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.TreeMap
import java.util.regex.Matcher
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

data class NotificationTemplateMatch(
    val priceText: String,
    val price: BigDecimal?,
    val accountDigits: String? = null,
    val accountName: String? = null,
    val transferToAccountName: String? = null,
    val payeeText: String? = null,
    val tagText: String? = null,
    val currencyCode: String? = null,
    val balanceText: String? = null,
    val dateText: String? = null,
    val timestampMillis: Long? = null,
    val text: String? = null,
)

/**
 * Pure-Kotlin pattern matcher for notification templates, compatible with
 * Financisto / financisto-holo placeholder syntax (`{{p}}`, `{{a}}`, `<:P:>`, etc.).
 */
object NotificationTemplateMatcher {

    private const val BALANCE_REGEXP =
        """\s{0,3}([\d\.,\-\+']+(?:[\d \u00A0\u202F\.,]+?)*)\s{0,3}"""

    /**
     * Lookahead appended to a lazy capture that has no closing anchor so it extends
     * to the end of its line rather than stopping after a single character.
     */
    private const val END_OF_LINE = """(?=[\r\n]|$)"""

    private val REGEX_META_CHARS = Regex("""([.\[\]{}()*+\-?^$|\\])""")
    private val NON_NUMERIC_PUNCTUATION = Regex("""[^0-9,.]""")
    private val NOTE_TEXT_TOKEN = Regex("""\{\{t\}\}|<:T:>""", RegexOption.IGNORE_CASE)

    enum class Placeholder(
        val code: String,
        val token: String,
        val regexp: String,
    ) {
        ANY("<::>", "{{*}}", ".*?"),
        ACCOUNT("<:A:>", "{{a}}", """\s{0,3}(\d{4})\s{0,3}"""),
        BALANCE("<:B:>", "{{b}}", BALANCE_REGEXP),
        ACCOUNT_NAME("<:C:>", "{{c}}", """(\S+?)"""),
        DATE("<:D:>", "{{d}}", """\s{0,3}(\d[\d\. /:-]{12,14}\d)\s*?"""),
        PAYEE("<:E:>", "{{e}}", """([^\r\n]+?)"""),
        CURRENCY("<:F:>", "{{f}}", """([A-Z]{3})"""),
        TIMESTAMP_MILLIS("<:G:>", "{{g}}", """(\d{1,13})"""),
        PRICE("<:P:>", "{{p}}", BALANCE_REGEXP),
        TAG("<:R:>", "{{r}}", """(\S+?)"""),
        TEXT("<:T:>", "{{t}}", """(.*?)"""),
        GREEDY_TEXT("<:U:>", "{{u}}", """(.*)"""),
        TRANSFER_TO_ACCOUNT_NAME("<:X:>", "{{x}}", """(\S+?)"""),
    }

    /**
     * Matches [template] against [body] and extracts all captured placeholders.
     * Returns `null` if [template] does not contain the required `{{p}}` price placeholder,
     * is syntactically invalid, or does not match [body].
     */
    fun match(template: String, body: String): NotificationTemplateMatch? {
        if (template.isBlank() || body.isEmpty()) return null

        val normalized = preprocessPatterns(template)
        val phIndexes = findPlaceholderIndexes(normalized) ?: return null

        val endsWithLazy = endsWithLazyCapture(normalized)
        val endsWithLazyThenAny = !endsWithLazy &&
            normalized.endsWith(Placeholder.ANY.code) &&
            endsWithLazyCapture(normalized.dropLast(Placeholder.ANY.code.length))

        // Escape literal regex characters while keeping canonical `<:X:>` / `<::>` codes intact
        var compiled = REGEX_META_CHARS.replace(normalized, """\\$1""")
        for (placeholder in Placeholder.entries) {
            val groupIdx = phIndexes[placeholder.ordinal]
            if (groupIdx != -1) {
                compiled = compiled.replaceFirst(placeholder.code, placeholder.regexp)
            }
        }
        compiled = compiled.replace(Placeholder.ANY.code, Placeholder.ANY.regexp)

        if (endsWithLazy) {
            compiled += END_OF_LINE
        } else if (endsWithLazyThenAny) {
            compiled = compiled.dropLast(Placeholder.ANY.regexp.length) +
                END_OF_LINE + Placeholder.ANY.regexp
        }

        val matcher = try {
            Pattern.compile(compiled, Pattern.DOTALL).matcher(body)
        } catch (_: PatternSyntaxException) {
            return null
        }

        if (!matcher.find()) return null

        fun group(p: Placeholder): String? {
            val idx = phIndexes[p.ordinal]
            if (idx < 0) return null
            val groupNum = idx + 1
            return if (groupNum <= matcher.groupCount()) matcher.group(groupNum) else null
        }

        val rawPrice = group(Placeholder.PRICE) ?: return null
        val text = group(Placeholder.TEXT) ?: group(Placeholder.GREEDY_TEXT)

        return NotificationTemplateMatch(
            priceText = rawPrice.trim(),
            price = toBigDecimal(rawPrice),
            accountDigits = group(Placeholder.ACCOUNT)?.trim()?.takeIf(String::isNotEmpty),
            accountName = group(Placeholder.ACCOUNT_NAME)?.trim()?.takeIf(String::isNotEmpty),
            transferToAccountName = group(Placeholder.TRANSFER_TO_ACCOUNT_NAME)?.trim()?.takeIf(String::isNotEmpty),
            payeeText = group(Placeholder.PAYEE)?.trim()?.takeIf(String::isNotEmpty),
            tagText = group(Placeholder.TAG)?.trim()?.takeIf(String::isNotEmpty),
            currencyCode = group(Placeholder.CURRENCY)?.trim()?.takeIf(String::isNotEmpty),
            balanceText = group(Placeholder.BALANCE)?.trim()?.takeIf(String::isNotEmpty),
            dateText = group(Placeholder.DATE)?.trim()?.takeIf(String::isNotEmpty),
            timestampMillis = group(Placeholder.TIMESTAMP_MILLIS)?.trim()?.toLongOrNull(),
            text = text,
        )
    }

    /**
     * Parses a locale-formatted number string (including spaces, NBSP/NNBSP, apostrophes,
     * dots, commas, and negative signs/parentheses) into a [BigDecimal], matching
     * financisto-holo's `SmsTransactionProcessor.toBigDecimal` semantics.
     */
    fun toBigDecimal(value: String?): BigDecimal? {
        if (value == null || value.trim().isEmpty()) return null

        val trimmed = value.trim()
        val isNegative = (trimmed.contains("(") && trimmed.contains(")")) ||
            trimmed.endsWith("-") ||
            trimmed.startsWith("-")

        var parsedValue = NON_NUMERIC_PUNCTUATION.replace(trimmed, "")
        if (parsedValue.isEmpty() || parsedValue.none(Char::isDigit)) return null
        if (isNegative) {
            parsedValue = "-$parsedValue"
        }

        val lastPoint = parsedValue.lastIndexOf('.')
        val lastComma = parsedValue.lastIndexOf(',')

        return runCatching {
            when {
                lastPoint == -1 && lastComma == -1 -> BigDecimal(parsedValue)
                lastPoint > -1 && lastComma == -1 -> {
                    val firstPoint = parsedValue.indexOf('.')
                    if (firstPoint != lastPoint) {
                        BigDecimal(parsedValue.replace(".", ""))
                    } else {
                        BigDecimal(parsedValue)
                    }
                }
                lastPoint == -1 && lastComma > -1 -> {
                    val firstComma = parsedValue.indexOf(',')
                    if (firstComma != lastComma || lastComma < parsedValue.length - 3) {
                        BigDecimal(parsedValue.replace(",", ""))
                    } else {
                        BigDecimal(parsedValue.replace(',', '.'))
                    }
                }
                lastPoint < lastComma -> {
                    BigDecimal(parsedValue.replace(".", "").replace(',', '.'))
                }
                else -> {
                    BigDecimal(parsedValue.replace(",", ""))
                }
            }
        }.getOrNull()
    }

    /**
     * Scales a positive or negative [price] into unsigned minor units for a currency with [decimals]
     * fractional digits (e.g., `12.34` with `decimals = 2` -> `1234L`, `1500` with `decimals = 0` -> `1500L`).
     */
    fun scaleToMinorUnits(price: BigDecimal, decimals: Int): Long {
        val clampedDecimals = decimals.coerceIn(0, 6)
        return price.abs()
            .movePointRight(clampedDecimals)
            .setScale(0, RoundingMode.HALF_UP)
            .longValueExact()
    }

    /**
     * Resolves the final transaction note from template configuration, extracted `{{t}}`/`{{u}}` text,
     * and the full notification body.
     */
    fun resolveNote(
        templateNote: String?,
        matchedText: String?,
        fullBody: String,
        saveBodyToNote: Boolean,
    ): String? {
        if (!templateNote.isNullOrEmpty()) {
            val replacement = matchedText.orEmpty()
            return NOTE_TEXT_TOKEN.replace(templateNote) { replacement }
                .trim()
                .takeIf(String::isNotEmpty)
        }
        if (!matchedText.isNullOrBlank()) {
            return matchedText.trim()
        }
        if (saveBodyToNote) {
            return fullBody.trim().takeIf(String::isNotEmpty)
        }
        return null
    }

    fun hasRequiredPricePlaceholder(template: String): Boolean =
        findPlaceholderIndexes(preprocessPatterns(template)) != null

    internal fun endsWithLazyCapture(normalizedTemplate: String): Boolean =
        Placeholder.entries.any { p ->
            normalizedTemplate.endsWith(p.code) && p.regexp.endsWith("?)")
        }

    private fun preprocessPatterns(template: String): String {
        var result = template
        for (ph in Placeholder.entries) {
            result = replaceAllIgnoreCase(result, ph.token, ph.code)
            result = replaceAllIgnoreCase(result, ph.code, ph.code)
        }
        return result
    }

    private fun replaceAllIgnoreCase(source: String, target: String, replacement: String): String =
        Pattern.compile(Pattern.quote(target), Pattern.CASE_INSENSITIVE)
            .matcher(source)
            .replaceAll(Matcher.quoteReplacement(replacement))

    internal fun findPlaceholderIndexes(normalizedTemplate: String): IntArray? {
        val sorted = TreeMap<Int, Placeholder>()
        var foundPrice = false
        for (p in Placeholder.entries) {
            val idx = normalizedTemplate.indexOf(p.code)
            if (idx >= 0) {
                if (p == Placeholder.PRICE) {
                    foundPrice = true
                }
                if (p != Placeholder.ANY) {
                    sorted[idx] = p
                }
            }
        }
        if (!foundPrice) return null
        val result = IntArray(Placeholder.entries.size) { -1 }
        var groupIndex = 0
        for (p in sorted.values) {
            result[p.ordinal] = groupIndex++
        }
        return result
    }
}
