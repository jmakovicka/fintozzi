package dev.jmakovicka.fintozzi.data.backup

import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.RunningBalance
import dev.jmakovicka.fintozzi.db.entities.SplitTransactionRules
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import kotlin.time.Instant

internal data class RebuiltAccountSummaries(
    val accounts: List<Account>,
    val runningBalances: List<RunningBalance>,
)

/**
 * Rebuilds [RunningBalance] rows, [Account.totalAmount], and [Account.lastTransactionDatetime]
 * using the exact same accounting rules as [dev.jmakovicka.fintozzi.db.dao.TransactionSummaryDao],
 * in O(N log N) time instead of O(N^2) incremental SQL updates.
 */
internal object AccountBalanceRebuilder {

    private data class LedgerEntry(
        val transactionId: TransactionId,
        val datetime: Instant,
        val delta: Amount,
    )

    fun rebuild(
        accounts: List<Account>,
        transactions: List<Transaction>,
    ): RebuiltAccountSummaries {
        val entriesByAccount = HashMap<AccountId, MutableList<LedgerEntry>>(accounts.size)
        val parentFromAccountById = HashMap<TransactionId, AccountId>()
        for (transaction in transactions) {
            if (transaction.parentId == null) {
                parentFromAccountById[transaction.id] = transaction.fromAccountId
            }
        }

        for (transaction in transactions) {
            if (transaction.type != TransactionType.REGULAR) continue

            if (transaction.parentId == null) {
                if (transaction.fromAccountId == transaction.toAccountId) {
                    entriesByAccount
                        .getOrPut(transaction.fromAccountId) { mutableListOf() }
                        .add(
                            LedgerEntry(
                                transactionId = transaction.id,
                                datetime = transaction.datetime,
                                delta = transaction.fromAmount + transaction.toAmount,
                            )
                        )
                    continue
                }

                entriesByAccount
                    .getOrPut(transaction.fromAccountId) { mutableListOf() }
                    .add(
                        LedgerEntry(
                            transactionId = transaction.id,
                            datetime = transaction.datetime,
                            delta = transaction.fromAmount,
                        )
                    )

                val toAccountId = transaction.toAccountId
                if (toAccountId != null) {
                    entriesByAccount
                        .getOrPut(toAccountId) { mutableListOf() }
                        .add(
                            LedgerEntry(
                                transactionId = transaction.id,
                                datetime = transaction.datetime,
                                delta = transaction.toAmount,
                            )
                        )
                }
                continue
            }

            // Split child: the parent row already accounts for parentFromAccountId.
            // Transfer-in splits (other -> parent) apply only the source leg (fromAccountId);
            // all other splits apply only toAccountId if present.
            val parentFromAccountId = parentFromAccountById[transaction.parentId]
                ?: transaction.fromAccountId
            if (SplitTransactionRules.isTransferInSplit(transaction, parentFromAccountId)) {
                entriesByAccount
                    .getOrPut(transaction.fromAccountId) { mutableListOf() }
                    .add(
                        LedgerEntry(
                            transactionId = transaction.id,
                            datetime = transaction.datetime,
                            delta = transaction.fromAmount,
                        )
                    )
            } else {
                val toAccountId = transaction.toAccountId
                if (toAccountId != null) {
                    entriesByAccount
                        .getOrPut(toAccountId) { mutableListOf() }
                        .add(
                            LedgerEntry(
                                transactionId = transaction.id,
                                datetime = transaction.datetime,
                                delta = transaction.toAmount,
                            )
                        )
                }
            }
        }

        val runningBalances = mutableListOf<RunningBalance>()
        val updatedAccounts = accounts.map { account ->
            val entries = entriesByAccount[account.id]
            if (entries.isNullOrEmpty()) {
                account.copy(totalAmount = Amount.ZERO, lastTransactionDatetime = null)
            } else {
                entries.sortWith(
                    compareBy<LedgerEntry> { it.datetime }.thenBy { it.transactionId.value }
                )
                var balance = Amount.ZERO
                for (entry in entries) {
                    balance += entry.delta
                    runningBalances.add(
                        RunningBalance(
                            accountId = account.id,
                            transactionId = entry.transactionId,
                            datetime = entry.datetime,
                            balance = balance,
                        )
                    )
                }
                account.copy(
                    totalAmount = balance,
                    lastTransactionDatetime = entries.last().datetime,
                )
            }
        }

        return RebuiltAccountSummaries(
            accounts = updatedAccounts,
            runningBalances = runningBalances,
        )
    }
}
