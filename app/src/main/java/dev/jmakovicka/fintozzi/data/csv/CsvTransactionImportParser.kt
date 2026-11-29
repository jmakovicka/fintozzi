package dev.jmakovicka.fintozzi.data.csv

import dev.jmakovicka.fintozzi.data.format.MoneyFormatter
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import java.io.Reader
import java.io.StringReader
import java.math.BigDecimal
import java.util.Locale
import kotlin.time.Instant

/**
 * Single parsed CSV transaction row ready for entity resolution and database insertion.
 */
data class ParsedCsvTransaction(
    val rowNumber: Int,
    val datetime: Instant,
    val fromAmount: Amount,
    val originalFromAmount: Amount,
    val originalCurrencyName: String?,
    val categoryPath: List<String>,
    val payeeTitle: String?,
    val tagTitles: List<String> = emptyList(),
    val note: String?,
    val status: TransactionStatus,
)

/**
 * Structured error reasons produced by [CsvTransactionImportParser] so the UI can display clear,
 * localized messages.
 */
sealed interface CsvImportError {
    data object EmptyFile : CsvImportError
    data class MissingRequiredColumns(val columns: List<String>) : CsvImportError
    data class InvalidDate(val rowNumber: Int, val rawValue: String) : CsvImportError
    data class InvalidTime(val rowNumber: Int, val rawValue: String) : CsvImportError
    data class InvalidAmount(val rowNumber: Int, val columnName: String, val rawValue: String) : CsvImportError
    data class CurrencyMismatch(
        val rowNumber: Int,
        val expectedCurrency: String,
        val actualCurrency: String,
    ) : CsvImportError
    data class MissingOriginalCurrency(val rowNumber: Int) : CsvImportError
    data class InvalidStatus(val rowNumber: Int, val rawValue: String) : CsvImportError
    data class AccountNotFound(val accountId: Long) : CsvImportError
}

class CsvImportException(
    val error: CsvImportError,
    message: String = error.toString(),
    cause: Throwable? = null,
) : Exception(message, cause)

/**
 * Parses RFC 4180 CSV files with a mandatory header row into [ParsedCsvTransaction] records.
 *
 * Always uses standard RFC 4180 syntax (`,` delimiter, `"` quoting, UTF-8 BOM stripping) and
 * header-based column lookup (case-insensitive). Unknown columns (including legacy `account` and
 * `location` columns from Financisto exports) are ignored.
 */
object CsvTransactionImportParser {

    private const val NO_PROJECT_SENTINEL = "No project"
    private const val NO_TAG_SENTINEL = "No tag"
    private const val NO_CATEGORY_SENTINEL = "No category"

    fun parse(
        text: String,
        accountCurrencyName: String,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
        accountStorageDecimals: Int = Currency.DEFAULT_DECIMALS,
        originalStorageDecimalsProvider: (String) -> Int = { Currency.DEFAULT_DECIMALS },
    ): List<ParsedCsvTransaction> = StringReader(text).use { reader ->
        parse(
            reader = reader,
            accountCurrencyName = accountCurrencyName,
            timeZone = timeZone,
            accountStorageDecimals = accountStorageDecimals,
            originalStorageDecimalsProvider = originalStorageDecimalsProvider,
        )
    }

    fun parse(
        reader: Reader,
        accountCurrencyName: String,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
        accountStorageDecimals: Int = Currency.DEFAULT_DECIMALS,
        originalStorageDecimalsProvider: (String) -> Int = { Currency.DEFAULT_DECIMALS },
    ): List<ParsedCsvTransaction> {
        var headerIndex: Map<String, Int>? = null
        var rowNumber = 0
        val deltaByBaseInstant = HashMap<Instant, Long>()
        val results = mutableListOf<ParsedCsvTransaction>()

        CsvParser.forEachRow(reader = reader, config = CsvTransactionSchema.RFC_4180_CONFIG) { rawRow ->
            rowNumber++

            val columns = headerIndex
            if (columns == null) {
                val parsedHeader = buildHeaderIndex(rawRow)
                val missing = CsvTransactionSchema.IMPORT_REQUIRED_COLUMNS.filterNot { it in parsedHeader }
                if (missing.isNotEmpty()) {
                    throw CsvImportException(
                        error = CsvImportError.MissingRequiredColumns(missing),
                        message = "Missing required CSV column(s): ${missing.joinToString(", ")}",
                    )
                }
                headerIndex = parsedHeader
                return@forEachRow
            }

            if (rawRow.all { it.isBlank() }) {
                return@forEachRow
            }

            fun cell(columnName: String): String =
                columns[columnName]?.let { idx -> rawRow.getOrNull(idx) }.orEmpty()

            val rawDate = cell(CsvTransactionSchema.COL_DATE).trim()
            val parsedDate = CsvDateTimeParser.parseDate(rawDate)
                ?: throw CsvImportException(
                    error = CsvImportError.InvalidDate(rowNumber = rowNumber, rawValue = rawDate),
                    message = "Row $rowNumber: invalid date '$rawDate'",
                )

            val rawTime = cell(CsvTransactionSchema.COL_TIME).trim()
            val time = when {
                rawTime.isNotEmpty() -> CsvDateTimeParser.parseTime(rawTime)
                    ?: throw CsvImportException(
                        error = CsvImportError.InvalidTime(rowNumber = rowNumber, rawValue = rawTime),
                        message = "Row $rowNumber: invalid time '$rawTime'",
                    )
                parsedDate.embeddedTime != null -> parsedDate.embeddedTime
                else -> LocalTime(hour = 0, minute = 0, second = 0)
            }

            val rawCurrency = cell(CsvTransactionSchema.COL_CURRENCY).trim()
            if (rawCurrency.isNotEmpty() && !rawCurrency.equals(accountCurrencyName, ignoreCase = true)) {
                throw CsvImportException(
                    error = CsvImportError.CurrencyMismatch(
                        rowNumber = rowNumber,
                        expectedCurrency = accountCurrencyName,
                        actualCurrency = rawCurrency,
                    ),
                    message = "Row $rowNumber: currency '$rawCurrency' does not match account currency '$accountCurrencyName'",
                )
            }

            val fromAmount = parseMinorUnits(
                rawValue = cell(CsvTransactionSchema.COL_AMOUNT),
                rowNumber = rowNumber,
                columnName = CsvTransactionSchema.COL_AMOUNT,
                storageDecimals = accountStorageDecimals,
            )

            val rawOriginalCurrency = cell(CsvTransactionSchema.COL_ORIGINAL_CURRENCY).trim()
                .takeIf { it.isNotEmpty() }
            val originalStorageDecimals = rawOriginalCurrency
                ?.let(originalStorageDecimalsProvider)
                ?: Currency.DEFAULT_DECIMALS
            val originalFromAmount = parseMinorUnits(
                rawValue = cell(CsvTransactionSchema.COL_ORIGINAL_AMOUNT),
                rowNumber = rowNumber,
                columnName = CsvTransactionSchema.COL_ORIGINAL_AMOUNT,
                storageDecimals = originalStorageDecimals,
            )
            if (!originalFromAmount.isZero && rawOriginalCurrency == null) {
                throw CsvImportException(
                    error = CsvImportError.MissingOriginalCurrency(rowNumber = rowNumber),
                    message = "Row $rowNumber: original currency is required when original amount is non-zero",
                )
            }

            val categoryPath = parseCategoryPath(
                parentRaw = cell(CsvTransactionSchema.COL_PARENT),
                categoryRaw = cell(CsvTransactionSchema.COL_CATEGORY),
            )
            val payeeTitle = cell(CsvTransactionSchema.COL_PAYEE).trim().takeIf { it.isNotEmpty() }
            val tagTitles = parseTagTitles(
                tagsRaw = cell(CsvTransactionSchema.COL_TAGS),
                legacyProjectRaw = cell(CsvTransactionSchema.LEGACY_COL_PROJECT),
            )
            val note = cell(CsvTransactionSchema.COL_NOTE).takeIf { it.isNotBlank() }?.trim()
            val status = parseStatus(rawValue = cell(CsvTransactionSchema.COL_STATUS), rowNumber = rowNumber)

            val baseInstant = CsvDateTimeParser.toInstant(
                date = parsedDate.date,
                time = time,
                timeZone = timeZone,
                deltaMillis = 0L,
            )
            val deltaMillis = deltaByBaseInstant[baseInstant] ?: 0L
            deltaByBaseInstant[baseInstant] = deltaMillis + 1L
            val datetime = CsvDateTimeParser.toInstant(
                date = parsedDate.date,
                time = time,
                timeZone = timeZone,
                deltaMillis = deltaMillis,
            )

            results.add(
                ParsedCsvTransaction(
                    rowNumber = rowNumber,
                    datetime = datetime,
                    fromAmount = fromAmount,
                    originalFromAmount = if (!originalFromAmount.isZero) originalFromAmount else Amount.ZERO,
                    originalCurrencyName = if (!originalFromAmount.isZero) rawOriginalCurrency else null,
                    categoryPath = categoryPath,
                    payeeTitle = payeeTitle,
                    tagTitles = tagTitles,
                    note = note,
                    status = status,
                ),
            )
        }

        if (headerIndex == null) {
            throw CsvImportException(
                error = CsvImportError.EmptyFile,
                message = "CSV file is empty",
            )
        }

        return results
    }

    private fun buildHeaderIndex(rawHeader: List<String>): Map<String, Int> =
        buildMap(rawHeader.size) {
            rawHeader.forEachIndexed { index, rawName ->
                val normalized = rawName.trim().lowercase(Locale.ROOT)
                if (normalized.isNotEmpty() && normalized !in this) {
                    put(normalized, index)
                }
            }
        }

    private fun parseMinorUnits(
        rawValue: String,
        rowNumber: Int,
        columnName: String,
        storageDecimals: Int,
    ): Amount {
        val trimmed = rawValue.trim()
        if (trimmed.isEmpty()) return Amount.ZERO
        val parsedDecimal = try {
            BigDecimal(trimmed)
        } catch (e: NumberFormatException) {
            throw CsvImportException(
                error = CsvImportError.InvalidAmount(
                    rowNumber = rowNumber,
                    columnName = columnName,
                    rawValue = trimmed,
                ),
                message = "Row $rowNumber: invalid $columnName '$trimmed'",
                cause = e,
            )
        }
        return MoneyFormatter.fromMajorUnits(parsedDecimal, storageDecimals)
            ?: throw CsvImportException(
                error = CsvImportError.InvalidAmount(
                    rowNumber = rowNumber,
                    columnName = columnName,
                    rawValue = trimmed,
                ),
                message = "Row $rowNumber: out-of-range $columnName '$trimmed'",
            )
    }

    private fun parseCategoryPath(parentRaw: String, categoryRaw: String): List<String> {
        val parentSegments = splitCategorySegments(parentRaw)
        val categorySegments = splitCategorySegments(categoryRaw)
        val combined = parentSegments + categorySegments
        if (combined.size == 1 && combined[0].equals(NO_CATEGORY_SENTINEL, ignoreCase = true)) {
            return emptyList()
        }
        return combined
    }

    private fun splitCategorySegments(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        return raw.split(CsvTransactionSchema.CATEGORY_PATH_SEPARATOR)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }

    private fun parseTagTitles(tagsRaw: String, legacyProjectRaw: String): List<String> {
        val seenKeys = HashSet<String>()
        val result = mutableListOf<String>()

        fun addTokens(raw: String, splitOnComma: Boolean) {
            if (raw.isBlank()) return
            val parts = if (splitOnComma) {
                raw.split(';', ',')
            } else {
                raw.split(CsvTransactionSchema.TAG_SEPARATOR)
            }
            for (part in parts) {
                val trimmed = part.trim()
                if (trimmed.isEmpty()) continue
                if (trimmed.equals(NO_PROJECT_SENTINEL, ignoreCase = true)) continue
                if (trimmed.equals(NO_TAG_SENTINEL, ignoreCase = true)) continue
                val key = trimmed.lowercase(Locale.ROOT)
                if (seenKeys.add(key)) {
                    result.add(trimmed)
                }
            }
        }

        addTokens(tagsRaw, splitOnComma = true)
        addTokens(legacyProjectRaw, splitOnComma = false)
        return result
    }

    private fun parseStatus(rawValue: String, rowNumber: Int): TransactionStatus {
        val trimmed = rawValue.trim()
        if (trimmed.isEmpty()) return TransactionStatus.UNRECONCILED

        trimmed.toIntOrNull()?.let { ordinal ->
            return TransactionStatus.entries.getOrNull(ordinal)
                ?: throw CsvImportException(
                    error = CsvImportError.InvalidStatus(rowNumber = rowNumber, rawValue = trimmed),
                    message = "Row $rowNumber: invalid status ordinal '$trimmed'",
                )
        }

        val upper = trimmed.uppercase(Locale.ROOT)
        TransactionStatus.entries.firstOrNull { it.code == upper || it.name == upper }?.let {
            return it
        }

        throw CsvImportException(
            error = CsvImportError.InvalidStatus(rowNumber = rowNumber, rawValue = trimmed),
            message = "Row $rowNumber: invalid status '$trimmed'",
        )
    }
}
