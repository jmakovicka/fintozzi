package dev.jmakovicka.fintozzi.data.repository

import androidx.room3.immediateTransaction
import androidx.room3.useWriterConnection
import dev.jmakovicka.fintozzi.data.backup.AccountBalanceRebuilder
import dev.jmakovicka.fintozzi.db.MainDatabase
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyExchangeRateDao
import dev.jmakovicka.fintozzi.db.dao.RunningBalanceDao
import dev.jmakovicka.fintozzi.db.dao.TransactionAttributeDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.AttributeId
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.ProjectId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionAttribute
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock
import kotlin.time.Instant

data class LoadedSplitForEdit(
    val transaction: Transaction,
    val attributes: Map<AttributeId, String?>,
)

data class LoadedTransactionForEdit(
    val transaction: Transaction,
    val attributes: Map<AttributeId, String?>,
    val splits: List<LoadedSplitForEdit>,
)

data class SplitDraftForSave(
    val existingId: TransactionId = TransactionId(0),
    val categoryId: CategoryId? = null,
    val toAccountId: AccountId? = null,
    val projectId: ProjectId? = null,
    val note: String? = null,
    val fromAmount: Long = 0L,
    val toAmount: Long = 0L,
    val originalCurrencyId: CurrencyId? = null,
    val originalFromAmount: Long = 0L,
    val attributes: Map<AttributeId, String?> = emptyMap(),
)

data class TransactionDraftForSave(
    val existingId: TransactionId = TransactionId(0),
    val fromAccountId: AccountId,
    val toAccountId: AccountId? = null,
    val categoryId: CategoryId? = null,
    val payeeId: PayeeId? = null,
    val projectId: ProjectId? = null,
    val note: String? = null,
    val fromAmount: Long = 0L,
    val toAmount: Long = 0L,
    val datetime: Instant,
    val type: TransactionType = TransactionType.REGULAR,
    val templateName: String? = null,
    val status: TransactionStatus = TransactionStatus.UNRECONCILED,
    val originalCurrencyId: CurrencyId? = null,
    val originalFromAmount: Long = 0L,
    val attributes: Map<AttributeId, String?> = emptyMap(),
    val splits: List<SplitDraftForSave> = emptyList(),
    val preservedRecurrence: String? = null,
    val preservedNotificationOptions: String? = null,
    val preservedLastRecurrence: Long? = null,
)

data class CreatedFromTemplate(
    val transactionId: TransactionId,
    val isZeroAmount: Boolean,
)

@Singleton
class TransactionRepository @Inject constructor(
    private val database: MainDatabase,
    private val transactionDao: TransactionDao,
    private val transactionAttributeDao: TransactionAttributeDao,
    private val exchangeRateDao: CurrencyExchangeRateDao,
    private val accountDao: AccountDao,
    private val runningBalanceDao: RunningBalanceDao,
) {
    private suspend fun resolveParentTransaction(transactionId: TransactionId): Transaction? {
        val raw = transactionDao.getTransaction(transactionId) ?: return null
        return raw.parentId?.let { parentId ->
            transactionDao.getTransaction(parentId)
        } ?: raw
    }

    /**
     * Loads a transaction (redirecting a split child to its parent, matching Financisto) together
     * with its splits and transaction attributes.
     */
    suspend fun loadTransactionForEdit(transactionId: TransactionId): LoadedTransactionForEdit? {
        val parent = resolveParentTransaction(transactionId) ?: return null

        val splits = transactionDao.getSplitsForTransaction(parent.id)
        val allIds = buildList(splits.size + 1) {
            add(parent.id)
            splits.forEach { add(it.id) }
        }
        val attrsByTxId = transactionAttributeDao.getForTransactions(allIds)
            .groupBy { it.transactionId }
            .mapValues { (_, list) -> list.associate { it.attributeId to it.value } }

        return LoadedTransactionForEdit(
            transaction = parent,
            attributes = attrsByTxId[parent.id].orEmpty(),
            splits = splits.map { split ->
                LoadedSplitForEdit(
                    transaction = split,
                    attributes = attrsByTxId[split.id].orEmpty(),
                )
            },
        )
    }

    suspend fun findLatestExchangeRate(
        fromCurrencyId: CurrencyId,
        toCurrencyId: CurrencyId,
    ): Double? {
        if (fromCurrencyId == toCurrencyId) return 1.0
        val record = exchangeRateDao.findLatestRateBetween(fromCurrencyId, toCurrencyId) ?: return null
        if (!record.rate.isFinite() || record.rate <= 0.0) return null
        return if (record.fromCurrencyId == fromCurrencyId && record.toCurrencyId == toCurrencyId) {
            record.rate
        } else {
            1.0 / record.rate
        }
    }

    suspend fun saveTransaction(
        draft: TransactionDraftForSave,
        now: Instant = Clock.System.now(),
    ): TransactionId {
        val isSplit = draft.splits.isNotEmpty()
        val parentEntity = Transaction(
            id = draft.existingId,
            fromAccountId = draft.fromAccountId,
            toAccountId = if (isSplit) null else draft.toAccountId,
            categoryId = if (isSplit) null else draft.categoryId,
            projectId = if (isSplit) null else draft.projectId,
            note = draft.note?.trim()?.takeIf(String::isNotEmpty),
            fromAmount = draft.fromAmount,
            toAmount = if (isSplit) 0L else draft.toAmount,
            datetime = draft.datetime,
            type = draft.type,
            isSplitParent = isSplit,
            templateName = if (draft.type == TransactionType.TEMPLATE || draft.type == TransactionType.SCHEDULED) {
                draft.templateName?.trim()?.takeIf(String::isNotEmpty)
            } else {
                null
            },
            recurrence = draft.preservedRecurrence,
            notificationOptions = draft.preservedNotificationOptions,
            status = draft.status,
            lastRecurrence = draft.preservedLastRecurrence,
            payeeId = draft.payeeId,
            parentId = null,
            updateDatetime = now,
            originalCurrencyId = draft.originalCurrencyId,
            originalFromAmount = if (draft.originalCurrencyId != null) draft.originalFromAmount else 0L,
        )

        val splitEntities = draft.splits.map { split ->
            Transaction(
                id = split.existingId,
                fromAccountId = draft.fromAccountId,
                toAccountId = split.toAccountId,
                categoryId = if (split.toAccountId != null) null else split.categoryId,
                projectId = split.projectId,
                note = split.note?.trim()?.takeIf(String::isNotEmpty),
                fromAmount = split.fromAmount,
                toAmount = if (split.toAccountId != null) split.toAmount else 0L,
                datetime = draft.datetime,
                type = draft.type,
                isSplitParent = false,
                status = draft.status,
                payeeId = draft.payeeId,
                parentId = null, // assigned by TransactionDao.upsertSplits
                updateDatetime = now,
                originalCurrencyId = split.originalCurrencyId,
                originalFromAmount = if (split.originalCurrencyId != null) split.originalFromAmount else 0L,
            )
        }

        return database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val (savedParent, savedSplits) = transactionDao.upsertTransactionWithSplits(
                    transaction = parentEntity,
                    splits = splitEntities,
                )

                // Replace parent transaction attributes
                transactionAttributeDao.deleteForTransaction(savedParent.id)
                if (!isSplit) {
                    val parentAttrs = draft.attributes.toTransactionAttributes(savedParent.id)
                    if (parentAttrs.isNotEmpty()) {
                        transactionAttributeDao.insertAll(parentAttrs)
                    }
                }

                // Replace attributes for each persisted split
                savedSplits.forEachIndexed { index, savedSplit ->
                    transactionAttributeDao.deleteForTransaction(savedSplit.id)
                    val splitDraft = draft.splits.getOrNull(index) ?: return@forEachIndexed
                    if (splitDraft.toAccountId == null) {
                        val splitAttrs = splitDraft.attributes.toTransactionAttributes(savedSplit.id)
                        if (splitAttrs.isNotEmpty()) {
                            transactionAttributeDao.insertAll(splitAttrs)
                        }
                    }
                }

                savedParent.id
            }
        }
    }

    /**
     * Deletes a transaction (redirecting a split child to its parent, matching Financisto),
     * reverting affected account balances and running balances and removing any splits and
     * transaction attributes atomically.
     */
    suspend fun deleteTransaction(transactionId: TransactionId): Boolean =
        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val target = resolveParentTransaction(transactionId) ?: return@immediateTransaction false
                transactionDao.deleteTransaction(target) > 0
            }
        }

    /**
     * Duplicates a transaction (redirecting a split child to its parent, matching Financisto)
     * as a new [TransactionType.REGULAR] transaction stamped with [now] and reset to
     * [TransactionStatus.UNRECONCILED]. Copies all splits (including split transfers) and
     * transaction attributes for both parent and splits, and updates affected account balances
     * and running balances atomically.
     *
     * @return the newly created parent [TransactionId], or `null` if [transactionId] does not exist.
     */
    suspend fun duplicateTransaction(
        transactionId: TransactionId,
        now: Instant = Clock.System.now(),
    ): TransactionId? = copyTransaction(
        transactionId = transactionId,
        targetType = TransactionType.REGULAR,
        templateName = null,
        now = now,
    )

    /**
     * Saves a copy of [transactionId] (redirecting a split child to its parent) as a new
     * [TransactionType.TEMPLATE] named [templateName], preserving all splits (including split
     * transfers) and transaction attributes without affecting account balances or running balances.
     *
     * @return the newly created template [TransactionId], or `null` if [transactionId] does not exist.
     */
    suspend fun saveAsTemplate(
        transactionId: TransactionId,
        templateName: String?,
        now: Instant = Clock.System.now(),
    ): TransactionId? = copyTransaction(
        transactionId = transactionId,
        targetType = TransactionType.TEMPLATE,
        templateName = templateName?.trim()?.takeIf(String::isNotEmpty),
        now = now,
    )

    /**
     * Creates a new [TransactionType.REGULAR] transaction from template [templateId], copying all
     * splits (including split transfers) and transaction attributes, stamped with [now] and reset
     * to [TransactionStatus.UNRECONCILED], updating affected account balances and running balances
     * atomically.
     *
     * @return [CreatedFromTemplate] containing the new transaction ID and whether the template has
     * a zero amount (indicating the caller should open the editor, matching Financisto), or `null`
     * if [templateId] does not exist.
     */
    suspend fun createTransactionFromTemplate(
        templateId: TransactionId,
        now: Instant = Clock.System.now(),
    ): CreatedFromTemplate? = database.useWriterConnection { transactor ->
        transactor.immediateTransaction {
            val parent = resolveParentTransaction(templateId) ?: return@immediateTransaction null
            val createdId = copyTransactionInternal(
                parent = parent,
                targetType = TransactionType.REGULAR,
                templateName = null,
                now = now,
            )
            CreatedFromTemplate(
                transactionId = createdId,
                isZeroAmount = parent.fromAmount == 0L,
            )
        }
    }

    private suspend fun copyTransaction(
        transactionId: TransactionId,
        targetType: TransactionType,
        templateName: String?,
        now: Instant,
    ): TransactionId? = database.useWriterConnection { transactor ->
        transactor.immediateTransaction {
            val parent = resolveParentTransaction(transactionId) ?: return@immediateTransaction null
            copyTransactionInternal(
                parent = parent,
                targetType = targetType,
                templateName = templateName,
                now = now,
            )
        }
    }

    private suspend fun copyTransactionInternal(
        parent: Transaction,
        targetType: TransactionType,
        templateName: String?,
        now: Instant,
    ): TransactionId {
        val originalSplits = transactionDao.getSplitsForTransaction(parent.id)
        val allOriginalIds = buildList(originalSplits.size + 1) {
            add(parent.id)
            originalSplits.forEach { add(it.id) }
        }
        val attrsByTxId = transactionAttributeDao.getForTransactions(allOriginalIds)
            .groupBy { it.transactionId }

        val isSplit = originalSplits.isNotEmpty()
        val copiedParent = parent.copy(
            id = TransactionId(0),
            toAccountId = if (isSplit) null else parent.toAccountId,
            datetime = now,
            type = targetType,
            isSplitParent = isSplit,
            templateName = if (targetType == TransactionType.TEMPLATE || targetType == TransactionType.SCHEDULED) {
                templateName
            } else {
                null
            },
            recurrence = null,
            notificationOptions = null,
            status = TransactionStatus.UNRECONCILED,
            lastRecurrence = null,
            parentId = null,
            updateDatetime = now,
        )
        val copiedSplits = originalSplits.map { split ->
            split.copy(
                id = TransactionId(0),
                fromAccountId = parent.fromAccountId,
                datetime = now,
                type = targetType,
                isSplitParent = false,
                templateName = null,
                recurrence = null,
                notificationOptions = null,
                status = TransactionStatus.UNRECONCILED,
                lastRecurrence = null,
                payeeId = parent.payeeId,
                parentId = null, // assigned by TransactionDao.upsertSplits
                updateDatetime = now,
            )
        }

        val (savedParent, savedSplits) = transactionDao.upsertTransactionWithSplits(
            transaction = copiedParent,
            splits = copiedSplits,
        )

        val copiedAttributes = buildList {
            attrsByTxId[parent.id].orEmpty().forEach { attr ->
                add(attr.copy(transactionId = savedParent.id))
            }
            savedSplits.forEachIndexed { index, savedSplit ->
                val originalSplit = originalSplits.getOrNull(index) ?: return@forEachIndexed
                attrsByTxId[originalSplit.id].orEmpty().forEach { attr ->
                    add(attr.copy(transactionId = savedSplit.id))
                }
            }
        }
        if (copiedAttributes.isNotEmpty()) {
            transactionAttributeDao.insertAll(copiedAttributes)
        }

        return savedParent.id
    }

    /**
     * Updates the status (e.g. [TransactionStatus.CLEARED] or [TransactionStatus.RECONCILED]) of
     * a transaction and any of its splits, redirecting a split child to its parent transaction.
     */
    suspend fun updateTransactionStatus(
        transactionId: TransactionId,
        status: TransactionStatus,
        now: Instant = Clock.System.now(),
    ): Boolean = database.useWriterConnection { transactor ->
        transactor.immediateTransaction {
            val raw = transactionDao.getTransaction(transactionId) ?: return@immediateTransaction false
            val targetId = raw.parentId ?: raw.id
            transactionDao.updateStatusWithSplits(
                transactionId = targetId,
                status = status,
                updateDatetime = now,
            ) > 0
        }
    }

    /**
     * Resolves [transactionIds] (redirecting split children to their parent transactions) and
     * updates the status of every distinct parent transaction and its splits atomically.
     *
     * @return the number of distinct parent transactions updated.
     */
    suspend fun massUpdateTransactionStatus(
        transactionIds: Collection<TransactionId>,
        status: TransactionStatus,
        now: Instant = Clock.System.now(),
    ): Int {
        if (transactionIds.isEmpty()) return 0
        val distinctInput = transactionIds.distinct()
        return database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val parentIds = resolveDistinctParentIds(distinctInput)
                if (parentIds.isEmpty()) return@immediateTransaction 0
                parentIds.chunked(SQLITE_BIND_CHUNK_SIZE).forEach { chunk ->
                    transactionDao.updateStatusWithSplitsBatch(
                        parentIds = chunk,
                        status = status,
                        updateDatetime = now,
                    )
                }
                parentIds.size
            }
        }
    }

    /**
     * Resolves [transactionIds] (redirecting split children to their parent transactions),
     * deletes every distinct parent transaction together with its splits and attributes, and
     * rebuilds [dev.jmakovicka.fintozzi.db.entities.RunningBalance] rows and account totals for
     * all affected accounts atomically in O(N log N) time.
     *
     * @return the number of distinct parent transactions deleted.
     */
    suspend fun massDeleteTransactions(
        transactionIds: Collection<TransactionId>,
    ): Int {
        if (transactionIds.isEmpty()) return 0
        val distinctInput = transactionIds.distinct()
        return database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val parentIds = resolveDistinctParentIds(distinctInput)
                if (parentIds.isEmpty()) return@immediateTransaction 0

                val affectedAccountIds = LinkedHashSet<AccountId>()
                parentIds.chunked(SQLITE_BIND_CHUNK_SIZE).forEach { chunk ->
                    transactionDao.getAffectedAccountPairsForParents(chunk).forEach { pair ->
                        affectedAccountIds.add(pair.fromAccountId)
                        pair.toAccountId?.let(affectedAccountIds::add)
                    }
                }

                val affectedAccountList = affectedAccountIds.toList()
                // Clear RunningBalance for affected accounts first to satisfy RunningBalance.transactionId RESTRICT FK.
                affectedAccountList.chunked(SQLITE_BIND_CHUNK_SIZE).forEach { chunk ->
                    runningBalanceDao.deleteForAccounts(chunk)
                }

                // Delete split children before parent transactions to satisfy Transaction.parentId RESTRICT FK.
                // TransactionAttribute rows cascade automatically via ON DELETE CASCADE.
                parentIds.chunked(SQLITE_BIND_CHUNK_SIZE).forEach { chunk ->
                    transactionDao.deleteSplitsByParentIds(chunk)
                }
                var deletedCount = 0
                parentIds.chunked(SQLITE_BIND_CHUNK_SIZE).forEach { chunk ->
                    deletedCount += transactionDao.deleteByIds(chunk)
                }

                if (affectedAccountList.isNotEmpty()) {
                    val affectedAccounts = affectedAccountList
                        .chunked(SQLITE_BIND_CHUNK_SIZE)
                        .flatMap { chunk -> accountDao.getByIds(chunk) }
                    val remainingTransactions = LinkedHashMap<TransactionId, Transaction>()
                    affectedAccountList.chunked(SQLITE_BIND_CHUNK_SIZE).forEach { chunk ->
                        transactionDao.getRegularTransactionsForAccounts(chunk).forEach { tx ->
                            remainingTransactions[tx.id] = tx
                        }
                    }

                    val rebuilt = AccountBalanceRebuilder.rebuild(
                        accounts = affectedAccounts,
                        transactions = remainingTransactions.values.toList(),
                    )
                    rebuilt.runningBalances.chunked(SQLITE_BIND_CHUNK_SIZE).forEach { chunk ->
                        runningBalanceDao.insertList(chunk)
                    }
                    rebuilt.accounts.forEach { account ->
                        accountDao.updateBalanceSummary(
                            accountId = account.id,
                            totalAmount = account.totalAmount,
                            lastTransactionDatetime = account.lastTransactionDatetime,
                        )
                    }
                }

                deletedCount
            }
        }
    }

    private suspend fun resolveDistinctParentIds(
        inputIds: List<TransactionId>,
    ): List<TransactionId> {
        val resolved = LinkedHashSet<TransactionId>(inputIds.size)
        inputIds.chunked(SQLITE_BIND_CHUNK_SIZE).forEach { chunk ->
            resolved.addAll(transactionDao.resolveParentIds(chunk))
        }
        return resolved.toList()
    }

    private companion object {
        const val SQLITE_BIND_CHUNK_SIZE = 500
    }
}

private fun Map<AttributeId, String?>.toTransactionAttributes(
    transactionId: TransactionId,
): List<TransactionAttribute> = entries.mapNotNull { (attributeId, rawValue) ->
    val value = rawValue?.trim()
    if (value.isNullOrEmpty()) {
        null
    } else {
        TransactionAttribute(
            transactionId = transactionId,
            attributeId = attributeId,
            value = value,
        )
    }
}
