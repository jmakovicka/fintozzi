package dev.jmakovicka.fintozzi.data.repository

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.jmakovicka.fintozzi.data.blotter.BlotterPeriod
import dev.jmakovicka.fintozzi.data.csv.CsvExportDataset
import dev.jmakovicka.fintozzi.data.csv.CsvExportSummary
import dev.jmakovicka.fintozzi.data.csv.CsvTransactionExporter
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.PayeeDao
import dev.jmakovicka.fintozzi.db.dao.ProjectDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import java.io.BufferedWriter
import java.io.IOException
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.io.Writer
import java.nio.charset.StandardCharsets
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock

@Singleton
class CsvExportRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val accountDao: AccountDao,
    private val currencyDao: CurrencyDao,
    private val categoryDao: CategoryDao,
    private val payeeDao: PayeeDao,
    private val projectDao: ProjectDao,
    private val transactionDao: TransactionDao,
) {

    suspend fun exportToUri(
        uri: Uri,
        period: BlotterPeriod?,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
        today: LocalDate = Clock.System.now().toLocalDateTime(timeZone).date,
    ): CsvExportSummary = withContext(Dispatchers.IO) {
        val dataset = loadDataset(period = period, timeZone = timeZone, today = today)
        val outputStream = context.contentResolver.openOutputStream(uri)
            ?: throw IOException("Unable to open destination file for CSV export.")
        outputStream.use { stream ->
            BufferedWriter(OutputStreamWriter(stream, StandardCharsets.UTF_8)).use { writer ->
                CsvTransactionExporter.export(
                    writer = writer,
                    dataset = dataset,
                    timeZone = timeZone,
                )
            }
        }
    }

    suspend fun exportToStream(
        outputStream: OutputStream,
        period: BlotterPeriod?,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
        today: LocalDate = Clock.System.now().toLocalDateTime(timeZone).date,
    ): CsvExportSummary = withContext(Dispatchers.IO) {
        val dataset = loadDataset(period = period, timeZone = timeZone, today = today)
        BufferedWriter(OutputStreamWriter(outputStream, StandardCharsets.UTF_8)).use { writer ->
            CsvTransactionExporter.export(
                writer = writer,
                dataset = dataset,
                timeZone = timeZone,
            )
        }
    }

    suspend fun exportToWriter(
        writer: Writer,
        period: BlotterPeriod?,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
        today: LocalDate = Clock.System.now().toLocalDateTime(timeZone).date,
    ): CsvExportSummary = withContext(Dispatchers.IO) {
        val dataset = loadDataset(period = period, timeZone = timeZone, today = today)
        CsvTransactionExporter.export(
            writer = writer,
            dataset = dataset,
            timeZone = timeZone,
        )
    }

    private suspend fun loadDataset(
        period: BlotterPeriod?,
        timeZone: TimeZone,
        today: LocalDate,
    ): CsvExportDataset {
        val dateRange = period?.toDateRange(today)
        val periodStart = dateRange?.start?.atStartOfDayIn(timeZone)
        val periodEndExclusive = dateRange?.endInclusive
            ?.plus(1, DateTimeUnit.DAY)
            ?.atStartOfDayIn(timeZone)

        val topLevelTransactions = transactionDao.getTopLevelTransactionsForExport(
            periodStart = periodStart,
            periodEndExclusive = periodEndExclusive,
        )

        val splitParentIds = topLevelTransactions
            .asSequence()
            .filter { it.isSplitParent }
            .map { it.id }
            .toList()
        val splitsByParentId: Map<TransactionId, List<Transaction>> = if (splitParentIds.isEmpty()) {
            emptyMap()
        } else {
            splitParentIds
                .chunked(SQLITE_BIND_CHUNK_SIZE)
                .flatMap { chunk -> transactionDao.getSplitsForParents(chunk) }
                .groupBy { it.parentId!! }
        }

        val accountsById = accountDao.getAll().associateBy { it.id }
        val currenciesById = currencyDao.getAll().associateBy { it.id }
        val categoriesById = categoryDao.getAll().associateBy { it.id }
        val payeesById = payeeDao.getAll().associateBy { it.id }
        val projectsById = projectDao.getAll().associateBy { it.id }

        return CsvExportDataset(
            topLevelTransactions = topLevelTransactions,
            splitsByParentId = splitsByParentId,
            accountsById = accountsById,
            currenciesById = currenciesById,
            categoriesById = categoriesById,
            payeesById = payeesById,
            projectsById = projectsById,
        )
    }

    companion object {
        private const val SQLITE_BIND_CHUNK_SIZE = 500
    }
}
