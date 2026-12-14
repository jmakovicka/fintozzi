package dev.jmakovicka.fintozzi.data.repository

import android.content.Context
import android.net.Uri
import androidx.room3.withReadTransaction
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.jmakovicka.fintozzi.data.blotter.BlotterPeriod
import dev.jmakovicka.fintozzi.data.blotter.toNullableInstantBounds
import dev.jmakovicka.fintozzi.data.csv.CsvExportDataset
import dev.jmakovicka.fintozzi.data.csv.CsvExportSummary
import dev.jmakovicka.fintozzi.data.csv.CsvTransactionExporter
import dev.jmakovicka.fintozzi.data.preferences.FiscalYearStart
import dev.jmakovicka.fintozzi.db.MainDatabase
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.PayeeDao
import dev.jmakovicka.fintozzi.db.dao.TagDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.dao.TransactionTagDao
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import java.io.BufferedWriter
import java.io.IOException
import java.io.OutputStreamWriter
import java.io.Writer
import java.nio.charset.StandardCharsets
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock

@Singleton
class CsvExportRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val database: MainDatabase,
    private val accountDao: AccountDao,
    private val currencyDao: CurrencyDao,
    private val categoryDao: CategoryDao,
    private val payeeDao: PayeeDao,
    private val tagDao: TagDao,
    private val transactionTagDao: TransactionTagDao,
    private val transactionDao: TransactionDao,
) {

    suspend fun exportToUri(
        uri: Uri,
        period: BlotterPeriod?,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
        today: LocalDate = Clock.System.now().toLocalDateTime(timeZone).date,
        firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
        fiscalYearStart: FiscalYearStart = FiscalYearStart.DEFAULT,
    ): CsvExportSummary = withContext(Dispatchers.IO) {
        val outputStream = context.contentResolver.openOutputStream(uri)
            ?: throw IOException("Unable to open destination file for CSV export.")
        outputStream.use { stream ->
            BufferedWriter(OutputStreamWriter(stream, StandardCharsets.UTF_8)).use { writer ->
                exportToWriter(
                    writer = writer,
                    period = period,
                    timeZone = timeZone,
                    today = today,
                    firstDayOfWeek = firstDayOfWeek,
                    fiscalYearStart = fiscalYearStart,
                )
            }
        }
    }

    suspend fun exportToWriter(
        writer: Writer,
        period: BlotterPeriod?,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
        today: LocalDate = Clock.System.now().toLocalDateTime(timeZone).date,
        firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
        fiscalYearStart: FiscalYearStart = FiscalYearStart.DEFAULT,
    ): CsvExportSummary = withContext(Dispatchers.IO) {
        val dataset = loadDataset(
            period = period,
            timeZone = timeZone,
            today = today,
            firstDayOfWeek = firstDayOfWeek,
            fiscalYearStart = fiscalYearStart,
        )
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
        firstDayOfWeek: DayOfWeek,
        fiscalYearStart: FiscalYearStart,
    ): CsvExportDataset {
        val (periodStart, periodEndExclusive) = period
            ?.toDateRange(
                today = today,
                firstDayOfWeek = firstDayOfWeek,
                fiscalYearStart = fiscalYearStart,
            )
            .toNullableInstantBounds(timeZone)

        return database.withReadTransaction {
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

            val allTransactionIds = buildList(topLevelTransactions.size + splitsByParentId.values.sumOf { it.size }) {
                topLevelTransactions.forEach { add(it.id) }
                splitsByParentId.values.forEach { splits ->
                    splits.forEach { add(it.id) }
                }
            }
            val tagIdsByTransactionId: Map<TransactionId, List<TagId>> = if (allTransactionIds.isEmpty()) {
                emptyMap()
            } else {
                allTransactionIds
                    .chunked(SQLITE_BIND_CHUNK_SIZE)
                    .flatMap { chunk -> transactionTagDao.getByTransactionIds(chunk) }
                    .groupBy(
                        keySelector = { it.transactionId },
                        valueTransform = { it.tagId },
                    )
            }

            val accountsById = accountDao.getAll().associateBy { it.id }
            val currenciesById = currencyDao.getAll().associateBy { it.id }
            val categoriesById = categoryDao.getAll().associateBy { it.id }
            val payeesById = payeeDao.getAll().associateBy { it.id }
            val tagsById = tagDao.getAll().associateBy { it.id }

            CsvExportDataset(
                topLevelTransactions = topLevelTransactions,
                splitsByParentId = splitsByParentId,
                accountsById = accountsById,
                currenciesById = currenciesById,
                categoriesById = categoriesById,
                payeesById = payeesById,
                tagsById = tagsById,
                tagIdsByTransactionId = tagIdsByTransactionId,
            )
        }
    }

    companion object {
        private const val SQLITE_BIND_CHUNK_SIZE = 500
    }
}
