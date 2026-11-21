package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import kotlin.time.Instant


@Dao
abstract class TransactionSummaryDao {
    @Query("UPDATE Account SET totalAmount = totalAmount + :deltaAmount WHERE id = :accountId")
    protected abstract suspend fun updateAccountBalance(accountId: AccountId, deltaAmount: Long)

    @Query(
        """
        UPDATE Account
        SET lastTransactionDatetime = (
            SELECT datetime
            FROM RunningBalance
            WHERE accountId = :accountId
            ORDER BY datetime DESC, transactionId DESC
            LIMIT 1
        )
        WHERE id = :accountId
    """
    )
    abstract suspend fun recalculateLastTransactionDatetime(accountId: AccountId)

    @Query("INSERT INTO RunningBalance(accountId,transactionId,datetime,balance) values (:accountId,:transactionId,:datetime,:balance)")
    protected abstract suspend fun insertRunningBalance(
        accountId: AccountId,
        transactionId: TransactionId,
        datetime: Instant,
        balance: Long
    )

    @Query(
        """
        UPDATE RunningBalance
        SET balance = balance + :deltaAmount
        WHERE accountId = :accountId AND (datetime > :datetime OR (datetime = :datetime AND transactionId > :transactionId))
        """
    )
    protected abstract suspend fun updateRunningBalance(
        accountId: AccountId,
        transactionId: TransactionId,
        datetime: Instant,
        deltaAmount: Long
    )

    @Query("DELETE FROM RunningBalance WHERE accountId = :accountId AND transactionId = :transactionId")
    protected abstract suspend fun deleteRunningBalance(
        accountId: AccountId,
        transactionId: TransactionId,
    )

    private suspend fun insertAndUpdateRunningBalance(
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

    private suspend fun deleteAndUpdateRunningBalance(
        accountId: AccountId,
        transactionId: TransactionId,
        datetime: Instant,
        amount: Long
    ) {
        deleteRunningBalance(accountId, transactionId)
        updateRunningBalance(accountId, transactionId, datetime, -amount)
    }

    private suspend fun applyBalanceEntry(
        accountId: AccountId,
        transactionId: TransactionId,
        datetime: Instant,
        amount: Long
    ) {
        updateAccountBalance(accountId, amount)
        insertAndUpdateRunningBalance(accountId, transactionId, datetime, amount)
        recalculateLastTransactionDatetime(accountId)
    }

    private suspend fun revertBalanceEntry(
        accountId: AccountId,
        transactionId: TransactionId,
        datetime: Instant,
        amount: Long
    ) {
        updateAccountBalance(accountId, -amount)
        deleteAndUpdateRunningBalance(accountId, transactionId, datetime, amount)
        recalculateLastTransactionDatetime(accountId)
    }

    protected suspend fun onTransactionCreated(transaction: Transaction) {
        if (transaction.type != TransactionType.REGULAR) {
            return
        }
        if (transaction.parentId == null && transaction.fromAccountId == transaction.toAccountId) {
            // Combine fromAmount and toAmount to avoid (accountId, transactionId) PK collision in RunningBalance
            applyBalanceEntry(
                transaction.fromAccountId,
                transaction.id,
                transaction.datetime,
                transaction.fromAmount + transaction.toAmount
            )
            return
        }
        if (transaction.parentId == null) {
            applyBalanceEntry(
                transaction.fromAccountId,
                transaction.id,
                transaction.datetime,
                transaction.fromAmount
            )
        }
        transaction.toAccountId?.let { toId ->
            applyBalanceEntry(
                toId,
                transaction.id,
                transaction.datetime,
                transaction.toAmount
            )
        }
    }

    protected suspend fun onTransactionDeleted(transaction: Transaction) {
        if (transaction.type != TransactionType.REGULAR) {
            return
        }
        if (transaction.parentId == null && transaction.fromAccountId == transaction.toAccountId) {
            revertBalanceEntry(
                transaction.fromAccountId,
                transaction.id,
                transaction.datetime,
                transaction.fromAmount + transaction.toAmount
            )
            return
        }
        if (transaction.parentId == null) {
            revertBalanceEntry(
                transaction.fromAccountId,
                transaction.id,
                transaction.datetime,
                transaction.fromAmount
            )
        }
        transaction.toAccountId?.let { toId ->
            revertBalanceEntry(
                toId,
                transaction.id,
                transaction.datetime,
                transaction.toAmount
            )
        }
    }

    // Queries for running_balance

    @Query(
        """
        SELECT balance FROM RunningBalance
            WHERE accountId = :accountId AND (datetime < :datetime OR (datetime == :datetime AND transactionId <= :transactionId))
            ORDER BY datetime DESC, transactionId DESC
            LIMIT 1
        """
    )
    abstract suspend fun getAccountRunningBalance(
        accountId: AccountId,
        datetime: Instant,
        transactionId: TransactionId = TransactionId(Long.MAX_VALUE)
    ): Long
}
