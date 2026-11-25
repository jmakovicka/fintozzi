package dev.jmakovicka.fintozzi.data.csv

import dev.jmakovicka.fintozzi.data.category.CategoryTreeHelper
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.Project
import dev.jmakovicka.fintozzi.db.entities.ProjectId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import java.io.StringWriter
import java.io.Writer
import java.math.BigDecimal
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
    val projectsById: Map<ProjectId, Project> = emptyMap(),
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
 * - Amounts use a `.` decimal separator at [Currency.MAX_DECIMALS] precision with no grouping.
 * - Transfers emit two rows (outgoing `fromAccount` leg and incoming `toAccount` leg) with empty
 *   payee so they match Fintozzi's transfer pairing rules on re-import.
 * - Split transactions expand into their leaf split children (inheriting the parent's timestamp,
 *   status, payee, and fallback note) so account totals are never double-counted.
 */
object CsvTransactionExporter {

    const val COL_ACCOUNT = "account"

    private const val CATEGORY_PATH_SEPARATOR = ":"
    private const val CRLF = "\r\n"
    private val RFC_4180_CONFIG = CsvConfig()

    val HEADER: List<String> = listOf(
        CsvTransactionImportParser.COL_DATE,
        CsvTransactionImportParser.COL_TIME,
        COL_ACCOUNT,
        CsvTransactionImportParser.COL_AMOUNT,
        CsvTransactionImportParser.COL_CURRENCY,
        CsvTransactionImportParser.COL_ORIGINAL_AMOUNT,
        CsvTransactionImportParser.COL_ORIGINAL_CURRENCY,
        CsvTransactionImportParser.COL_CATEGORY,
        CsvTransactionImportParser.COL_PARENT,
        CsvTransactionImportParser.COL_PAYEE,
        CsvTransactionImportParser.COL_PROJECT,
        CsvTransactionImportParser.COL_NOTE,
        CsvTransactionImportParser.COL_STATUS,
    )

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
        writeRow(writer, HEADER)

        var exportedTransactions = 0
        var exportedRows = 0

        for (transaction in dataset.topLevelTransactions) {
            val rowsBefore = exportedRows
            if (transaction.isSplitParent) {
                val splits = dataset.splitsByParentId[transaction.id].orEmpty()
                if (splits.isNotEmpty()) {
                    for (split in splits) {
                        val effectiveNote = split.note?.takeIf { it.isNotBlank() } ?: transaction.note
                        val effectivePayeeId = if (split.toAccountId != null) {
                            null
                        } else {
                            split.payeeId ?: transaction.payeeId
                        }
                        exportedRows += writeTransactionRows(
                            writer = writer,
                            transaction = split,
                            datetime = transaction.datetime,
                            payeeId = effectivePayeeId,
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
            separator = CATEGORY_PATH_SEPARATOR,
        ).orEmpty()
        val projectTitle = transaction.projectId?.let { dataset.projectsById[it]?.title }.orEmpty()
        val noteText = note.orEmpty()
        val statusCode = status.code

        val fromAccount = dataset.accountsById[transaction.fromAccountId]
        val toAccountId = transaction.toAccountId

        if (toAccountId != null) {
            var written = 0
            if (fromAccount != null) {
                val fromCurrencyName = dataset.currenciesById[fromAccount.currencyId]?.name.orEmpty()
                writeRow(
                    writer = writer,
                    fields = listOf(
                        dateText,
                        timeText,
                        fromAccount.title,
                        formatMinorUnits(transaction.fromAmount),
                        fromCurrencyName,
                        "",
                        "",
                        categoryTitle,
                        parentPath,
                        "",
                        projectTitle,
                        noteText,
                        statusCode,
                    ),
                )
                written++
            }
            val toAccount = dataset.accountsById[toAccountId]
            if (toAccount != null) {
                val toCurrencyName = dataset.currenciesById[toAccount.currencyId]?.name.orEmpty()
                writeRow(
                    writer = writer,
                    fields = listOf(
                        dateText,
                        timeText,
                        toAccount.title,
                        formatMinorUnits(transaction.toAmount),
                        toCurrencyName,
                        "",
                        "",
                        categoryTitle,
                        parentPath,
                        "",
                        projectTitle,
                        noteText,
                        statusCode,
                    ),
                )
                written++
            }
            return written
        }

        if (fromAccount == null) return 0

        val fromCurrencyName = dataset.currenciesById[fromAccount.currencyId]?.name.orEmpty()
        val originalCurrency = transaction.originalCurrencyId
            ?.takeIf { transaction.originalFromAmount != 0L }
            ?.let { dataset.currenciesById[it] }
        val originalAmountText = if (originalCurrency != null) {
            formatMinorUnits(transaction.originalFromAmount)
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
                formatMinorUnits(transaction.fromAmount),
                fromCurrencyName,
                originalAmountText,
                originalCurrencyName,
                categoryTitle,
                parentPath,
                payeeTitle,
                projectTitle,
                noteText,
                statusCode,
            ),
        )
        return 1
    }

    private fun writeRow(writer: Writer, fields: List<String>) {
        writer.write(CsvWriter.formatRow(fields, RFC_4180_CONFIG))
        writer.write(CRLF)
    }

    internal fun formatMinorUnits(minorUnits: Long): String =
        BigDecimal.valueOf(minorUnits, Currency.MAX_DECIMALS).toPlainString()

    private fun formatDate(date: LocalDate): String =
        "%04d-%02d-%02d".format(Locale.ROOT, date.year, date.month.ordinal + 1, date.day)

    private fun formatTime(time: LocalTime): String =
        "%02d:%02d:%02d".format(Locale.ROOT, time.hour, time.minute, time.second)
}
