package dev.jmakovicka.fintozzi.data.repository

import dev.jmakovicka.fintozzi.db.dao.TransactionAttributeDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.dao.TransactionTagDao
import dev.jmakovicka.fintozzi.db.entities.SplitTransactionRules
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionAttribute
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.db.entities.TransactionTag
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import kotlin.time.Instant

/**
 * Persists a deep copy of a parent [Transaction] together with its splits, [TransactionTag] rows,
 * and [TransactionAttribute] rows under newly generated IDs.
 *
 * Must be called within an active database transaction.
 */
internal object TransactionCopyHelper {

    suspend fun insertCopiedTransactionWithSplits(
        transactionDao: TransactionDao,
        transactionAttributeDao: TransactionAttributeDao,
        transactionTagDao: TransactionTagDao,
        parent: Transaction,
        originalSplits: List<Transaction>,
        attrsByOriginalTxId: Map<TransactionId, List<TransactionAttribute>>,
        tagsByOriginalTxId: Map<TransactionId, List<TransactionTag>>,
        targetType: TransactionType,
        datetime: Instant,
        updateDatetime: Instant,
        status: TransactionStatus,
        templateName: String? = null,
    ): TransactionId {
        val isSplit = originalSplits.isNotEmpty()
        val copiedParent = parent.copy(
            id = TransactionId(0),
            toAccountId = if (isSplit) null else parent.toAccountId,
            datetime = datetime,
            type = targetType,
            isSplitParent = isSplit,
            templateName = if (
                targetType == TransactionType.TEMPLATE || targetType == TransactionType.SCHEDULED
            ) {
                templateName
            } else {
                null
            },
            recurrence = null,
            notificationOptions = null,
            deleteAfterExpired = false,
            status = status,
            lastRecurrence = null,
            parentId = null,
            updateDatetime = updateDatetime,
        )
        val copiedSplits = originalSplits.map { split ->
            val isTransferIn = SplitTransactionRules.isTransferInSplit(split, parent.fromAccountId)
            split.copy(
                id = TransactionId(0),
                fromAccountId = if (isTransferIn) split.fromAccountId else parent.fromAccountId,
                toAccountId = if (isTransferIn) parent.fromAccountId else split.toAccountId,
                datetime = datetime,
                type = targetType,
                isSplitParent = false,
                templateName = null,
                recurrence = null,
                notificationOptions = null,
                deleteAfterExpired = false,
                status = status,
                lastRecurrence = null,
                payeeId = parent.payeeId,
                parentId = null, // assigned by TransactionDao.upsertTransactionWithSplits
                updateDatetime = updateDatetime,
            )
        }

        val (savedParent, savedSplits) = transactionDao.upsertTransactionWithSplits(
            transaction = copiedParent,
            splits = copiedSplits,
        )

        val copiedAttributes = buildList {
            attrsByOriginalTxId[parent.id].orEmpty().forEach { attr ->
                add(attr.copy(transactionId = savedParent.id))
            }
            savedSplits.forEachIndexed { index, savedSplit ->
                val originalSplit = originalSplits.getOrNull(index) ?: return@forEachIndexed
                attrsByOriginalTxId[originalSplit.id].orEmpty().forEach { attr ->
                    add(attr.copy(transactionId = savedSplit.id))
                }
            }
        }
        if (copiedAttributes.isNotEmpty()) {
            transactionAttributeDao.insertAll(copiedAttributes)
        }

        val copiedTags = buildList {
            tagsByOriginalTxId[parent.id].orEmpty().forEach { tag ->
                add(tag.copy(transactionId = savedParent.id))
            }
            savedSplits.forEachIndexed { index, savedSplit ->
                val originalSplit = originalSplits.getOrNull(index) ?: return@forEachIndexed
                tagsByOriginalTxId[originalSplit.id].orEmpty().forEach { tag ->
                    add(tag.copy(transactionId = savedSplit.id))
                }
            }
        }
        if (copiedTags.isNotEmpty()) {
            transactionTagDao.insertAll(copiedTags)
        }

        return savedParent.id
    }
}
