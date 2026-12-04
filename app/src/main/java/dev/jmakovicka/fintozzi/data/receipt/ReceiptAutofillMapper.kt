package dev.jmakovicka.fintozzi.data.receipt

import dev.jmakovicka.fintozzi.data.category.CategoryTreeHelper
import dev.jmakovicka.fintozzi.data.format.MoneyFormatter
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.aliasList
import dev.jmakovicka.fintozzi.ui.common.FuzzySearchMatcher
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import java.util.Locale
import kotlin.time.Instant

/**
 * Pure-Kotlin mapper converting [ExtractedReceiptData] into validated [ReceiptAutofillResult]
 * values aligned with the user's configured Fintozzi entities.
 */
object ReceiptAutofillMapper {

    const val CATEGORY_PATH_SEPARATOR: String = " > "
    private const val MAX_NOTE_LENGTH: Int = 200

    private val ISO_DATE_REGEX = Regex("""^(\d{4})[-/.](\d{1,2})[-/.](\d{1,2})$""")
    private val EURO_DATE_REGEX = Regex("""^(\d{1,2})[./-](\d{1,2})[./-](\d{2,4})$""")
    private val TIME_REGEX = Regex("""^(\d{1,2}):(\d{2})(?::(\d{2}))?$""")
    private val AMOUNT_CLEANUP_REGEX = Regex("""[^0-9,.\-+]""")

    fun buildPromptContext(
        categories: List<Category>,
        recentPayees: List<Payee>,
        currencies: List<Currency>,
        today: LocalDate,
    ): ReceiptPromptContext {
        val categoriesById = categories.associateBy { it.id }
        val categoryPaths = categories
            .filter { it.title.isNotBlank() }
            .mapNotNull { category ->
                CategoryTreeHelper.formatCategoryPath(
                    categoryId = category.id,
                    categoriesById = categoriesById,
                    separator = CATEGORY_PATH_SEPARATOR,
                )
            }
            .distinct()

        val payeeTitles = recentPayees
            .mapNotNull { it.title?.trim()?.takeIf(String::isNotEmpty) }
            .distinct()

        val currencyCodes = currencies
            .filter { it.name.isNotBlank() }
            .map { it.name.trim().uppercase(Locale.ROOT) }
            .distinct()

        return ReceiptPromptContext(
            categoryPaths = categoryPaths,
            recentPayees = payeeTitles,
            currencyCodes = currencyCodes,
            today = today,
        )
    }

    fun map(
        extracted: ExtractedReceiptData,
        categories: List<Category>,
        allActivePayees: List<Payee>,
        recentPayees: List<Payee>,
        currencies: List<Currency>,
        fromAccountCurrency: Currency?,
        fallbackDatetime: Instant,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
    ): ReceiptAutofillResult {
        val matchedCurrency = matchCurrency(extracted.currencyCode, currencies)
        val isForeignCurrency = matchedCurrency != null &&
            fromAccountCurrency != null &&
            matchedCurrency.id != fromAccountCurrency.id
        val effectiveOriginalCurrencyId: CurrencyId? = if (isForeignCurrency) matchedCurrency.id else null
        val targetAmountCurrency = matchedCurrency ?: fromAccountCurrency

        val parsedAmount = parseAmountMinorUnits(extracted.totalAmount, targetAmountCurrency)
        val primaryAmountText = parsedAmount?.let { amount ->
            MoneyFormatter.formatEditableAmount(amount.abs(), targetAmountCurrency)
        }

        val matchedPayee = matchPayee(
            modelPayee = extracted.matchedPayee,
            merchantName = extracted.merchantName,
            recentPayees = recentPayees,
            allActivePayees = allActivePayees,
        )

        val matchedCategory = matchCategory(
            modelCategory = extracted.matchedCategory,
            categories = categories,
        )

        val parsedDatetime = parseDateTime(
            rawDate = extracted.date,
            rawTime = extracted.time,
            fallbackDatetime = fallbackDatetime,
            timeZone = timeZone,
        )

        val composedNote = composeNote(
            rawNote = extracted.note,
            merchantName = extracted.merchantName,
            hasMatchedPayee = matchedPayee != null,
        )

        val effectiveIsExpense = if (parsedAmount != null || matchedCategory != null) {
            extracted.isExpense
        } else {
            null
        }

        return ReceiptAutofillResult(
            primaryAmountText = primaryAmountText,
            isExpense = effectiveIsExpense,
            originalCurrencyId = effectiveOriginalCurrencyId,
            currencyMatched = matchedCurrency != null,
            datetime = parsedDatetime,
            payeeId = matchedPayee?.id,
            categoryId = matchedCategory?.id,
            note = composedNote,
        )
    }

    internal fun parseAmountMinorUnits(
        rawAmount: String,
        currency: Currency? = null,
    ): Amount? {
        val trimmed = rawAmount.trim()
        if (trimmed.isEmpty()) return null
        val cleaned = AMOUNT_CLEANUP_REGEX.replace(trimmed, "")
        if (cleaned.isEmpty()) return null

        val normalized = normalizeDecimalSeparators(cleaned, currency)
        val amount = MoneyFormatter.parseAmountToMinorUnits(normalized, currency) ?: return null
        return amount.takeIf { it.isPositive }
    }

    private fun normalizeDecimalSeparators(
        raw: String,
        currency: Currency? = null,
    ): String {
        val lastDot = raw.lastIndexOf('.')
        val lastComma = raw.lastIndexOf(',')
        return when {
            lastDot >= 0 && lastComma >= 0 -> {
                if (lastComma > lastDot) {
                    // European format: 1.654,00 -> 1654.00
                    raw.replace(".", "").replace(',', '.')
                } else {
                    // US/UK format: 1,654.00 -> 1654.00
                    raw.replace(",", "")
                }
            }
            lastComma >= 0 -> {
                val digitsAfter = raw.length - lastComma - 1
                val digitsBefore = raw.substring(0, lastComma).filter(Char::isDigit)
                val storageDecimals = Currency.storageDecimalsOf(currency)
                val decimalSep = currency?.decimalSeparator?.let { MoneyFormatter.parseSeparator(it, '.') }
                val groupSep = currency?.groupSeparator?.let { MoneyFormatter.parseSeparator(it, ',') }
                val isDecimalComma = raw.count { it == ',' } == 1 && (
                    digitsAfter in 1..2 ||
                        (
                            digitsAfter == 3 &&
                                storageDecimals == 3 &&
                                (decimalSep == ',' || groupSep != ',' || digitsBefore == "0")
                            )
                    )
                if (isDecimalComma) {
                    raw.replace(',', '.')
                } else {
                    raw.replace(",", "")
                }
            }
            else -> raw
        }
    }

    internal fun matchCurrency(
        rawCode: String,
        currencies: List<Currency>,
    ): Currency? {
        val token = rawCode.trim()
        if (token.isEmpty()) return null
        val upper = token.uppercase(Locale.ROOT)
        val normalizedToken = FuzzySearchMatcher.normalize(token)

        // 1. Exact ISO code match (`Currency.name`, e.g., "CZK", "EUR", "USD")
        currencies.firstOrNull { it.name.trim().equals(upper, ignoreCase = true) }?.let { return it }

        // 2. Exact currency symbol match (e.g., "Kč", "€", "$")
        val symbolMatches = currencies.filter {
            it.symbol.isNotBlank() && FuzzySearchMatcher.normalize(it.symbol.trim()) == normalizedToken
        }
        if (symbolMatches.size == 1) return symbolMatches.first()
        symbolMatches.firstOrNull { it.isDefault }?.let { return it }

        // 3. Common alias mapping (e.g., "Kč" / "Kc" -> "CZK", "€" -> "EUR")
        val aliasIso = CURRENCY_SYMBOL_ALIASES[normalizedToken]
        if (aliasIso != null) {
            currencies.firstOrNull { it.name.trim().equals(aliasIso, ignoreCase = true) }?.let { return it }
        }
        return null
    }

    internal fun matchPayee(
        modelPayee: String,
        merchantName: String,
        recentPayees: List<Payee>,
        allActivePayees: List<Payee>,
    ): Payee? {
        val modelCandidate = modelPayee.trim()
        if (modelCandidate.isNotEmpty()) {
            findExactNormalizedPayee(modelCandidate, recentPayees)?.let { return it }
            findExactNormalizedPayee(modelCandidate, allActivePayees)?.let { return it }
        }

        val merchantCandidate = merchantName.trim()
        if (merchantCandidate.isNotEmpty()) {
            findExactNormalizedPayee(merchantCandidate, recentPayees)?.let { return it }
            findExactNormalizedPayee(merchantCandidate, allActivePayees)?.let { return it }
            findUnambiguousMerchantMatch(merchantCandidate, allActivePayees)?.let { return it }
        }
        return null
    }

    private fun findExactNormalizedPayee(query: String, payees: List<Payee>): Payee? {
        val normalized = FuzzySearchMatcher.normalize(query).trim()
        if (normalized.isEmpty()) return null
        payees.firstOrNull { payee ->
            val title = payee.title?.trim() ?: return@firstOrNull false
            FuzzySearchMatcher.normalize(title) == normalized
        }?.let { return it }
        return payees.firstOrNull { payee ->
            payee.aliasList().any { alias -> FuzzySearchMatcher.normalize(alias) == normalized }
        }
    }

    private fun findUnambiguousMerchantMatch(merchant: String, payees: List<Payee>): Payee? {
        val normalizedMerchant = FuzzySearchMatcher.normalize(merchant).trim()
        if (normalizedMerchant.length < 3) return null
        val merchantTokens = normalizedMerchant.split(TOKEN_SPLIT_REGEX).filter { it.length >= 3 }
        val matches = payees.filter { payee ->
            val candidates = buildList {
                payee.title?.trim()?.takeIf(String::isNotEmpty)?.let(::add)
                addAll(payee.aliasList())
            }
            candidates.any { candidate ->
                val normalizedCandidate = FuzzySearchMatcher.normalize(candidate)
                if (normalizedCandidate.length < 3) return@any false
                normalizedMerchant.startsWith("$normalizedCandidate ") ||
                    normalizedCandidate.startsWith("$normalizedMerchant ") ||
                    (merchantTokens.isNotEmpty() && merchantTokens.first() == normalizedCandidate)
            }
        }
        return matches.singleOrNull()
    }

    internal fun matchCategory(
        modelCategory: String,
        categories: List<Category>,
    ): Category? {
        val raw = modelCategory.trim()
        if (raw.isEmpty()) return null

        val categoriesById = categories.associateBy { it.id }
        val normalizedQuery = normalizeCategoryPath(raw)
        if (normalizedQuery.isEmpty()) return null

        // 1. Exact normalized full path match ("Home > Furniture")
        categories.firstOrNull { category ->
            val path = CategoryTreeHelper.formatCategoryPath(
                categoryId = category.id,
                categoriesById = categoriesById,
                separator = CATEGORY_PATH_SEPARATOR,
            ) ?: return@firstOrNull false
            normalizeCategoryPath(path) == normalizedQuery
        }?.let { return it }

        // 2. Fallback: match leaf title if unambiguous
        val leafSegment = normalizedQuery.substringAfterLast('>').trim()
        if (leafSegment.isNotEmpty()) {
            val leafMatches = categories.filter {
                FuzzySearchMatcher.normalize(it.title).trim() == leafSegment
            }
            if (leafMatches.size == 1) return leafMatches.first()
        }
        return null
    }

    private fun normalizeCategoryPath(path: String): String =
        path.split('>', '›', '/')
            .map { FuzzySearchMatcher.normalize(it).trim() }
            .filter(String::isNotEmpty)
            .joinToString(" > ")

    internal fun parseDateTime(
        rawDate: String,
        rawTime: String,
        fallbackDatetime: Instant,
        timeZone: TimeZone,
    ): Instant? {
        val date = parseLocalDate(rawDate) ?: return null
        val fallbackLocal = fallbackDatetime.toLocalDateTime(timeZone)
        val time = parseLocalTime(rawTime) ?: fallbackLocal.time
        return LocalDateTime(date, time).toInstant(timeZone)
    }

    internal fun parseLocalDate(rawDate: String): LocalDate? {
        val trimmed = rawDate.trim()
        if (trimmed.isEmpty()) return null

        ISO_DATE_REGEX.matchEntire(trimmed)?.let { match ->
            val year = match.groupValues[1].toIntOrNull() ?: return null
            val month = match.groupValues[2].toIntOrNull() ?: return null
            val day = match.groupValues[3].toIntOrNull() ?: return null
            return runCatching { LocalDate(year, month, day) }.getOrNull()
        }

        EURO_DATE_REGEX.matchEntire(trimmed)?.let { match ->
            val day = match.groupValues[1].toIntOrNull() ?: return null
            val month = match.groupValues[2].toIntOrNull() ?: return null
            val rawYear = match.groupValues[3].toIntOrNull() ?: return null
            val year = if (rawYear < 100) 2000 + rawYear else rawYear
            return runCatching { LocalDate(year, month, day) }.getOrNull()
        }
        return null
    }

    internal fun parseLocalTime(rawTime: String): LocalTime? {
        val trimmed = rawTime.trim()
        if (trimmed.isEmpty()) return null
        val match = TIME_REGEX.matchEntire(trimmed) ?: return null
        val hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].toIntOrNull() ?: return null
        val second = match.groupValues[3].toIntOrNull() ?: 0
        return runCatching { LocalTime(hour, minute, second) }.getOrNull()
    }

    private fun composeNote(
        rawNote: String,
        merchantName: String,
        hasMatchedPayee: Boolean,
    ): String? {
        val cleanNote = rawNote.trim()
        val cleanMerchant = merchantName.trim()

        val result = when {
            !hasMatchedPayee && cleanMerchant.isNotEmpty() && cleanNote.isNotEmpty() -> {
                val normalizedNote = FuzzySearchMatcher.normalize(cleanNote)
                val normalizedMerchant = FuzzySearchMatcher.normalize(cleanMerchant)
                if (normalizedNote.contains(normalizedMerchant)) {
                    cleanNote
                } else {
                    "$cleanMerchant — $cleanNote"
                }
            }
            !hasMatchedPayee && cleanMerchant.isNotEmpty() -> cleanMerchant
            cleanNote.isNotEmpty() -> cleanNote
            else -> return null
        }
        return result.take(MAX_NOTE_LENGTH)
    }

    private val TOKEN_SPLIT_REGEX = Regex("""[\s,.\-_/\\]+""")

    private val CURRENCY_SYMBOL_ALIASES: Map<String, String> = mapOf(
        "kc" to "CZK",
        "€" to "EUR",
        "eur" to "EUR",
        "$" to "USD",
        "usd" to "USD",
        "£" to "GBP",
        "gbp" to "GBP",
        "zl" to "PLN",
        "pln" to "PLN",
        "chf" to "CHF",
        "ft" to "HUF",
    )
}
