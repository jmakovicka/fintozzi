package dev.jmakovicka.fintozzi.data.csv

import dev.jmakovicka.fintozzi.data.category.CategoryTreeHelper
import dev.jmakovicka.fintozzi.data.format.MoneyFormatter
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.Tag
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import java.io.StringWriter
import java.io.Writer
import java.util.Locale
import kotlin.time.Instant

/**
 * Snapshot of transactions and lookup entities needed to render a CSV export without hitting the
 * database during serialization.
 */
data class CsvExportDataset(
    val topLevelTransactions: List<Transaction>,
    val splitsByParentId: Map<TransactionId, List<Transaction>> = emptyMap(),
    val accountsById: Map<AccountId, Account>,
    val currenciesById: Map<CurrencyId, Currency>,
    val categoriesById: Map<CategoryId, Category> = emptyMap(),
    val payeesById: Map<PayeeId, Payee> = emptyMap(),
    val tagsById: Map<TagId, Tag> = emptyMap(),
    val tagIdsByTransactionId: Map<TransactionId, List<TagId>> = emptyMap(),
)

/**
 * Summary counts returned after completing a CSV export.
 */
data class CsvExportSummary(
    val exportedTransactionsCount: Int,
    val exportedRowsCount: Int,
)

/**
 * Serializes Fintozzi transactions into standard RFC 4180 CSV (`,` delimiter, `"` quoting,
 * `\r\n` line endings, mandatory header row) compatible with [CsvTransactionImportParser].
 *
 * Conventions:
 * - Dates use ISO-8601 `yyyy-MM-dd` and times use `HH:mm:ss` in [TimeZone].
 * - Amounts use a `.` decimal separator at each currency's storage precision with no grouping.
 * - Transfers emit two rows (outgoing `fromAccount` leg and incoming `toAccount` leg) with empty
 *   payee so they match Fintozzi's transfer pairing rules on re-import.
 * - Split transactions expand into their leaf split children (inheriting the parent's timestamp,
 *   status, payee, fallback tags, and fallback note) so account totals are never double-counted.
 */
object CsvTransactionExporter {

    fun exportToString(
        dataset: CsvExportDataset,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
    ): String = StringWriter().use { writer ->
        export(writer = writer, dataset = dataset, timeZone = timeZone)
        writer.toString()
    }

    fun export(
        writer: Writer,
        dataset: CsvExportDataset,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
    ): CsvExportSummary {
        writeRow(writer, CsvTransactionSchema.EXPORT_HEADER)

        var exportedTransactions = 0
        var exportedRows = 0

        for (transaction in dataset.topLevelTransactions) {
            val rowsBefore = exportedRows
            if (transaction.isSplitParent) {
                val splits = dataset.splitsByParentId[transaction.id].orEmpty()
                if (splits.isNotEmpty()) {
                    val parentTagIds = dataset.tagIdsByTransactionId[transaction.id].orEmpty()
                    for (split in splits) {
                        val effectiveNote = split.note?.takeIf { it.isNotBlank() } ?: transaction.note
                        val effectivePayeeId = if (split.toAccountId != null) {
                            null
                        } else {
                            split.payeeId ?: transaction.payeeId
                        }
                        val effectiveTagIds = dataset.tagIdsByTransactionId[split.id]
                            .orEmpty()
                            .ifEmpty { parentTagIds }
                        exportedRows += writeTransactionRows(
                            writer = writer,
                            transaction = split,
                            datetime = transaction.datetime,
                            payeeId = effectivePayeeId,
                            tagIds = effectiveTagIds,
                            note = effectiveNote,
                            status = transaction.status,
                            dataset = dataset,
                            timeZone = timeZone,
                        )
                    }
                } else {
                    exportedRows += writeTransactionRows(
                        writer = writer,
                        transaction = transaction,
                        datetime = transaction.datetime,
                        payeeId = transaction.payeeId,
                        tagIds = dataset.tagIdsByTransactionId[transaction.id].orEmpty(),
                        note = transaction.note,
                        status = transaction.status,
                        dataset = dataset,
                        timeZone = timeZone,
                    )
                }
            } else {
                exportedRows += writeTransactionRows(
                    writer = writer,
                    transaction = transaction,
                    datetime = transaction.datetime,
                    payeeId = transaction.payeeId,
                    tagIds = dataset.tagIdsByTransactionId[transaction.id].orEmpty(),
                    note = transaction.note,
                    status = transaction.status,
                    dataset = dataset,
                    timeZone = timeZone,
                )
            }
            if (exportedRows > rowsBefore) {
                exportedTransactions++
            }
        }

        writer.flush()
        return CsvExportSummary(
            exportedTransactionsCount = exportedTransactions,
            exportedRowsCount = exportedRows,
        )
    }

    private fun writeTransactionRows(
        writer: Writer,
        transaction: Transaction,
        datetime: Instant,
        payeeId: PayeeId?,
        tagIds: List<TagId>,
        note: String?,
        status: TransactionStatus,
        dataset: CsvExportDataset,
        timeZone: TimeZone,
    ): Int {
        val localDateTime = datetime.toLocalDateTime(timeZone)
        val dateText = formatDate(localDateTime.date)
        val timeText = formatTime(localDateTime.time)

        val category = transaction.categoryId?.let { dataset.categoriesById[it] }
        val categoryTitle = category?.title.orEmpty()
        val parentPath = CategoryTreeHelper.formatCategoryPath(
            categoryId = category?.parentId,
            categoriesById = dataset.categoriesById,
            separator = CsvTransactionSchema.CATEGORY_PATH_SEPARATOR,
        ).orEmpty()
        val tagsText = tagIds
            .asSequence()
            .mapNotNull { dataset.tagsById[it]?.title?.trim()?.takeIf { title -> title.isNotEmpty() } }
            .distinct()
            .sortedWith(String.CASE_INSENSITIVE_ORDER)
            .joinToString(CsvTransactionSchema.TAG_SEPARATOR)
        val noteText = note.orEmpty()
        val statusCode = status.code

        val fromAccount = dataset.accountsById[transaction.fromAccountId]
        val toAccountId = transaction.toAccountId

        if (toAccountId != null) {
            var written = 0
            if (fromAccount != null) {
                val fromCurrency = dataset.currenciesById[fromAccount.currencyId]
                val fromCurrencyName = fromCurrency?.name.orEmpty()
                writeRow(
                    writer = writer,
                    fields = listOf(
                        dateText,
                        timeText,
                        fromAccount.title,
                        formatMinorUnits(transaction.fromAmount, fromCurrency),
                        fromCurrencyName,
                        "",
                        "",
                        categoryTitle,
                        parentPath,
                        "",
                        tagsText,
                        noteText,
                        statusCode,
                    ),
                )
                written++
            }
            val toAccount = dataset.accountsById[toAccountId]
            if (toAccount != null) {
                val toCurrency = dataset.currenciesById[toAccount.currencyId]
                val toCurrencyName = toCurrency?.name.orEmpty()
                writeRow(
                    writer = writer,
                    fields = listOf(
                        dateText,
                        timeText,
                        toAccount.title,
                        formatMinorUnits(transaction.toAmount, toCurrency),
                        toCurrencyName,
                        "",
                        "",
                        categoryTitle,
                        parentPath,
                        "",
                        tagsText,
                        noteText,
                        statusCode,
                    ),
                )
                written++
            }
            return written
        }

        if (fromAccount == null) return 0

        val fromCurrency = dataset.currenciesById[fromAccount.currencyId]
        val fromCurrencyName = fromCurrency?.name.orEmpty()
        val originalCurrency = transaction.originalCurrencyId
            ?.takeIf { !transaction.originalFromAmount.isZero }
            ?.let { dataset.currenciesById[it] }
        val originalAmountText = if (originalCurrency != null) {
            formatMinorUnits(transaction.originalFromAmount, originalCurrency)
        } else {
            ""
        }
        val originalCurrencyName = originalCurrency?.name.orEmpty()
        val payeeTitle = payeeId?.let { dataset.payeesById[it]?.title }.orEmpty()

        writeRow(
            writer = writer,
            fields = listOf(
                dateText,
                timeText,
                fromAccount.title,
                formatMinorUnits(transaction.fromAmount, fromCurrency),
                fromCurrencyName,
                originalAmountText,
                originalCurrencyName,
                categoryTitle,
                parentPath,
                payeeTitle,
                tagsText,
                noteText,
                statusCode,
            ),
        )
        return 1
    }

    private fun writeRow(writer: Writer, fields: List<String>) {
        writer.write(CsvWriter.formatRow(fields, CsvTransactionSchema.RFC_4180_CONFIG))
        writer.write(CsvTransactionSchema.CRLF)
    }

    internal fun formatMinorUnits(
        amount: Amount,
        currency: Currency? = null,
    ): String = MoneyFormatter.formatCanonicalDecimal(amount, currency)

    internal fun formatMinorUnits(
        amount: Amount,
        storageDecimals: Int,
    ): String = MoneyFormatter.formatCanonicalDecimal(amount, storageDecimals)

    private fun formatDate(date: LocalDate): String =
        "%04d-%02d-%02d".format(Locale.ROOT, date.year, date.month.ordinal + 1, date.day)

    private fun formatTime(time: LocalTime): String =
        "%02d:%02d:%02d".format(Locale.ROOT, time.hour, time.minute, time.second)
}
