package dev.jmakovicka.fintozzi.data.repository

import androidx.room3.immediateTransaction
import androidx.room3.useWriterConnection
import dev.jmakovicka.fintozzi.data.account.AccountReorder
import dev.jmakovicka.fintozzi.db.MainDatabase
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.AccountType
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock
import kotlin.time.Instant

data class AccountEditableFields(
    val title: String,
    val type: AccountType,
    val currencyId: CurrencyId,
    val issuer: String?,
    val number: String?,
    val creditLimit: Amount,
    val note: String?,
    val isIncludeIntoTotals: Boolean,
    val isIncludeIntoReports: Boolean = true,
) {
    /**
     * Normalized values honoring [type]'s conditional fields (clearing fields hidden for that type,
     * and storing credit card limit as `-abs(limit)` per Financisto convention).
     */
    fun normalized(): AccountEditableFields = copy(
        title = title.trim(),
        issuer = if (type.hasIssuer) issuer?.trim()?.takeIf(String::isNotEmpty) else null,
        number = if (type.hasNumber) number?.trim()?.takeIf(String::isNotEmpty) else null,
        creditLimit = if (type.hasCreditLimit && !creditLimit.isZero) {
            -creditLimit.abs()
        } else {
            Amount.ZERO
        },
        note = note?.trim()?.takeIf(String::isNotEmpty),
    )
}

@Singleton
class AccountRepository @Inject constructor(
    private val database: MainDatabase,
    private val accountDao: AccountDao,
    private val transactionDao: TransactionDao,
) {
    suspend fun getAccount(accountId: AccountId): Account? = accountDao.getById(accountId)

    suspend fun createAccount(
        fields: AccountEditableFields,
        openingAmount: Amount,
        openingAmountNote: String,
        now: Instant = Clock.System.now(),
    ): AccountId {
        val normalized = fields.normalized()
        return database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val accountId = AccountId(
                    accountDao.insert(
                        Account(
                            title = normalized.title,
                            creationDatetime = now,
                            currencyId = normalized.currencyId,
                            totalAmount = Amount.ZERO,
                            type = normalized.type,
                            issuer = normalized.issuer,
                            number = normalized.number,
                            sortOrder = 0,
                            isActive = true,
                            isIncludeIntoTotals = normalized.isIncludeIntoTotals,
                            isIncludeIntoReports = normalized.isIncludeIntoReports,
                            totalLimit = normalized.creditLimit,
                            note = normalized.note,
                            updateDatetime = now,
                        ),
                    ),
                )
                if (!openingAmount.isZero) {
                    transactionDao.insertTransaction(
                        Transaction(
                            fromAccountId = accountId,
                            categoryId = null,
                            note = openingAmountNote,
                            fromAmount = openingAmount,
                            datetime = now,
                            updateDatetime = now,
                        ),
                    )
                }
                accountId
            }
        }
    }

    suspend fun updateAccount(
        accountId: AccountId,
        fields: AccountEditableFields,
        now: Instant = Clock.System.now(),
    ) {
        val normalized = fields.normalized()
        accountDao.updateEditableFields(
            accountId = accountId,
            title = normalized.title,
            type = normalized.type,
            currencyId = normalized.currencyId,
            issuer = normalized.issuer,
            number = normalized.number,
            totalLimit = normalized.creditLimit,
            note = normalized.note,
            isIncludeIntoTotals = normalized.isIncludeIntoTotals,
            isIncludeIntoReports = normalized.isIncludeIntoReports,
            updateDatetime = now,
        )
    }

    /**
     * Atomically persists descending `sortOrder` values for [orderedAccountIds] so
     * [dev.jmakovicka.fintozzi.data.common.EntityFilterUtils.ACCOUNT_COMPARATOR] reproduces the
     * requested visual order.
     */
    suspend fun updateAccountSortOrders(
        orderedAccountIds: List<AccountId>,
        now: Instant = Clock.System.now(),
    ) {
        val sortOrders = AccountReorder.computeSortOrders(orderedAccountIds)
        if (sortOrders.isEmpty()) return
        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                for ((accountId, sortOrder) in sortOrders) {
                    accountDao.updateSortOrder(
                        accountId = accountId,
                        sortOrder = sortOrder,
                        updateDatetime = now,
                    )
                }
            }
        }
    }

    /**
     * Marks [accountId] as active (reopened) or inactive (closed) without altering its
     * transactions or balances.
     *
     * @return `true` if the account existed and was updated.
     */
    suspend fun setAccountActive(
        accountId: AccountId,
        isActive: Boolean,
        now: Instant = Clock.System.now(),
    ): Boolean = accountDao.updateActiveStatus(
        accountId = accountId,
        isActive = isActive,
        updateDatetime = now,
    ) > 0

    /**
     * Deletes [accountId] and all transactions owned exclusively by it.
     *
     * Matching Financisto's account deletion semantics, transfers (including split transfers)
     * involving another account are preserved on the surviving account as regular transactions
     * so the surviving account's history and running balances remain intact.
     */
    suspend fun deleteAccount(
        accountId: AccountId,
        now: Instant = Clock.System.now(),
    ): Boolean = database.useWriterConnection { transactor ->
        transactor.immediateTransaction {
            accountDao.orphanTransfersToAccount(accountId, now)
            accountDao.orphanTransfersFromAccount(accountId, now)
            accountDao.deleteRunningBalancesForAccount(accountId)
            accountDao.deleteSplitChildrenForAccount(accountId)
            accountDao.deleteTransactionsForAccount(accountId)
            accountDao.deleteById(accountId) > 0
        }
    }
}
