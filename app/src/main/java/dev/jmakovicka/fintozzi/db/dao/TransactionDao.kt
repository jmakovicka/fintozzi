package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Transaction as RoomTransaction
import androidx.room3.Update
import androidx.room3.Upsert
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.SplitTransactionRules
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import dev.jmakovicka.fintozzi.db.entities.sumOfAmount
import kotlin.time.Instant

data class TransactionAccountPair(
    val fromAccountId: AccountId,
    val toAccountId: AccountId?,
)

/**
 * Minor-unit amounts from the most recent historical transaction linking two currencies,
 * already oriented so [fromAmount] is denominated in `fromCurrencyId` and [toAmount] in `toCurrencyId`.
 */
data class HistoricalTransactionRateAmounts(
    val fromAmount: Amount,
    val toAmount: Amount,
)


@Dao
abstract class TransactionDao : TransactionSummaryDao() {
    @Insert
    protected abstract suspend fun insert(transaction: Transaction): Long

    /**
     * Bulk-inserts raw [Transaction] rows without updating running balances or account totals.
     * Callers MUST rebuild affected account summaries via
     * [dev.jmakovicka.fintozzi.data.backup.AccountBalanceRebuilder] within the same database
     * transaction.
     */
    @Insert
    internal abstract suspend fun insertRawBatch(transactions: List<Transaction>): List<Long>

    /**
     * Bulk-updates raw [Transaction] rows without updating running balances or account totals.
     * Callers MUST rebuild affected account summaries via
     * [dev.jmakovicka.fintozzi.data.backup.AccountBalanceRebuilder] within the same database
     * transaction.
     */
    @Update
    internal abstract suspend fun updateRawBatch(transactions: List<Transaction>): Int

    @Upsert
    protected abstract suspend fun upsert(transaction: Transaction): Long

    @Delete
    protected abstract suspend fun delete(transaction: Transaction)

    private fun checkSplits(transaction: Transaction, splits: List<Transaction>) {
        // Do not check the splits if there are none.
        if (splits.isEmpty()) {
            return
        }

        // A parent transaction for a split cannot have a destination account.
        require(transaction.toAccountId == null) {
            "Parent transaction for splits cannot have a toAccountId"
        }

        // Each split must belong to the parent's account on exactly one side:
        // - category split: fromAccountId == parent.fromAccountId, toAccountId == null
        // - transfer-out split: fromAccountId == parent.fromAccountId, toAccountId != parent.fromAccountId
        // - transfer-in split: toAccountId == parent.fromAccountId, fromAccountId != parent.fromAccountId
        val mismatchedSplit = splits.find {
            !SplitTransactionRules.isValidSplitAccounts(it, transaction.fromAccountId)
        }
        require(mismatchedSplit == null) {
            "Split with fromAccountId=${mismatchedSplit?.fromAccountId}, toAccountId=${mismatchedSplit?.toAccountId} " +
                "is not valid for parent transaction's fromAccountId (${transaction.fromAccountId})."
        }

        // All splits must have the same 'datetime' as the parent transaction.
        val mismatchedSplitDatetime = splits.find { it.datetime != transaction.datetime }
        require(mismatchedSplitDatetime == null) {
            "Split with datetime (${mismatchedSplitDatetime?.datetime}) does not match parent transaction's datetime (${transaction.datetime})."
        }

        // The sum of split contributions to the parent's account must equal the parent transaction's amount.
        val parentAccountTotal = splits.sumOfAmount {
            SplitTransactionRules.parentAccountAmount(it, transaction.fromAccountId)
        }
        require(parentAccountTotal == transaction.fromAmount) {
            "Total of split amounts ($parentAccountTotal) does not match parent transaction amount (${transaction.fromAmount})."
        }
    }

    private suspend fun upsertSplits(
        parentId: TransactionId,
        parentType: TransactionType,
        oldParentFromAccountId: AccountId?,
        newParentFromAccountId: AccountId,
        newSplits: List<Transaction>,
    ): List<Transaction> {
        val oldSplits = getSplitsForTransaction(parentId)

        // Delete old splits that are no longer present
        val oldSplitsToDelete = oldSplits.filter { old -> newSplits.none { new -> new.id == old.id } }
        for (splitToDelete in oldSplitsToDelete) {
            updateAccountBalance(
                oldTransaction = splitToDelete,
                newTransaction = null,
                oldParentFromAccountId = oldParentFromAccountId,
                newParentFromAccountId = null,
            )
            delete(splitToDelete)
        }

        // Upsert the new/updated splits
        val persistedSplits = ArrayList<Transaction>(newSplits.size)
        for (splitToUpsert in newSplits) {
            val splitWithParent = splitToUpsert.copy(parentId = parentId, type = parentType)
            val oldSplit = oldSplits.find { it.id == splitWithParent.id }

            val newId = TransactionId(upsert(splitWithParent))
            val newSplit = if (splitWithParent.id == TransactionId(0)) splitWithParent.copy(id = newId) else splitWithParent

            updateAccountBalance(
                oldTransaction = oldSplit,
                newTransaction = newSplit,
                oldParentFromAccountId = oldParentFromAccountId,
                newParentFromAccountId = newParentFromAccountId,
            )
            persistedSplits.add(newSplit)
        }
        return persistedSplits
    }

    @RoomTransaction
    open suspend fun deleteTransaction(transaction: Transaction): Int {
        val oldTransaction = getTransaction(transaction.id) ?: return 0
        require(oldTransaction.parentId == null) {
            "Cannot delete split child ${oldTransaction.id} directly; " +
                "delete or update its parent ${oldTransaction.parentId} instead."
        }
        updateAccountBalance(oldTransaction, null)
        upsertSplits(
            parentId = transaction.id,
            parentType = oldTransaction.type,
            oldParentFromAccountId = oldTransaction.fromAccountId,
            newParentFromAccountId = oldTransaction.fromAccountId,
            newSplits = emptyList(),
        )
        delete(oldTransaction)
        return 1
    }

    @RoomTransaction
    open suspend fun insertTransaction(
        transaction: Transaction,
        splits: List<Transaction> = emptyList()
    ): Transaction {
        require(transaction.parentId == null) {
            "Cannot insert split child directly; pass splits to insertTransaction on the parent transaction."
        }
        checkSplits(transaction, splits)

        val transactionToInsert = transaction.copy(isSplitParent = splits.isNotEmpty())
        val parentId = TransactionId(insert(transactionToInsert))
        updateAccountBalance(null, transactionToInsert.copy(id = parentId))

        upsertSplits(
            parentId = parentId,
            parentType = transactionToInsert.type,
            oldParentFromAccountId = null,
            newParentFromAccountId = transactionToInsert.fromAccountId,
            newSplits = splits,
        )
        return transactionToInsert.copy(id = parentId)
    }

    @RoomTransaction
    open suspend fun upsertTransaction(
        transaction: Transaction,
        splits: List<Transaction> = emptyList()
    ): Transaction = upsertTransactionWithSplits(transaction, splits).first

    @RoomTransaction
    open suspend fun upsertTransactionWithSplits(
        transaction: Transaction,
        splits: List<Transaction> = emptyList()
    ): Pair<Transaction, List<Transaction>> {
        require(transaction.parentId == null) {
            "Cannot upsert split child directly; pass splits to upsertTransactionWithSplits on the parent transaction."
        }
        checkSplits(transaction, splits)

        val oldTransaction = if (transaction.id != TransactionId(0)) getTransaction(transaction.id) else null
        require(oldTransaction?.parentId == null) {
            "Cannot overwrite split child ${oldTransaction?.id} directly; " +
                "update its parent ${oldTransaction?.parentId} instead."
        }
        val newTransaction = transaction.copy(isSplitParent = splits.isNotEmpty())
        val newId = TransactionId(upsert(newTransaction))
        val finalTransaction = if (transaction.id == TransactionId(0)) transaction.copy(
            id = newId,
            isSplitParent = splits.isNotEmpty()
        ) else transaction.copy(isSplitParent = splits.isNotEmpty())
        updateAccountBalance(oldTransaction, finalTransaction)
        val persistedSplits = upsertSplits(
            parentId = finalTransaction.id,
            parentType = finalTransaction.type,
            oldParentFromAccountId = oldTransaction?.fromAccountId,
            newParentFromAccountId = finalTransaction.fromAccountId,
            newSplits = splits,
        )
        return finalTransaction to persistedSplits
    }

    private suspend fun updateAccountBalance(
        oldTransaction: Transaction?,
        newTransaction: Transaction?,
        oldParentFromAccountId: AccountId? = null,
        newParentFromAccountId: AccountId? = null,
    ) {
        // DELETE & UPDATE
        oldTransaction?.let { onTransactionDeleted(it, oldParentFromAccountId) }
        // CREATE & UPDATE
        newTransaction?.let { onTransactionCreated(it, newParentFromAccountId) }
    }

    @Query("SELECT * FROM `Transaction` WHERE id = :transactionId")
    abstract suspend fun getTransaction(transactionId: TransactionId): Transaction?

    @Query("SELECT * FROM `Transaction` WHERE id IN (:transactionIds)")
    abstract suspend fun getByIds(transactionIds: List<TransactionId>): List<Transaction>

    @Query("SELECT * FROM `Transaction` WHERE parentId = :transactionId ORDER BY id ASC")
    abstract suspend fun getSplitsForTransaction(transactionId: TransactionId): List<Transaction>

    @Query("SELECT * FROM `Transaction`")
    abstract suspend fun getAll(): List<Transaction>

    @Query(
        """
        UPDATE `Transaction`
        SET
            status = :status,
            updateDatetime = :updateDatetime
        WHERE id = :transactionId OR parentId = :transactionId
        """
    )
    abstract suspend fun updateStatusWithSplits(
        transactionId: TransactionId,
        status: TransactionStatus,
        updateDatetime: Instant,
    ): Int

    @Query("SELECT DISTINCT COALESCE(parentId, id) FROM `Transaction` WHERE id IN (:transactionIds)")
    abstract suspend fun resolveParentIds(
        transactionIds: List<TransactionId>,
    ): List<TransactionId>

    @Query(
        """
        UPDATE `Transaction`
        SET
            status = :status,
            updateDatetime = :updateDatetime
        WHERE id IN (:parentIds) OR parentId IN (:parentIds)
        """
    )
    abstract suspend fun updateStatusWithSplitsBatch(
        parentIds: List<TransactionId>,
        status: TransactionStatus,
        updateDatetime: Instant,
    ): Int

    @Query(
        """
        SELECT fromAccountId, toAccountId
        FROM `Transaction`
        WHERE id IN (:parentIds) OR parentId IN (:parentIds)
        """
    )
    abstract suspend fun getAffectedAccountPairsForParents(
        parentIds: List<TransactionId>,
    ): List<TransactionAccountPair>

    /**
     * Bulk-deletes split child rows without updating running balances or account totals.
     * Callers MUST rebuild affected account summaries via
     * [dev.jmakovicka.fintozzi.data.backup.AccountBalanceRebuilder] within the same database
     * transaction (unless only non-REGULAR rows are deleted).
     */
    @Query("DELETE FROM `Transaction` WHERE parentId IN (:parentIds)")
    internal abstract suspend fun deleteSplitsByParentIds(parentIds: List<TransactionId>): Int

    /**
     * Bulk-deletes raw [Transaction] rows without updating running balances or account totals.
     * Callers MUST rebuild affected account summaries via
     * [dev.jmakovicka.fintozzi.data.backup.AccountBalanceRebuilder] within the same database
     * transaction (unless only non-REGULAR rows are deleted).
     */
    @Query("DELETE FROM `Transaction` WHERE id IN (:parentIds)")
    internal abstract suspend fun deleteByIds(parentIds: List<TransactionId>): Int

    @Query(
        """
        SELECT * FROM `Transaction`
        WHERE type = :type AND (fromAccountId IN (:accountIds) OR toAccountId IN (:accountIds))
        """
    )
    abstract suspend fun getRegularTransactionsForAccounts(
        accountIds: List<AccountId>,
        type: TransactionType = TransactionType.REGULAR,
    ): List<Transaction>

    @Query(
        """
        SELECT * FROM `Transaction`
        WHERE type = :type
          AND fromAccountId IN (:accountIds)
          AND toAccountId IS NULL
          AND isSplitParent = 0
          AND parentId IS NULL
          AND payeeId IS NULL
          AND originalCurrencyId IS NULL
          AND originalFromAmount = 0
          AND fromAmount != 0
        """
    )
    abstract suspend fun getTransferPairingCandidates(
        accountIds: List<AccountId>,
        type: TransactionType = TransactionType.REGULAR,
    ): List<Transaction>

    @Query(
        """
        SELECT * FROM `Transaction`
        WHERE type = :type
          AND parentId IS NULL
          AND (:periodStart IS NULL OR datetime >= :periodStart)
          AND (:periodEndExclusive IS NULL OR datetime < :periodEndExclusive)
        ORDER BY datetime DESC, id DESC
        """
    )
    abstract suspend fun getTopLevelTransactionsForExport(
        periodStart: Instant?,
        periodEndExclusive: Instant?,
        type: TransactionType = TransactionType.REGULAR,
    ): List<Transaction>

    @Query(
        """
        SELECT * FROM `Transaction`
        WHERE parentId IN (:parentIds)
        ORDER BY parentId ASC, id ASC
        """
    )
    abstract suspend fun getSplitsForParents(
        parentIds: List<TransactionId>,
    ): List<Transaction>

    @Query(
        """
        SELECT * FROM `Transaction`
        WHERE type = :type AND parentId IS NULL
        ORDER BY id ASC
        """
    )
    abstract suspend fun getTopLevelByType(
        type: TransactionType = TransactionType.SCHEDULED,
    ): List<Transaction>

    @Query(
        """
        UPDATE `Transaction`
        SET
            lastRecurrence = :lastRecurrence,
            updateDatetime = :updateDatetime
        WHERE id = :transactionId
        """
    )
    abstract suspend fun updateLastRecurrence(
        transactionId: TransactionId,
        lastRecurrence: Long,
        updateDatetime: Instant,
    ): Int

    @Query(
        """
        SELECT fromAmount, toAmount
        FROM (
            SELECT
                t.datetime AS datetime,
                CASE WHEN t.parentId IS NULL THEN 0 ELSE 1 END AS isChild,
                t.id AS id,
                t.fromAmount AS fromAmount,
                t.toAmount AS toAmount
            FROM `Transaction` AS t
            INNER JOIN Account AS a1 ON a1.id = t.fromAccountId
            INNER JOIN Account AS a2 ON a2.id = t.toAccountId
            WHERE t.type = :type
              AND a1.currencyId = :fromCurrencyId
              AND a2.currencyId = :toCurrencyId
              AND t.fromAmount != 0
              AND t.toAmount != 0
            UNION ALL
            SELECT
                t.datetime AS datetime,
                CASE WHEN t.parentId IS NULL THEN 0 ELSE 1 END AS isChild,
                t.id AS id,
                t.toAmount AS fromAmount,
                t.fromAmount AS toAmount
            FROM `Transaction` AS t
            INNER JOIN Account AS a1 ON a1.id = t.fromAccountId
            INNER JOIN Account AS a2 ON a2.id = t.toAccountId
            WHERE t.type = :type
              AND a1.currencyId = :toCurrencyId
              AND a2.currencyId = :fromCurrencyId
              AND t.fromAmount != 0
              AND t.toAmount != 0
            UNION ALL
            SELECT
                t.datetime AS datetime,
                CASE WHEN t.parentId IS NULL THEN 0 ELSE 1 END AS isChild,
                t.id AS id,
                t.fromAmount AS fromAmount,
                t.originalFromAmount AS toAmount
            FROM `Transaction` AS t
            INNER JOIN Account AS a1 ON a1.id = t.fromAccountId
            WHERE t.type = :type
              AND a1.currencyId = :fromCurrencyId
              AND t.originalCurrencyId = :toCurrencyId
              AND t.fromAmount != 0
              AND t.originalFromAmount != 0
            UNION ALL
            SELECT
                t.datetime AS datetime,
                CASE WHEN t.parentId IS NULL THEN 0 ELSE 1 END AS isChild,
                t.id AS id,
                t.originalFromAmount AS fromAmount,
                t.fromAmount AS toAmount
            FROM `Transaction` AS t
            INNER JOIN Account AS a1 ON a1.id = t.fromAccountId
            WHERE t.type = :type
              AND a1.currencyId = :toCurrencyId
              AND t.originalCurrencyId = :fromCurrencyId
              AND t.fromAmount != 0
              AND t.originalFromAmount != 0
        )
        ORDER BY datetime DESC, isChild ASC, id DESC
        LIMIT 1
        """
    )
    abstract suspend fun findLatestHistoricalRateAmounts(
        fromCurrencyId: CurrencyId,
        toCurrencyId: CurrencyId,
        type: TransactionType = TransactionType.REGULAR,
    ): HistoricalTransactionRateAmounts?
}
