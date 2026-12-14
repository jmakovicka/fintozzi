package dev.jmakovicka.fintozzi.data.repository

import androidx.room3.immediateTransaction
import androidx.room3.useWriterConnection
import androidx.room3.withReadTransaction
import dev.jmakovicka.fintozzi.data.preferences.ExchangeRateSource
import dev.jmakovicka.fintozzi.data.transaction.ExchangeRateMath
import dev.jmakovicka.fintozzi.db.MainDatabase
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyExchangeRateDao
import dev.jmakovicka.fintozzi.db.dao.RunningBalanceDao
import dev.jmakovicka.fintozzi.db.dao.TransactionAttributeDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.dao.TransactionTagDao
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.AttributeId
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionAttribute
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.db.entities.TransactionTag
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock
import kotlin.time.Instant

data class LoadedSplitForEdit(
    val transaction: Transaction,
    val attributes: Map<AttributeId, String?>,
    val tagIds: Set<TagId> = emptySet(),
)

data class LoadedTransactionForEdit(
    val transaction: Transaction,
    val attributes: Map<AttributeId, String?>,
    val tagIds: Set<TagId> = emptySet(),
    val splits: List<LoadedSplitForEdit>,
)

data class SplitDraftForSave(
    val existingId: TransactionId = TransactionId(0),
    val categoryId: CategoryId? = null,
    /**
     * Source account for this split. When `null`, defaults to the parent transaction's
     * `fromAccountId` (category split or transfer-out split). For a transfer-in split
     * (`other -> parent`), set this to the source account and [toAccountId] to the parent account.
     */
    val fromAccountId: AccountId? = null,
    val toAccountId: AccountId? = null,
    val tagIds: Set<TagId> = emptySet(),
    val note: String? = null,
    val fromAmount: Amount = Amount.ZERO,
    val toAmount: Amount = Amount.ZERO,
    val originalCurrencyId: CurrencyId? = null,
    val originalFromAmount: Amount = Amount.ZERO,
    val attributes: Map<AttributeId, String?> = emptyMap(),
)

data class TransactionDraftForSave(
    val existingId: TransactionId = TransactionId(0),
    val fromAccountId: AccountId,
    val toAccountId: AccountId? = null,
    val categoryId: CategoryId? = null,
    val payeeId: PayeeId? = null,
    val tagIds: Set<TagId> = emptySet(),
    val note: String? = null,
    val fromAmount: Amount = Amount.ZERO,
    val toAmount: Amount = Amount.ZERO,
    val datetime: Instant,
    val type: TransactionType = TransactionType.REGULAR,
    val templateName: String? = null,
    val status: TransactionStatus = TransactionStatus.UNRECONCILED,
    val originalCurrencyId: CurrencyId? = null,
    val originalFromAmount: Amount = Amount.ZERO,
    val attributes: Map<AttributeId, String?> = emptyMap(),
    val splits: List<SplitDraftForSave> = emptyList(),
    val preservedRecurrence: String? = null,
    val preservedNotificationOptions: String? = null,
    val preservedLastRecurrence: Long? = null,
    val deleteAfterExpired: Boolean = false,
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
    private val transactionTagDao: TransactionTagDao,
    private val exchangeRateDao: CurrencyExchangeRateDao,
    private val currencyDao: CurrencyDao,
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
     * with its splits, tags, and transaction attributes.
     */
    suspend fun loadTransactionForEdit(transactionId: TransactionId): LoadedTransactionForEdit? =
        database.withReadTransaction {
            val parent = resolveParentTransaction(transactionId)
                ?: return@withReadTransaction null

            val splits = transactionDao.getSplitsForTransaction(parent.id)
            val allIds = buildList(splits.size + 1) {
                add(parent.id)
                splits.forEach { add(it.id) }
            }
            val attrsByTxId = transactionAttributeDao.getForTransactions(allIds)
                .groupBy { it.transactionId }
                .mapValues { (_, list) -> list.associate { it.attributeId to it.value } }
            val tagsByTxId = transactionTagDao.getByTransactionIds(allIds)
                .groupBy({ it.transactionId }, { it.tagId })
                .mapValues { (_, list) -> list.toSet() }

            LoadedTransactionForEdit(
                transaction = parent,
                attributes = attrsByTxId[parent.id].orEmpty(),
                tagIds = tagsByTxId[parent.id].orEmpty(),
                splits = splits.map { split ->
                    LoadedSplitForEdit(
                        transaction = split,
                        attributes = attrsByTxId[split.id].orEmpty(),
                        tagIds = tagsByTxId[split.id].orEmpty(),
                    )
                },
            )
        }

    suspend fun findLatestExchangeRate(
        fromCurrencyId: CurrencyId,
        toCurrencyId: CurrencyId,
        source: ExchangeRateSource = ExchangeRateSource.EXCHANGE_RATES,
    ): Double? {
        if (fromCurrencyId == toCurrencyId) return 1.0
        return when (source) {
            ExchangeRateSource.EXCHANGE_RATES ->
                findLatestStoredExchangeRate(fromCurrencyId, toCurrencyId)
                    ?: findLatestTransactionExchangeRate(fromCurrencyId, toCurrencyId)
            ExchangeRateSource.HISTORICAL_TRANSACTIONS ->
                findLatestTransactionExchangeRate(fromCurrencyId, toCurrencyId)
                    ?: findLatestStoredExchangeRate(fromCurrencyId, toCurrencyId)
        }
    }

    suspend fun findLatestTransactionExchangeRate(
        fromCurrencyId: CurrencyId,
        toCurrencyId: CurrencyId,
    ): Double? {
        if (fromCurrencyId == toCurrencyId) return 1.0
        val amounts = transactionDao.findLatestHistoricalRateAmounts(
            fromCurrencyId = fromCurrencyId,
            toCurrencyId = toCurrencyId,
        ) ?: return null
        val fromCurrency = currencyDao.getById(fromCurrencyId)
        val toCurrency = currencyDao.getById(toCurrencyId)
        return ExchangeRateMath.calculateRate(
            fromAmount = amounts.fromAmount,
            toAmount = amounts.toAmount,
            fromCurrency = fromCurrency,
            toCurrency = toCurrency,
        )
    }

    private suspend fun findLatestStoredExchangeRate(
        fromCurrencyId: CurrencyId,
        toCurrencyId: CurrencyId,
    ): Double? {
        findDirectOrInverseLatestExchangeRate(fromCurrencyId, toCurrencyId)?.let { return it }
        val homeCurrencyId = currencyDao.getDefaultCurrencyId() ?: return null
        if (homeCurrencyId == fromCurrencyId || homeCurrencyId == toCurrencyId) return null
        val toHome = findDirectOrInverseLatestExchangeRate(fromCurrencyId, homeCurrencyId) ?: return null
        val fromHome = findDirectOrInverseLatestExchangeRate(homeCurrencyId, toCurrencyId) ?: return null
        return (toHome * fromHome).takeIf { it.isFinite() && it > 0.0 }
    }

    private suspend fun findDirectOrInverseLatestExchangeRate(
        fromCurrencyId: CurrencyId,
        toCurrencyId: CurrencyId,
    ): Double? {
        val record = exchangeRateDao.findLatestRateBetween(fromCurrencyId, toCurrencyId) ?: return null
        if (!record.rate.isFinite() || record.rate <= 0.0) return null
        return if (record.fromCurrencyId == fromCurrencyId && record.toCurrencyId == toCurrencyId) {
            record.rate
        } else {
            (1.0 / record.rate).takeIf { it.isFinite() && it > 0.0 }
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
            note = draft.note?.trim()?.takeIf(String::isNotEmpty),
            fromAmount = draft.fromAmount,
            toAmount = if (isSplit) Amount.ZERO else draft.toAmount,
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
            deleteAfterExpired = draft.type == TransactionType.SCHEDULED && draft.deleteAfterExpired,
            status = draft.status,
            lastRecurrence = draft.preservedLastRecurrence,
            payeeId = draft.payeeId,
            parentId = null,
            updateDatetime = now,
            originalCurrencyId = draft.originalCurrencyId,
            originalFromAmount = if (draft.originalCurrencyId != null) draft.originalFromAmount else Amount.ZERO,
        )

        val splitEntities = draft.splits.map { split ->
            val effectiveFromAccountId = split.fromAccountId ?: draft.fromAccountId
            Transaction(
                id = split.existingId,
                fromAccountId = effectiveFromAccountId,
                toAccountId = split.toAccountId,
                categoryId = if (split.toAccountId != null) null else split.categoryId,
                note = split.note?.trim()?.takeIf(String::isNotEmpty),
                fromAmount = split.fromAmount,
                toAmount = if (split.toAccountId != null) split.toAmount else Amount.ZERO,
                datetime = draft.datetime,
                type = draft.type,
                isSplitParent = false,
                status = draft.status,
                payeeId = draft.payeeId,
                parentId = null, // assigned by TransactionDao.upsertSplits
                updateDatetime = now,
                originalCurrencyId = split.originalCurrencyId,
                originalFromAmount = if (split.originalCurrencyId != null) split.originalFromAmount else Amount.ZERO,
            )
        }

        return database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val (savedParent, savedSplits) = transactionDao.upsertTransactionWithSplits(
                    transaction = parentEntity,
                    splits = splitEntities,
                )

                // Replace parent transaction attributes & tags
                transactionAttributeDao.deleteForTransaction(savedParent.id)
                transactionTagDao.deleteByTransactionId(savedParent.id)
                if (!isSplit) {
                    val parentAttrs = draft.attributes.toTransactionAttributes(savedParent.id)
                    if (parentAttrs.isNotEmpty()) {
                        transactionAttributeDao.insertAll(parentAttrs)
                    }
                    if (draft.tagIds.isNotEmpty()) {
                        transactionTagDao.insertAll(
                            draft.tagIds.map { tagId ->
                                TransactionTag(transactionId = savedParent.id, tagId = tagId)
                            },
                        )
                    }
                }

                // Replace attributes & tags for each persisted split
                savedSplits.forEachIndexed { index, savedSplit ->
                    transactionAttributeDao.deleteForTransaction(savedSplit.id)
                    transactionTagDao.deleteByTransactionId(savedSplit.id)
                    val splitDraft = draft.splits.getOrNull(index) ?: return@forEachIndexed
                    if (splitDraft.toAccountId == null) {
                        val splitAttrs = splitDraft.attributes.toTransactionAttributes(savedSplit.id)
                        if (splitAttrs.isNotEmpty()) {
                            transactionAttributeDao.insertAll(splitAttrs)
                        }
                    }
                    if (splitDraft.tagIds.isNotEmpty()) {
                        transactionTagDao.insertAll(
                            splitDraft.tagIds.map { tagId ->
                                TransactionTag(transactionId = savedSplit.id, tagId = tagId)
                            },
                        )
                    }
                }

                savedParent.id
            }
        }
    }

    /**
     * Deletes a transaction (redirecting a split child to its parent, matching Financisto),
     * reverting affected account balances and running balances and removing any splits, tags, and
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
     * [TransactionStatus.UNRECONCILED]. Copies all splits (including split transfers), tags, and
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
     * transfers), tags, and transaction attributes without affecting account balances or running
     * balances.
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
     * splits (including split transfers), tags, and transaction attributes, stamped with [now] and
     * reset to [TransactionStatus.UNRECONCILED], updating affected account balances and running
     * balances atomically.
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
                isZeroAmount = parent.fromAmount.isZero,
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
        val tagsByTxId = transactionTagDao.getByTransactionIds(allOriginalIds)
            .groupBy { it.transactionId }

        return TransactionCopyHelper.insertCopiedTransactionWithSplits(
            transactionDao = transactionDao,
            transactionAttributeDao = transactionAttributeDao,
            transactionTagDao = transactionTagDao,
            parent = parent,
            originalSplits = originalSplits,
            attrsByOriginalTxId = attrsByTxId,
            tagsByOriginalTxId = tagsByTxId,
            targetType = targetType,
            datetime = now,
            updateDatetime = now,
            status = TransactionStatus.UNRECONCILED,
            templateName = templateName,
        )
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
     * deletes every distinct parent transaction together with its splits, tags, and attributes, and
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
                // TransactionAttribute and TransactionTag rows cascade automatically via ON DELETE CASCADE.
                parentIds.chunked(SQLITE_BIND_CHUNK_SIZE).forEach { chunk ->
                    transactionDao.deleteSplitsByParentIds(chunk)
                }
                var deletedCount = 0
                parentIds.chunked(SQLITE_BIND_CHUNK_SIZE).forEach { chunk ->
                    deletedCount += transactionDao.deleteByIds(chunk)
                }

                AccountBalanceRebuildHelper.rebuildAndPersist(
                    accountIds = affectedAccountList,
                    accountDao = accountDao,
                    transactionDao = transactionDao,
                    runningBalanceDao = runningBalanceDao,
                    deleteExistingRunningBalances = false,
                    chunkSize = SQLITE_BIND_CHUNK_SIZE,
                )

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
