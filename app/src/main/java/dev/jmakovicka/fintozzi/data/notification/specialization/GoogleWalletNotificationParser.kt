package dev.jmakovicka.fintozzi.data.notification.specialization

import dev.jmakovicka.fintozzi.data.notification.NotificationTemplateMatcher
import java.math.BigDecimal
import java.util.Locale
import java.util.regex.Pattern

/**
 * Pure-Kotlin parser for Google Wallet / Google Pay tap-to-pay notifications, ported from
 * `financisto1-holo` (including symbol-only currency ambiguity handling and CJK/localized card
 * connectors).
 *
 * Depending on the Wallet version and locale, the amount/card line can be either in the
 * notification title or in the text, with the merchant name in the other field, e.g.:
 * - `title = "$4.50 with Visa •••• 1234", text = "STARBUCKS"`
 * - `title = "SILPO", text = "UAH198.00 with Visa PrivatBank ••6810"`
 * - `title = "McDonald's", text = "12,34 € · Mastercard •• 4321"`
 * - `title = "McDonald's Restaurant", text = "$185.00 (使用 國泰世華CUBE卡 (原KOKO卡) ••1234 付款)"`
 */
object GoogleWalletNotificationParser {

    data class ParsedPayment(
        val amount: BigDecimal,
        /** Explicit ISO 4217 3-letter currency code, or `null` when only an ambiguous symbol was present. */
        val currencyCode: String?,
        /** Card label shown in Wallet (e.g. `"Сільпо"` or `"Visa PrivatBank ••6810"`), or `null`. */
        val cardLabel: String?,
        /** Last 4 digits of the card when present, or `null`. */
        val cardLast4: String?,
        /** Merchant / payee name, or `null` if unavailable. */
        val merchant: String?,
    )

    /** Card reference like "•••• 1234", "••1234", "**** 1234", "xx1234". */
    private val CARD_PATTERN = Pattern.compile("""(?:[•∙●✱*]+|[xX]{2,})\s*(\d{4})\b""")

    /** Explicit ISO 4217 codes to avoid mistaking arbitrary 3-letter merchant words for currencies. */
    private const val CURRENCY_ISO =
        "USD|EUR|GBP|UAH|RUB|PLN|CZK|JPY|CNY|INR|TRY|KRW|BRL|CAD|AUD|CHF|SEK|NOK|DKK|" +
            "HUF|RON|BGN|ILS|AED|SAR|KZT|GEL|MDL|HKD|SGD|NZD|ZAR|MXN|THB|BYN|GBX|TWD"

    private const val CURRENCY_MARKER =
        """US\$|R\$|\$|€|£|₴|₽|¥|₹|₺|₩|zł|Kč|грн\.?|руб\.?|(?<![A-Z])(?:$CURRENCY_ISO)(?![A-Z])"""

    private const val NUMBER =
        """\d{1,3}(?:[ \u00A0\u202F.,]?\d{3})*(?:[.,]\d{1,2})?"""

    /** Monetary amount with a currency symbol or ISO code before or after the number. */
    private val MONEY_PATTERN = Pattern.compile(
        """(?:($CURRENCY_MARKER)\s?)?($NUMBER)(?:\s?($CURRENCY_MARKER))?""",
    )

    /** `"$5.00 at Starbucks with Visa ••1234"` — merchant embedded in the payment line. */
    private val MERCHANT_IN_PAYMENT_LINE = Pattern.compile(
        """\bat\s+(.+?)(?=\s+with\b|\s*$)""",
        Pattern.CASE_INSENSITIVE,
    )

    /**
     * Card/payment method connector. Wallet uses English `"with"` in many locales alongside
     * localized connectors (`через`, `карткою`, `з карткою`, `con`, `mit`, `avec`, `使用`).
     */
    private val CARD_LABEL_PATTERN = Pattern.compile(
        """(?:(?<![\p{L}\p{N}_])(?:with|через|карткою|з карткою|con|mit|avec)\s+|使用\s*)(.+?)\s*$""",
        Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE,
    )

    private val TRAILING_CARD_DECORATION = Regex("""(?:\s*付款)?\s*[)）·・]\s*$""")
    private val ISO_CURRENCY_REGEX = Regex("""^[A-Z]{3}$""")

    private val IGNORED_MERCHANT_TITLES = setOf(
        "google wallet",
        "google pay",
        "гаманець google",
    )

    /**
     * Parses [title] and [text] into a [ParsedPayment], or returns `null` if the notification
     * does not look like a payment (e.g. card added, loyalty pass update, contactless setup).
     */
    fun parse(title: String?, text: String?): ParsedPayment? {
        val cleanTitle = title.orEmpty().trim()
        val cleanText = text.orEmpty().trim()

        var titleMoney = findMoney(cleanTitle)
        var textMoney = findMoney(cleanText)

        if (titleMoney != null && textMoney != null) {
            val titleScore = paymentLineScore(cleanTitle)
            val textScore = paymentLineScore(cleanText)
            if (textScore > titleScore) {
                titleMoney = null
            } else if (titleScore > textScore) {
                textMoney = null
            }
        }

        val money: ParsedMoney
        val paymentLine: String
        val merchantLine: String
        when {
            titleMoney != null -> {
                money = titleMoney
                paymentLine = cleanTitle
                merchantLine = cleanText
            }
            textMoney != null -> {
                money = textMoney
                paymentLine = cleanText
                merchantLine = cleanTitle
            }
            else -> return null
        }

        if (money.amount.compareTo(BigDecimal.ZERO) <= 0) return null

        val cardLabel = extractCardLabel(paymentLine)
        val cardLast4 = findCardLast4(cardLabel, cleanTitle, cleanText)
        val merchant = extractMerchant(merchantLine, paymentLine)

        return ParsedPayment(
            amount = money.amount,
            currencyCode = money.currencyCode,
            cardLabel = cardLabel,
            cardLast4 = cardLast4,
            merchant = merchant,
        )
    }

    private fun paymentLineScore(line: String): Int {
        var score = 0
        if (CARD_LABEL_PATTERN.matcher(line).find()) score += 2
        if (CARD_PATTERN.matcher(line).find()) score += 1
        return score
    }

    private fun extractCardLabel(paymentLine: String): String? {
        val matcher = CARD_LABEL_PATTERN.matcher(paymentLine)
        if (!matcher.find()) return null
        val cleaned = matcher.group(1)
            .orEmpty()
            .trim()
            .replace(TRAILING_CARD_DECORATION, "")
            .trim()
        return cleaned.takeIf(String::isNotEmpty)
    }

    private data class ParsedMoney(
        val amount: BigDecimal,
        val currencyCode: String?,
    )

    private fun findMoney(text: String): ParsedMoney? {
        if (text.isEmpty()) return null
        val matcher = MONEY_PATTERN.matcher(text)
        while (matcher.find()) {
            val marker = matcher.group(1) ?: matcher.group(3) ?: continue
            val parsedAmount = NotificationTemplateMatcher.toBigDecimal(matcher.group(2)) ?: continue
            return ParsedMoney(
                amount = parsedAmount,
                currencyCode = toIsoCurrencyCode(marker),
            )
        }
        return null
    }

    /**
     * Only explicit 3-letter ISO 4217 codes resolve a foreign currency. Currency symbols such as
     * `$` or `¥` are ambiguous across countries, so symbol-only notifications are treated as
     * payments in the matched account's local currency (matching financisto-holo commit `bca4bb6`).
     */
    private fun toIsoCurrencyCode(marker: String): String? =
        marker.takeIf { ISO_CURRENCY_REGEX.matches(it) }

    private fun findCardLast4(vararg candidates: String?): String? {
        for (candidate in candidates) {
            if (candidate.isNullOrEmpty()) continue
            val matcher = CARD_PATTERN.matcher(candidate)
            if (matcher.find()) {
                return matcher.group(1)
            }
        }
        return null
    }

    private fun extractMerchant(merchantLine: String, paymentLine: String): String? {
        var merchant = merchantLine.trim()
        if (merchant.startsWith("at ", ignoreCase = true)) {
            merchant = merchant.substring(3).trim()
        }
        if (merchant.isEmpty() || merchant.lowercase(Locale.ROOT) in IGNORED_MERCHANT_TITLES) {
            val matcher = MERCHANT_IN_PAYMENT_LINE.matcher(paymentLine)
            if (matcher.find()) {
                return matcher.group(1)?.trim()?.takeIf(String::isNotEmpty)
            }
            return null
        }
        return merchant
    }
}
