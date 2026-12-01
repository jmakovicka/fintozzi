package dev.jmakovicka.fintozzi.data.receipt

import kotlinx.serialization.json.Json

/**
 * Pure-Kotlin prompt builder, token-budget trimmer, and JSON fallback parser for ML Kit GenAI
 * Prompt API receipt/invoice extraction.
 */
object ReceiptPromptBuilder {

    const val DEFAULT_RECENT_PAYEES_LIMIT: Int = 50
    const val DEFAULT_MAX_OCR_CHARS: Int = 5_000
    const val MIN_PREFIX_WORDS_FOR_CACHING: Int = 200

    private val JSON = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    /**
     * Concise system instruction (< 150 words) for Gemini Nano V3+.
     */
    const val SYSTEM_INSTRUCTION: String =
        "You extract personal-finance transaction fields from receipt or invoice OCR text. " +
            "Pick the final total amount actually paid (ignore subtotals, VAT/DPH breakdown, and individual items). " +
            "For matchedPayee and matchedCategory, copy an exact entry from the provided lists or return an empty string. " +
            "Never invent a list entry. " +
            "Format totalAmount with a dot decimal separator (e.g. 1654.00), currencyCode as 3-letter ISO 4217, " +
            "date as YYYY-MM-DD, and time as HH:mm (24-hour). " +
            "Set isExpense to false only for refunds or credit notes. " +
            "Keep note concise (at most 12 words)."

    /**
     * Builds the static prefix containing task instructions, examples, and user reference lists.
     * Useful both as the prefix for implicit prefix caching (when > 200 words) and combined with
     * [buildDynamicReceiptPart] for standard requests.
     */
    fun buildStaticContextSection(
        context: ReceiptPromptContext,
        includeInstructions: Boolean,
    ): String = buildString {
        if (includeInstructions) {
            append("## Instructions\n")
            append(SYSTEM_INSTRUCTION)
            append("\n\n")
        }

        append("## Example\n")
        append("Input OCR: \"ALZA.CZ a.s.  14.05.26 09:42  USB-C kabel 249,00  Celkem 249,00 CZK\"\n")
        append(
            "Output: totalAmount=\"249.00\", currencyCode=\"CZK\", date=\"2026-05-14\", " +
                "time=\"09:42\", matchedPayee=\"Alza\", merchantName=\"Alza.cz\", " +
                "matchedCategory=\"Shopping > Electronics\", isExpense=true, note=\"USB-C cable\"\n\n",
        )

        append("## Context\n")
        append("<today>")
        append(context.today)
        append("</today>\n")

        if (context.currencyCodes.isNotEmpty()) {
            append("<currencies>\n")
            append(context.currencyCodes.joinToString(separator = ", "))
            append("\n</currencies>\n")
        }

        append("<categories>\n")
        if (context.categoryPaths.isEmpty()) {
            append("(none)")
        } else {
            context.categoryPaths.forEachIndexed { index, path ->
                if (index > 0) append('\n')
                append(path)
            }
        }
        append("\n</categories>\n")

        append("<payees>\n")
        if (context.recentPayees.isEmpty()) {
            append("(none)")
        } else {
            context.recentPayees.forEachIndexed { index, payee ->
                if (index > 0) append('\n')
                append(payee)
            }
        }
        append("\n</payees>")
    }

    /**
     * Builds the dynamic receipt section wrapping [ocrText] in paired XML delimiters.
     */
    fun buildDynamicReceiptPart(
        ocrText: String,
        includeJsonFormatInstructions: Boolean = false,
    ): String = buildString {
        append("## Receipt OCR\n")
        append("<receipt_text>\n")
        append(ocrText.trim())
        append("\n</receipt_text>")
        if (includeJsonFormatInstructions) {
            append("\n\n## Output Format\n")
            append(
                "Return ONLY a valid JSON object with keys: " +
                    "totalAmount, currencyCode, date, time, matchedPayee, merchantName, " +
                    "matchedCategory, isExpense, note.",
            )
        }
    }

    /**
     * Combines [buildStaticContextSection] and [buildDynamicReceiptPart] into a single prompt text
     * (used alongside `SystemInstruction` when not using prefix caching).
     */
    fun buildUserPrompt(
        ocrText: String,
        context: ReceiptPromptContext,
        includeInstructionsInBody: Boolean = false,
        includeJsonFormatInstructions: Boolean = false,
    ): String = buildString {
        append(buildStaticContextSection(context, includeInstructions = includeInstructionsInBody))
        append("\n\n")
        append(
            buildDynamicReceiptPart(
                ocrText = ocrText,
                includeJsonFormatInstructions = includeJsonFormatInstructions,
            ),
        )
    }

    /**
     * Counts approximate words in [text] to decide whether implicit prefix caching (> 200 words)
     * is worthwhile.
     */
    fun wordCount(text: String): Int {
        var words = 0
        var inWord = false
        for (ch in text) {
            if (ch.isWhitespace()) {
                inWord = false
            } else if (!inWord) {
                words++
                inWord = true
            }
        }
        return words
    }

    /**
     * Trims [ocrText] to at most [maxChars] while preserving the top (merchant/header) and bottom
     * (totals/payment/date) lines of the receipt.
     */
    fun trimOcrText(
        ocrText: String,
        maxChars: Int = DEFAULT_MAX_OCR_CHARS,
    ): String {
        val cleaned = ocrText.trim()
        if (cleaned.length <= maxChars) return cleaned
        if (maxChars <= 0) return ""

        val lines = cleaned.lines()
        if (lines.size <= 4) {
            return cleaned.take(maxChars)
        }

        val marker = "\n...\n"
        val budget = (maxChars - marker.length).coerceAtLeast(0)
        val headBudget = (budget * 0.45f).toInt()
        val tailBudget = budget - headBudget

        val headLines = ArrayList<String>()
        var headUsed = 0
        var headIdx = 0
        while (headIdx < lines.size) {
            val line = lines[headIdx]
            val addition = if (headLines.isEmpty()) line.length else line.length + 1
            if (headUsed + addition > headBudget) break
            headLines.add(line)
            headUsed += addition
            headIdx++
        }

        val tailLines = ArrayList<String>()
        var tailUsed = 0
        var tailIdx = lines.lastIndex
        while (tailIdx >= headIdx) {
            val line = lines[tailIdx]
            val addition = if (tailLines.isEmpty()) line.length else line.length + 1
            if (tailUsed + addition > tailBudget) break
            tailLines.add(line)
            tailUsed += addition
            tailIdx--
        }

        if (headLines.isEmpty() && tailLines.isEmpty()) {
            return cleaned.take(maxChars)
        }
        tailLines.reverse()
        return buildString {
            append(headLines.joinToString("\n"))
            if (headLines.isNotEmpty() && tailLines.isNotEmpty()) {
                append(marker)
            }
            append(tailLines.joinToString("\n"))
        }
    }

    /**
     * Produces progressively smaller `(ocrText, context)` candidates so the caller can satisfy
     * `GenerativeModel.getTokenLimit()` by shrinking payees first, then OCR text, then categories.
     */
    fun shrinkStep(
        ocrText: String,
        context: ReceiptPromptContext,
    ): Pair<String, ReceiptPromptContext>? {
        return when {
            context.recentPayees.size > 20 -> {
                ocrText to context.copy(recentPayees = context.recentPayees.take(20))
            }
            context.recentPayees.size > 10 -> {
                ocrText to context.copy(recentPayees = context.recentPayees.take(10))
            }
            ocrText.length > 2_500 -> {
                trimOcrText(ocrText, maxChars = 2_500) to context
            }
            context.recentPayees.isNotEmpty() -> {
                ocrText to context.copy(recentPayees = emptyList())
            }
            ocrText.length > 1_200 -> {
                trimOcrText(ocrText, maxChars = 1_200) to context
            }
            context.categoryPaths.size > 40 -> {
                ocrText to context.copy(categoryPaths = context.categoryPaths.take(40))
            }
            context.categoryPaths.size > 20 -> {
                ocrText to context.copy(categoryPaths = context.categoryPaths.take(20))
            }
            context.categoryPaths.size > 10 -> {
                ocrText to context.copy(categoryPaths = context.categoryPaths.take(10))
            }
            context.categoryPaths.isNotEmpty() -> {
                ocrText to context.copy(categoryPaths = emptyList())
            }
            ocrText.length > 800 -> {
                trimOcrText(ocrText, maxChars = 800) to context
            }
            ocrText.length > 500 -> {
                trimOcrText(ocrText, maxChars = 500) to context
            }
            else -> null
        }
    }

    /**
     * Parses a raw JSON text response (optionally wrapped in markdown code fences) into
     * [ExtractedReceiptData]. Used as a fallback when Structured Output is unavailable.
     */
    fun parseJsonFallback(rawText: String): ExtractedReceiptData? {
        val start = rawText.indexOf('{')
        val end = rawText.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val jsonSlice = rawText.substring(start, end + 1)
        return runCatching {
            JSON.decodeFromString<ExtractedReceiptData>(jsonSlice)
        }.getOrNull()
    }
}
