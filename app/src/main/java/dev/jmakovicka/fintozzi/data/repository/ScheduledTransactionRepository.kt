package dev.jmakovicka.fintozzi.data.repository

import androidx.room3.immediateTransaction
import androidx.room3.useWriterConnection
import dev.jmakovicka.fintozzi.data.blotter.BlotterFormatting
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledExecutionCalculator
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledExecutionMode
import dev.jmakovicka.fintozzi.db.MainDatabase
import dev.jmakovicka.fintozzi.db.dao.BlotterDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.TransactionAttributeDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionAttribute
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import dev.jmakovicka.fintozzi.db.views.BlotterEntry
import kotlinx.datetime.TimeZone
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock
import kotlin.time.Instant

data class ScheduledPostedSummary(
    val isTransfer: Boolean,
    val isSplit: Boolean,
    val fromAccountTitle: String,
    val toAccountTitle: String?,
    val categoryTitle: String?,
    val payeeTitle: String?,
    val note: String?,
    val formattedAmount: String,
)

data class PostedScheduledTransaction(
    val createdTransactionId: TransactionId,
    val scheduledTransactionId: TransactionId,
    val occurrenceDatetime: Instant,
    val isRestored: Boolean,
    val notifyEnabled: Boolean,
    val summary: ScheduledPostedSummary? = null,
)

data class ScheduledExecutionReport(
    val postedTransactions: List<PostedScheduledTransaction>,
    val nextWakeUpInstant: Instant?,
) {
    val restoredCount: Int
        get() = postedTransactions.count { it.isRestored }

    val normalNotifiable: List<PostedScheduledTransaction>
        get() = postedTransactions.filter { !it.isRestored && it.notifyEnabled }

    val restoredNotifiableCount: Int
        get() = postedTransactions.count { it.isRestored && it.notifyEnabled }
}

/**
 * Repository responsible for atomically materializing due [TransactionType.SCHEDULED] occurrences
 * into [TransactionType.REGULAR] transactions (including splits, split transfers, transaction
 * attributes, account totals, and running balances) and advancing `lastRecurrence` idempotently.
 */
@Singleton
class ScheduledTransactionRepository @Inject constructor(
    private val database: MainDatabase,
    private val transactionDao: TransactionDao,
    private val transactionAttributeDao: TransactionAttributeDao,
    private val blotterDao: BlotterDao,
    private val currencyDao: CurrencyDao,
) {
    /**
     * Evaluates all scheduled transactions against [now], posts any due occurrences inside a
     * single `BEGIN IMMEDIATE` SQLite transaction, updates `lastRecurrence` on each processed
     * schedule, and returns a [ScheduledExecutionReport] with summaries for notifiable items and
     * the earliest upcoming wake-up [Instant].
     */
    suspend fun executeDueScheduledTransactions(
        now: Instant = Clock.System.now(),
        mode: ScheduledExecutionMode = ScheduledExecutionMode.NORMAL,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
    ): ScheduledExecutionReport {
        val (rawPosted, nextWakeUp) = database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val scheduledParents = transactionDao.getTopLevelByType(TransactionType.SCHEDULED)
                val plan = ScheduledExecutionCalculator.computePlan(
                    scheduledTransactions = scheduledParents,
                    now = now,
                    mode = mode,
                    timeZone = timeZone,
                )

                if (plan.dueOccurrences.isEmpty() && plan.lastRecurrenceUpdates.isEmpty()) {
                    return@immediateTransaction emptyList<PostedScheduledTransaction>() to plan.nextWakeUpInstant
                }

                val parentsById = scheduledParents.associateBy { it.id }
                val dueParentIds = plan.dueOccurrences
                    .map { it.scheduledTransactionId }
                    .distinct()

                val splitsByParentId: Map<TransactionId, List<Transaction>> = if (dueParentIds.isEmpty()) {
                    emptyMap()
                } else {
                    dueParentIds.chunked(SQLITE_BIND_CHUNK_SIZE)
                        .flatMap { chunk -> transactionDao.getSplitsForParents(chunk) }
                        .groupBy { it.parentId!! }
                }

                val allTemplateIds = buildList {
                    addAll(dueParentIds)
                    splitsByParentId.values.forEach { splits ->
                        splits.forEach { add(it.id) }
                    }
                }
                val attrsByTemplateTxId: Map<TransactionId, List<TransactionAttribute>> =
                    if (allTemplateIds.isEmpty()) {
                        emptyMap()
                    } else {
                        allTemplateIds.chunked(SQLITE_BIND_CHUNK_SIZE)
                            .flatMap { chunk -> transactionAttributeDao.getForTransactions(chunk) }
                            .groupBy { it.transactionId }
                    }

                val createdList = ArrayList<PostedScheduledTransaction>(plan.dueOccurrences.size)

                for (due in plan.dueOccurrences) {
                    val templateParent = parentsById[due.scheduledTransactionId] ?: continue
                    val templateSplits = splitsByParentId[templateParent.id].orEmpty()
                    val isSplit = templateSplits.isNotEmpty()

                    val regularParent = templateParent.copy(
                        id = TransactionId(0),
                        toAccountId = if (isSplit) null else templateParent.toAccountId,
                        datetime = due.occurrenceDatetime,
                        type = TransactionType.REGULAR,
                        isSplitParent = isSplit,
                        templateName = null,
                        recurrence = null,
                        notificationOptions = null,
                        status = due.status,
                        lastRecurrence = null,
                        parentId = null,
                        updateDatetime = now,
                    )
                    val regularSplits = templateSplits.map { split ->
                        split.copy(
                            id = TransactionId(0),
                            fromAccountId = templateParent.fromAccountId,
                            datetime = due.occurrenceDatetime,
                            type = TransactionType.REGULAR,
                            isSplitParent = false,
                            templateName = null,
                            recurrence = null,
                            notificationOptions = null,
                            status = due.status,
                            lastRecurrence = null,
                            payeeId = templateParent.payeeId,
                            parentId = null, // assigned by TransactionDao.upsertTransactionWithSplits
                            updateDatetime = now,
                        )
                    }

                    val (savedParent, savedSplits) = transactionDao.upsertTransactionWithSplits(
                        transaction = regularParent,
                        splits = regularSplits,
                    )

                    val copiedAttributes = buildList {
                        attrsByTemplateTxId[templateParent.id].orEmpty().forEach { attr ->
                            add(attr.copy(transactionId = savedParent.id))
                        }
                        savedSplits.forEachIndexed { index, savedSplit ->
                            val templateSplit = templateSplits.getOrNull(index) ?: return@forEachIndexed
                            attrsByTemplateTxId[templateSplit.id].orEmpty().forEach { attr ->
                                add(attr.copy(transactionId = savedSplit.id))
                            }
                        }
                    }
                    if (copiedAttributes.isNotEmpty()) {
                        transactionAttributeDao.insertAll(copiedAttributes)
                    }

                    createdList.add(
                        PostedScheduledTransaction(
                            createdTransactionId = savedParent.id,
                            scheduledTransactionId = due.scheduledTransactionId,
                            occurrenceDatetime = due.occurrenceDatetime,
                            isRestored = due.isRestored,
                            notifyEnabled = due.notifyEnabled,
                        ),
                    )
                }

                for ((scheduledId, updatedLastRecurrence) in plan.lastRecurrenceUpdates) {
                    transactionDao.updateLastRecurrence(
                        transactionId = scheduledId,
                        lastRecurrence = updatedLastRecurrence,
                        updateDatetime = now,
                    )
                }

                createdList to plan.nextWakeUpInstant
            }
        }

        val normalNotifiableIds = rawPosted
            .filter { !it.isRestored && it.notifyEnabled }
            .map { it.createdTransactionId }

        if (normalNotifiableIds.isEmpty()) {
            return ScheduledExecutionReport(
                postedTransactions = rawPosted,
                nextWakeUpInstant = nextWakeUp,
            )
        }

        val currenciesById = currencyDao.getAll().associateBy { it.id }
        val entriesById = normalNotifiableIds
            .chunked(SQLITE_BIND_CHUNK_SIZE)
            .flatMap { chunk -> blotterDao.getBlotterEntriesByIds(chunk) }
            .associateBy { it.transaction.id }

        val enriched = rawPosted.map { item ->
            if (!item.isRestored && item.notifyEnabled) {
                val entry = entriesById[item.createdTransactionId]
                item.copy(summary = entry?.toPostedSummary(currenciesById))
            } else {
                item
            }
        }

        return ScheduledExecutionReport(
            postedTransactions = enriched,
            nextWakeUpInstant = nextWakeUp,
        )
    }

    private fun BlotterEntry.toPostedSummary(
        currenciesById: Map<CurrencyId, Currency>,
    ): ScheduledPostedSummary {
        val tx = transaction
        val isTransfer = toAccount != null
        val isSplit = tx.isSplitParent && !isTransfer
        val fromCurrency = currenciesById[fromAccount.currencyId]
        val toCurrency = toAccount?.let { currenciesById[it.currencyId] }
        val origCurrency = tx.originalCurrencyId?.let { currenciesById[it] }

        val formattedAmount = if (isTransfer) {
            BlotterFormatting.formatTransferAmount(
                fromAmount = tx.fromAmount,
                fromCurrency = fromCurrency,
                toAmount = tx.toAmount,
                toCurrency = toCurrency,
            )
        } else {
            BlotterFormatting.formatRegularAmount(
                fromAmount = tx.fromAmount,
                fromCurrency = fromCurrency,
                originalFromAmount = tx.originalFromAmount,
                originalCurrency = origCurrency,
            )
        }

        return ScheduledPostedSummary(
            isTransfer = isTransfer,
            isSplit = isSplit,
            fromAccountTitle = fromAccount.title,
            toAccountTitle = toAccount?.title,
            categoryTitle = category?.title,
            payeeTitle = payeeTitle,
            note = tx.note?.takeIf(String::isNotBlank),
            formattedAmount = formattedAmount,
        )
    }

    private companion object {
        const val SQLITE_BIND_CHUNK_SIZE = 500
    }
}
