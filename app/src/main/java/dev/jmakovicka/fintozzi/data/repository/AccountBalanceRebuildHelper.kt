package dev.jmakovicka.fintozzi.data.repository

import dev.jmakovicka.fintozzi.data.backup.AccountBalanceRebuilder
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.RunningBalanceDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionId

/**
 * Shared persistence routine for rebuilding running balances and account balance summaries
 * via [AccountBalanceRebuilder] inside an active database write transaction.
 */
internal object AccountBalanceRebuildHelper {

    const val DEFAULT_SQLITE_BIND_CHUNK_SIZE = 500

    suspend fun rebuildAndPersist(
        accountIds: Collection<AccountId>,
        accountDao: AccountDao,
        transactionDao: TransactionDao,
        runningBalanceDao: RunningBalanceDao,
        deleteExistingRunningBalances: Boolean = true,
        chunkSize: Int = DEFAULT_SQLITE_BIND_CHUNK_SIZE,
    ) {
        if (accountIds.isEmpty()) return

        val accountIdList = if (accountIds is List<AccountId>) accountIds else accountIds.toList()
        if (deleteExistingRunningBalances) {
            accountIdList.chunked(chunkSize).forEach { chunk ->
                runningBalanceDao.deleteForAccounts(chunk)
            }
        }

        val affectedAccounts = accountIdList
            .chunked(chunkSize)
            .flatMap { chunk -> accountDao.getByIds(chunk) }

        val regularTransactionsById = LinkedHashMap<TransactionId, Transaction>()
        accountIdList.chunked(chunkSize).forEach { chunk ->
            transactionDao.getRegularTransactionsForAccounts(chunk).forEach { tx ->
                regularTransactionsById[tx.id] = tx
            }
        }

        // Split children whose parent belongs to an account outside `accountIds` (such as a
        // transfer-in split from an affected account into an unaffected parent account) require
        // their parent row so AccountBalanceRebuilder resolves parentFromAccountId accurately.
        val missingParentIds = regularTransactionsById.values
            .mapNotNull { it.parentId }
            .distinct()
            .filter { it !in regularTransactionsById }
        if (missingParentIds.isNotEmpty()) {
            missingParentIds.chunked(chunkSize).forEach { chunk ->
                transactionDao.getByIds(chunk).forEach { parent ->
                    regularTransactionsById[parent.id] = parent
                }
            }
        }

        val rebuilt = AccountBalanceRebuilder.rebuild(
            accounts = affectedAccounts,
            transactions = regularTransactionsById.values.toList(),
        )
        rebuilt.runningBalances.chunked(chunkSize).forEach { chunk ->
            runningBalanceDao.insertList(chunk)
        }
        rebuilt.accounts.forEach { rebuiltAccount ->
            accountDao.updateBalanceSummary(
                accountId = rebuiltAccount.id,
                totalAmount = rebuiltAccount.totalAmount,
                lastTransactionDatetime = rebuiltAccount.lastTransactionDatetime,
            )
        }
    }
}
