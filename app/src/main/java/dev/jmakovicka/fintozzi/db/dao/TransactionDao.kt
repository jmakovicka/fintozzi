package dev.jmakovicka.fintozzi.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import dev.jmakovicka.fintozzi.db.entities.TransactionEntity
import dev.jmakovicka.fintozzi.db.entities.TransactionEntityKey

@Dao
abstract class TransactionDao {
    @Insert
    abstract fun insert(transaction: TransactionEntity): Long

    private fun checkSplits(transaction: TransactionEntity, splits: List<TransactionEntity>) {
        // It doesn't make sense to have a split transaction with no splits.
        require(splits.isNotEmpty()) {
            "A split transaction must have at least one split."
        }

        // A parent transaction for a split cannot have a destination account.
        require(transaction.toAccountId == null) {
            "Parent transaction for splits cannot have a toAccountId"
        }

        // All splits must have the same 'fromAccountId' as the parent transaction.
        val mismatchedSplit = splits.find { it.fromAccountId != transaction.fromAccountId }
        require(mismatchedSplit == null) {
            "Split with fromAccountId (${mismatchedSplit?.fromAccountId}) does not match parent transaction's fromAccountId (${transaction.fromAccountId})."
        }

        // The sum of split amounts must equal the parent transaction's amount.
        val fromAmountTotal = splits.sumOf { it.fromAmount }
        require(fromAmountTotal == transaction.fromAmount) {
            "Total of split amounts ($fromAmountTotal) does not match parent transaction amount (${transaction.fromAmount})."
        }
    }

    private fun upsertSplits(parentId: Long, splits: List<TransactionEntity>) {
        deleteSplitsForTransaction(parentId)
        val splitsWithParentId = splits.map { it.copy(id = 0, parentId = parentId) }
        insertAll(splitsWithParentId)
    }

    @Transaction
    open fun insertWithSplits(transaction: TransactionEntity, splits: List<TransactionEntity>): Long {
        checkSplits(transaction, splits)
        val parentId = insert(transaction)
        upsertSplits(parentId, splits)
        return parentId
    }

    @Transaction
    open fun upsertWithSplits(transaction: TransactionEntity, splits: List<TransactionEntity>): Long {
        checkSplits(transaction, splits)
        val parentId = upsert(transaction)
        upsertSplits(if (parentId == -1L) transaction.id else parentId, splits)
        return parentId
    }

    @Insert
    abstract fun insertAll(transactions: List<TransactionEntity>): List<Long>

    @Insert
    abstract fun insertAll(vararg transactions: TransactionEntity): List<Long>

    @Upsert
    abstract fun upsert(transaction: TransactionEntity): Long

    @Delete
    abstract fun delete(transaction: TransactionEntity)

    @Delete(entity = TransactionEntity::class)
    abstract fun delete(transactionId: TransactionEntityKey)

    @Query("DELETE FROM transactions WHERE parent_id = :transactionId")
    abstract fun deleteSplitsForTransaction(transactionId: Long)

    @Query("SELECT * FROM transactions WHERE parent_id = :transactionId")
    abstract fun getSplitsForTransaction(transactionId: Long): List<TransactionEntity>

    @Query("SELECT * FROM transactions")
    abstract fun getAll(): List<TransactionEntity>

    @Query(
        """
        SELECT
            IFNULL((
                SELECT SUM(
                    CASE
                        WHEN from_account_id = :accountId AND is_template = 0 AND parent_id IS NULL THEN from_amount
                        WHEN to_account_id = :accountId AND is_template = 0 THEN to_amount
                        ELSE 0
                    END
                )
                FROM transactions
                WHERE from_account_id = :accountId OR to_account_id = :accountId
            ), 0)
        """
    )
    abstract fun getTotalAmountForAccount(accountId: Long): Long
}
