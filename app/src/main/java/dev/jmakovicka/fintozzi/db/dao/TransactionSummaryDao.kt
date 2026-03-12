package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.TransactionEntity
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import kotlin.time.Instant


@Dao
abstract class TransactionSummaryDao {
    @Query("UPDATE account SET total_amount = total_amount + :deltaAmount WHERE _id = :accountId")
    protected abstract fun updateAccountBalance(accountId: AccountId, deltaAmount: Long)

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
    abstract fun recalculateLastTransactionDatetime(accountId: AccountId)

    @Query("INSERT INTO running_balance(account_id,transaction_id,datetime,balance) values (:accountId,:transactionId,:datetime,:balance)")
    protected abstract fun insertRunningBalance(
        accountId: AccountId,
        transactionId: TransactionId,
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
        accountId: AccountId,
        transactionId: TransactionId,
        datetime: Instant,
        deltaAmount: Long
    )

    @Query("DELETE FROM running_balance WHERE account_id = :accountId AND transaction_id = :transactionId")
    protected abstract fun deleteRunningBalance(
        accountId: AccountId,
        transactionId: TransactionId,
    )

    private fun insertAndUpdateRunningBalance(
        accountId: AccountId,
        transactionId: TransactionId,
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
        accountId: AccountId,
        transactionId: TransactionId,
        datetime: Instant,
        amount: Long
    ) {
        deleteRunningBalance(accountId, transactionId)
        updateRunningBalance(accountId, transactionId, datetime, -amount)
    }

    protected fun onTransactionCreated(transaction: TransactionEntity) {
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

    protected fun onTransactionDeleted(transaction: TransactionEntity) {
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

    // Queries for running_balance

    @Query("""
        SELECT balance FROM running_balance
            WHERE account_id = :accountId AND (datetime < :datetime OR (datetime == :datetime AND transaction_id <= :transactionId))
            ORDER BY datetime DESC, transaction_id DESC
            LIMIT 1
        """
    )
    abstract fun getAccountRunningBalance(
        accountId: AccountId,
        datetime: Instant,
        transactionId: TransactionId = TransactionId(Long.MAX_VALUE)
    ): Long
}
