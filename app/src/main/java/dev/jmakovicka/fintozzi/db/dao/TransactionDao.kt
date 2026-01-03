package dev.jmakovicka.fintozzi.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import dev.jmakovicka.fintozzi.db.entities.TransactionEntity
import kotlin.time.Instant


@Dao
abstract class TransactionDao {
    @Insert
    protected abstract fun insert(transaction: TransactionEntity): Long

    @Upsert
    protected abstract fun upsert(transaction: TransactionEntity): Long

    @Delete
    protected abstract fun delete(transaction: TransactionEntity)

    @Query("DELETE FROM transactions WHERE parent_id = :transactionId")
    protected abstract fun deleteSplits(transactionId: Long)

    @Query("UPDATE account SET total_amount = total_amount + :deltaAmount WHERE _id = :accountId")
    protected abstract fun updateAccountBalance(accountId: Long, deltaAmount: Long)

    @Query(
        """
        UPDATE account
        SET last_transaction_datetime = (
            SELECT datetime
            FROM running_balance
            WHERE account_id = :accountId
            ORDER BY datetime DESC, transaction_id DESC
            LIMIT 1
        )
        WHERE _id = :accountId
    """
    )
    abstract fun recalculateLastTransactionDatetime(accountId: Long)

    @Query("INSERT INTO running_balance(account_id,transaction_id,datetime,balance) values (:accountId,:transactionId,:datetime,:balance)")
    protected abstract fun insertRunningBalance(
        accountId: Long,
        transactionId: Long,
        datetime: Instant,
        balance: Long
    )

    @Query("""
        UPDATE running_balance
        SET balance = balance + :deltaAmount
        WHERE account_id = :accountId AND (datetime > :datetime OR (datetime = :datetime AND transaction_id > :transactionId))
        """
    )
    protected abstract fun updateRunningBalance(
        accountId: Long,
        transactionId: Long,
        datetime: Instant,
        deltaAmount: Long
    )

    @Query("DELETE FROM running_balance WHERE account_id = :accountId AND transaction_id = :transactionId")
    protected abstract fun deleteRunningBalance(
        accountId: Long,
        transactionId: Long,
    )

    private fun checkSplits(transaction: TransactionEntity, splits: List<TransactionEntity>) {
        // Do not check the splits if there are none.
        if (splits.isEmpty()) {
            return
        }

        // A parent transaction for a split cannot have a destination account.
        require(transaction.toAccountId == null) {
            "Parent transaction for splits cannot have a toAccountId"
        }

        // All splits must have the same 'fromAccountId' as the parent transaction.
        val mismatchedSplitAccountId = splits.find { it.fromAccountId != transaction.fromAccountId }
        require(mismatchedSplitAccountId == null) {
            "Split with fromAccountId (${mismatchedSplitAccountId?.fromAccountId}) does not match parent transaction's fromAccountId (${transaction.fromAccountId})."
        }

        // All splits must have the same 'datetime' as the parent transaction.
        val mismatchedSplitDatetime = splits.find { it.datetime != transaction.datetime }
        require(mismatchedSplitDatetime == null) {
            "Split with fromAccountId (${mismatchedSplitDatetime?.datetime}) does not match parent transaction's fromAccountId (${transaction.datetime})."
        }

        // The sum of split amounts must equal the parent transaction's amount.
        val fromAmountTotal = splits.sumOf { it.fromAmount }
        require(fromAmountTotal == transaction.fromAmount) {
            "Total of split amounts ($fromAmountTotal) does not match parent transaction amount (${transaction.fromAmount})."
        }
    }

    private fun upsertSplits(parentId: Long, newSplits: List<TransactionEntity>) {
        val oldSplits = getSplitsForTransaction(parentId)

        // Delete old splits that are no longer present
        val oldSplitsToDelete = oldSplits.filter { old -> newSplits.none { new -> new.id == old.id } }
        for (splitToDelete in oldSplitsToDelete) {
            updateAccountBalance(splitToDelete, null)
            delete(splitToDelete)
        }

        // Upsert the new/updated splits
        for (splitToUpsert in newSplits) {
            val splitWithParent = splitToUpsert.copy(parentId = parentId)
            val oldSplit = oldSplits.find { it.id == splitWithParent.id }

            val newId = upsert(splitWithParent)
            val newSplit = if (splitWithParent.id == 0L) splitWithParent.copy(id = newId) else splitWithParent

            updateAccountBalance(oldSplit, newSplit)
        }
    }

    @Transaction
    open fun deleteTransaction(transaction: TransactionEntity): Long {
        val oldTransaction = getTransaction(transaction.id) ?: return 0
        updateAccountBalance(oldTransaction, null)
        upsertSplits(transaction.id, emptyList())
        delete(oldTransaction)
        return 1
    }

    @Transaction
    open fun insertTransaction(
        transaction: TransactionEntity,
        splits: List<TransactionEntity> = emptyList()
    ): TransactionEntity {
        checkSplits(transaction, splits)

        val transactionToInsert = transaction.copy(isSplitParent = splits.isNotEmpty())
        val parentId = insert(transactionToInsert)
        updateAccountBalance(null, transactionToInsert.copy(id = parentId))

        upsertSplits(parentId, splits)
        return transactionToInsert.copy(id = parentId)
    }

    @Transaction
    open fun upsertTransaction(
        transaction: TransactionEntity,
        splits: List<TransactionEntity> = emptyList()
    ): TransactionEntity {
        checkSplits(transaction, splits)

        val oldTransaction = if (transaction.id != 0L) getTransaction(transaction.id) else null
        val newTransaction = transaction.copy(isSplitParent = splits.isNotEmpty())
        val newId = upsert(newTransaction)
        val finalTransaction = if (transaction.id == 0L) transaction.copy(
            id = newId,
            isSplitParent = splits.isNotEmpty()
        ) else transaction.copy(isSplitParent = splits.isNotEmpty())
        updateAccountBalance(oldTransaction, finalTransaction)
        upsertSplits(finalTransaction.id, splits)
        return finalTransaction
    }

    private fun insertAndUpdateRunningBalance(
        accountId: Long,
        transactionId: Long,
        datetime: Instant,
        amount: Long
    ) {
        val previousTransactionBalance: Long =
            getAccountRunningBalance(accountId, datetime, transactionId)
        insertRunningBalance(
            accountId,
            transactionId,
            datetime,
            previousTransactionBalance + amount
        )
        updateRunningBalance(accountId, transactionId, datetime, amount)
    }

    private fun deleteAndUpdateRunningBalance(
        accountId: Long,
        transactionId: Long,
        datetime: Instant,
        amount: Long
    ) {
        deleteRunningBalance(accountId, transactionId)
        updateRunningBalance(accountId, transactionId, datetime, -amount)
    }

    private fun updateAccountBalance(
        oldTransaction: TransactionEntity?,
        newTransaction: TransactionEntity?
    ) {
        when {
            // UPDATE
            oldTransaction != null && newTransaction != null -> onTransactionUpdated(
                oldTransaction,
                newTransaction
            )
            // CREATE
            newTransaction != null -> onTransactionCreated(newTransaction)
            // DELETE
            oldTransaction != null -> onTransactionDeleted(oldTransaction)
        }
    }

    private fun onTransactionCreated(transaction: TransactionEntity) {
        if (transaction.parentId == null) { // Not a split
            // Check for from == to special case to avoid (account_id, transaction_id) primary key collision
            // Similar logic below for toAccount
            if (transaction.fromAccountId != transaction.toAccountId) {
                updateAccountBalance(transaction.fromAccountId, transaction.fromAmount)
                insertAndUpdateRunningBalance(
                    transaction.fromAccountId,
                    transaction.id,
                    transaction.datetime,
                    transaction.fromAmount
                )
                recalculateLastTransactionDatetime(transaction.fromAccountId)
            }
        }
        transaction.toAccountId?.let { toId ->
            if (transaction.fromAccountId != transaction.toAccountId) {
                updateAccountBalance(toId, transaction.toAmount)
                insertAndUpdateRunningBalance(
                    toId,
                    transaction.id,
                    transaction.datetime,
                    transaction.toAmount
                )
            } else {
                updateAccountBalance(toId, transaction.toAmount + transaction.fromAmount)
                insertAndUpdateRunningBalance(
                    toId,
                    transaction.id,
                    transaction.datetime,
                    transaction.toAmount + transaction.fromAmount
                )
            }
            recalculateLastTransactionDatetime(toId)
        }
    }

    private fun onTransactionDeleted(transaction: TransactionEntity) {
        if (transaction.parentId == null) { // Not a split
            updateAccountBalance(transaction.fromAccountId, -transaction.fromAmount)
            if (transaction.fromAccountId != transaction.toAccountId) {
                deleteAndUpdateRunningBalance(
                    transaction.fromAccountId,
                    transaction.id,
                    transaction.datetime,
                    transaction.fromAmount
                )
                recalculateLastTransactionDatetime(transaction.fromAccountId)
            }
        }
        transaction.toAccountId?.let { toId ->
            if (transaction.fromAccountId != transaction.toAccountId) {
                updateAccountBalance(toId, -transaction.toAmount)
                deleteAndUpdateRunningBalance(
                    toId,
                    transaction.id,
                    transaction.datetime,
                    transaction.toAmount
                )
                recalculateLastTransactionDatetime(toId)
            } else {
                updateAccountBalance(toId, transaction.toAmount + transaction.fromAmount)
                deleteAndUpdateRunningBalance(
                    toId,
                    transaction.id,
                    transaction.datetime,
                    transaction.toAmount + transaction.fromAmount
                )
                recalculateLastTransactionDatetime(toId)
            }
        }
    }

    private fun onTransactionUpdated(old: TransactionEntity, new: TransactionEntity) {
        onTransactionDeleted(old)
        onTransactionCreated(new)
    }

    @Query("SELECT * FROM transactions WHERE _id = :transactionId")
    abstract fun getTransaction(transactionId: Long): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE parent_id = :transactionId")
    abstract fun getSplitsForTransaction(transactionId: Long): List<TransactionEntity>

    @Query("SELECT * FROM transactions")
    abstract fun getAll(): List<TransactionEntity>

    // Queries for running_balance

    @Query("""
        SELECT balance FROM running_balance
            WHERE account_id = :accountId AND (datetime < :datetime OR (datetime == :datetime AND transaction_id <= :transactionId))
            ORDER BY datetime DESC, transaction_id DESC
            LIMIT 1
        """
    )
    abstract fun getAccountRunningBalance(
        accountId: Long,
        datetime: Instant,
        transactionId: Long = Long.MAX_VALUE
    ): Long

    @Query("SELECT balance FROM running_balance WHERE account_id=:accountId ORDER BY datetime DESC, transaction_id DESC limit 1")
    abstract fun getLastAccountRunningBalance(accountId: Long): Long

    @Query("SELECT datetime FROM running_balance WHERE account_id=:accountId ORDER BY datetime DESC, transaction_id DESC limit 1")
    abstract fun getLastAccountTransactionDatetime(accountId: Long): Instant

    // Queries for cached values in account table

    @Query("SELECT total_amount FROM account WHERE _id = :accountId")
    abstract fun getTotalAmountForAccount(accountId: Long): Long

    @Query("SELECT last_transaction_datetime FROM account WHERE _id = :accountId")
    abstract fun getLastTransactionDatetimeForAccount(accountId: Long): Instant
}
