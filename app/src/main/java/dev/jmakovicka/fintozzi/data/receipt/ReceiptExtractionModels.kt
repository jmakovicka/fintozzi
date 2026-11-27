package dev.jmakovicka.fintozzi.data.receipt

import com.google.mlkit.genai.schema.annotations.Generable
import com.google.mlkit.genai.schema.annotations.Guide
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlin.time.Instant

/**
 * Structured extraction payload produced by on-device Gemini Nano via the ML Kit Prompt API.
 *
 * Annotated with both `@Generable` (for constrained Structured Output) and `@Serializable`
 * (for JSON fallback parsing when Structured Output is unavailable on a device build).
 */
@Generable("Extracted transaction details from a receipt or invoice")
@Serializable
data class ExtractedReceiptData(
    @Guide(description = "Total final amount paid as a decimal number with a dot separator, e.g. 1654.00. Empty string if not found.")
    val totalAmount: String = "",

    @Guide(description = "3-letter ISO 4217 currency code such as CZK, EUR, USD. Empty string if not found.")
    val currencyCode: String = "",

    @Guide(description = "Transaction date in YYYY-MM-DD format. Empty string if not found.")
    val date: String = "",

    @Guide(description = "Transaction time in HH:mm 24-hour format. Empty string if not found.")
    val time: String = "",

    @Guide(description = "Exact payee name copied from the provided payees list, or empty string if none matches.")
    val matchedPayee: String = "",

    @Guide(description = "Merchant or vendor name as printed on the receipt or invoice.")
    val merchantName: String = "",

    @Guide(description = "Exact category path copied from the provided categories list, or empty string if unsure.")
    val matchedCategory: String = "",

    @Guide(description = "True for a purchase or expense, false only for a refund or credit note.")
    val isExpense: Boolean = true,

    @Guide(description = "Concise summary of purchased items or invoice purpose, at most 12 words.")
    val note: String = "",
)

/**
 * Context passed alongside OCR text to guide Gemini Nano toward the user's configured
 * categories, recently used payees, and currencies.
 */
data class ReceiptPromptContext(
    val categoryPaths: List<String>,
    val recentPayees: List<String>,
    val currencyCodes: List<String>,
    val today: LocalDate,
)

/**
 * Resolved autofill fields ready to be applied to `TransactionEditUiState`.
 * `null` properties mean the field was not confidently extracted and should leave the
 * editor's current value untouched.
 */
data class ReceiptAutofillResult(
    val primaryAmountText: String? = null,
    val isExpense: Boolean? = null,
    val originalCurrencyId: CurrencyId? = null,
    val currencyMatched: Boolean = false,
    val datetime: Instant? = null,
    val payeeId: PayeeId? = null,
    val categoryId: CategoryId? = null,
    val note: String? = null,
) {
    val hasAnyField: Boolean
        get() = primaryAmountText != null ||
            datetime != null ||
            payeeId != null ||
            categoryId != null ||
            note != null
}

/**
 * Runtime capability status of on-device Gemini Nano (>= V3) receipt extraction.
 */
enum class ReceiptScannerAvailability {
    UNSUPPORTED,
    NEEDS_DOWNLOAD,
    READY,
}

/**
 * Foreground progress stage shown while preparing or scanning a receipt.
 */
enum class ReceiptScanStage {
    DOWNLOADING_MODEL,
    RECOGNIZING_TEXT,
    EXTRACTING_DETAILS,
}

/**
 * Result of running OCR + Gemini Nano extraction on a scanned receipt image.
 */
sealed interface ReceiptExtractionOutcome {
    data class Success(val data: ExtractedReceiptData) : ReceiptExtractionOutcome
    data object NoTextRecognized : ReceiptExtractionOutcome
    data object ModelUnavailable : ReceiptExtractionOutcome
    data object ModelDownloadFailed : ReceiptExtractionOutcome
    data class ExtractionFailed(val reason: String? = null) : ReceiptExtractionOutcome
}
