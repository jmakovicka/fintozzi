package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.SplitTransactionRules
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import kotlin.time.Instant


@Dao
abstract class TransactionSummaryDao {
    @Query("UPDATE Account SET totalAmount = totalAmount + :deltaAmount WHERE id = :accountId")
    protected abstract suspend fun updateAccountBalance(accountId: AccountId, deltaAmount: Amount)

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
        balance: Amount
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
        deltaAmount: Amount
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
        amount: Amount
    ) {
        val previousTransactionBalance: Amount =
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
        amount: Amount
    ) {
        deleteRunningBalance(accountId, transactionId)
        updateRunningBalance(accountId, transactionId, datetime, -amount)
    }

    private suspend fun applyBalanceEntry(
        accountId: AccountId,
        transactionId: TransactionId,
        datetime: Instant,
        amount: Amount
    ) {
        updateAccountBalance(accountId, amount)
        insertAndUpdateRunningBalance(accountId, transactionId, datetime, amount)
        recalculateLastTransactionDatetime(accountId)
    }

    private suspend fun revertBalanceEntry(
        accountId: AccountId,
        transactionId: TransactionId,
        datetime: Instant,
        amount: Amount
    ) {
        updateAccountBalance(accountId, -amount)
        deleteAndUpdateRunningBalance(accountId, transactionId, datetime, amount)
        recalculateLastTransactionDatetime(accountId)
    }

    private suspend fun forEachAffectedBalanceEntry(
        transaction: Transaction,
        parentFromAccountId: AccountId? = null,
        action: suspend (
            accountId: AccountId,
            transactionId: TransactionId,
            datetime: Instant,
            amount: Amount,
        ) -> Unit,
    ) {
        if (transaction.type != TransactionType.REGULAR) {
            return
        }
        if (transaction.parentId == null) {
            if (transaction.fromAccountId == transaction.toAccountId) {
                // Combine fromAmount and toAmount to avoid (accountId, transactionId) PK collision in RunningBalance
                action(
                    transaction.fromAccountId,
                    transaction.id,
                    transaction.datetime,
                    transaction.fromAmount + transaction.toAmount,
                )
                return
            }
            action(
                transaction.fromAccountId,
                transaction.id,
                transaction.datetime,
                transaction.fromAmount,
            )
            transaction.toAccountId?.let { toId ->
                action(
                    toId,
                    transaction.id,
                    transaction.datetime,
                    transaction.toAmount,
                )
            }
            return
        }

        // Split child: the parent row already accounts for parentFromAccountId.
        // Transfer-in splits (other -> parent) apply only the source leg (fromAccountId);
        // all other splits apply only toAccountId if present.
        val effectiveParentAccountId = parentFromAccountId ?: transaction.fromAccountId
        if (SplitTransactionRules.isTransferInSplit(transaction, effectiveParentAccountId)) {
            action(
                transaction.fromAccountId,
                transaction.id,
                transaction.datetime,
                transaction.fromAmount,
            )
        } else {
            transaction.toAccountId?.let { toId ->
                action(
                    toId,
                    transaction.id,
                    transaction.datetime,
                    transaction.toAmount,
                )
            }
        }
    }

    protected suspend fun onTransactionCreated(
        transaction: Transaction,
        parentFromAccountId: AccountId? = null,
    ) = forEachAffectedBalanceEntry(transaction, parentFromAccountId, ::applyBalanceEntry)

    protected suspend fun onTransactionDeleted(
        transaction: Transaction,
        parentFromAccountId: AccountId? = null,
    ) = forEachAffectedBalanceEntry(transaction, parentFromAccountId, ::revertBalanceEntry)

    // Queries for running_balance

    @Query(
        """
        SELECT COALESCE(
            (SELECT balance FROM RunningBalance
                WHERE accountId = :accountId AND (datetime < :datetime OR (datetime = :datetime AND transactionId <= :transactionId))
                ORDER BY datetime DESC, transactionId DESC
                LIMIT 1),
            0
        )
        """
    )
    abstract suspend fun getAccountRunningBalance(
        accountId: AccountId,
        datetime: Instant,
        transactionId: TransactionId = TransactionId(Long.MAX_VALUE)
    ): Amount
}
