package dev.jmakovicka.fintozzi.data.repository

import androidx.room3.immediateTransaction
import androidx.room3.useWriterConnection
import dev.jmakovicka.fintozzi.data.currency.CurrencyAmountRescaler
import dev.jmakovicka.fintozzi.data.currency.CurrencyEditableFields
import dev.jmakovicka.fintozzi.data.currency.CurrencyPreset
import dev.jmakovicka.fintozzi.data.currency.CurrencyRescaleResult
import dev.jmakovicka.fintozzi.db.MainDatabase
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.BudgetDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.RunningBalanceDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock
import kotlin.time.Instant

enum class CurrencyDeleteResult {
    DELETED,
    IN_USE,
    NOT_FOUND,
}

enum class CurrencyUpdateResult {
    UPDATED,
    NOT_FOUND,
    OVERFLOW,
}

@Singleton
class CurrencyRepository @Inject constructor(
    private val database: MainDatabase,
    private val currencyDao: CurrencyDao,
    private val accountDao: AccountDao,
    private val transactionDao: TransactionDao,
    private val budgetDao: BudgetDao,
    private val runningBalanceDao: RunningBalanceDao,
) {
    fun observeAllOrdered(): Flow<List<Currency>> = currencyDao.observeAllOrdered()

    suspend fun getCurrency(currencyId: CurrencyId): Currency? = currencyDao.getById(currencyId)

    suspend fun isCurrencyInUse(currencyId: CurrencyId): Boolean = currencyDao.isInUse(currencyId)

    suspend fun isEmpty(): Boolean = currencyDao.count() == 0

    suspend fun createCurrency(
        fields: CurrencyEditableFields,
        now: Instant = Clock.System.now(),
    ): CurrencyId {
        val normalized = fields.normalized()
        return database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val shouldBeDefault = normalized.isDefault || currencyDao.count() == 0
                if (shouldBeDefault) {
                    currencyDao.clearDefault()
                }
                CurrencyId(
                    currencyDao.insert(
                        Currency(
                            name = normalized.code,
                            title = normalized.title,
                            symbol = normalized.symbol,
                            isDefault = shouldBeDefault,
                            decimals = normalized.decimals,
                            decimalSeparator = normalized.decimalSeparator.storedValue,
                            groupSeparator = normalized.groupSeparator.storedValue,
                            symbolFormat = normalized.symbolFormat,
                            updateDatetime = now,
                        ),
                    ),
                )
            }
        }
    }

    suspend fun createFromPreset(
        preset: CurrencyPreset,
        now: Instant = Clock.System.now(),
    ): CurrencyId = database.useWriterConnection { transactor ->
        transactor.immediateTransaction {
            val shouldBeDefault = currencyDao.count() == 0
            if (shouldBeDefault) {
                currencyDao.clearDefault()
            }
            CurrencyId(
                currencyDao.insert(
                    preset.toCurrency(isDefault = shouldBeDefault, now = now),
                ),
            )
        }
    }

    suspend fun updateCurrency(
        currencyId: CurrencyId,
        fields: CurrencyEditableFields,
        now: Instant = Clock.System.now(),
    ): CurrencyUpdateResult {
        val normalized = fields.normalized()
        return database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val existing = currencyDao.getById(currencyId)
                    ?: return@immediateTransaction CurrencyUpdateResult.NOT_FOUND
                val oldDecimals = existing.storageDecimals
                val newDecimals = normalized.decimals

                if (oldDecimals != newDecimals) {
                    val accounts = accountDao.getAll()
                    val transactions = transactionDao.getAll()
                    val budgets = budgetDao.getAll()
                    when (
                        val rescaled = CurrencyAmountRescaler.rescaleForCurrencyEdit(
                            currencyId = currencyId,
                            fromDecimals = oldDecimals,
                            toDecimals = newDecimals,
                            accounts = accounts,
                            transactions = transactions,
                            budgets = budgets,
                        )
                    ) {
                        CurrencyRescaleResult.Overflow -> {
                            return@immediateTransaction CurrencyUpdateResult.OVERFLOW
                        }

                        is CurrencyRescaleResult.Success -> {
                            if (rescaled.updatedTransactions.isNotEmpty()) {
                                transactionDao.updateRawBatch(rescaled.updatedTransactions)
                            }
                            for (budget in rescaled.updatedBudgets) {
                                budgetDao.updateAmount(budget.id, budget.amount)
                            }
                            val affectedAccountIds = rescaled.updatedAccounts.map { it.id }
                            if (affectedAccountIds.isNotEmpty()) {
                                affectedAccountIds.chunked(SQLITE_BIND_CHUNK_SIZE).forEach { chunk ->
                                    runningBalanceDao.deleteForAccounts(chunk)
                                }
                                if (rescaled.rebuiltRunningBalances.isNotEmpty()) {
                                    runningBalanceDao.insertList(rescaled.rebuiltRunningBalances)
                                }
                                for (account in rescaled.updatedAccounts) {
                                    accountDao.updateBalanceAndLimit(
                                        accountId = account.id,
                                        totalAmount = account.totalAmount,
                                        totalLimit = account.totalLimit,
                                        lastTransactionDatetime = account.lastTransactionDatetime,
                                    )
                                }
                            }
                        }
                    }
                }

                val effectiveIsDefault =
                    normalized.isDefault || existing.isDefault || currencyDao.countDefault() == 0
                if (effectiveIsDefault) {
                    currencyDao.clearDefault()
                }
                currencyDao.updateEditableFields(
                    currencyId = currencyId,
                    title = normalized.title,
                    name = normalized.code,
                    symbol = normalized.symbol,
                    decimals = newDecimals,
                    decimalSeparator = normalized.decimalSeparator.storedValue,
                    groupSeparator = normalized.groupSeparator.storedValue,
                    symbolFormat = normalized.symbolFormat,
                    isDefault = effectiveIsDefault,
                    updateDatetime = now,
                )
                CurrencyUpdateResult.UPDATED
            }
        }
    }

    private companion object {
        const val SQLITE_BIND_CHUNK_SIZE = 500
    }

    suspend fun makeDefault(
        currencyId: CurrencyId,
        now: Instant = Clock.System.now(),
    ) {
        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                currencyDao.getById(currencyId) ?: return@immediateTransaction
                currencyDao.clearDefault()
                currencyDao.setDefault(currencyId = currencyId, updateDatetime = now)
            }
        }
    }

    suspend fun deleteCurrency(
        currencyId: CurrencyId,
        now: Instant = Clock.System.now(),
    ): CurrencyDeleteResult =
        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val deleted = currencyDao.deleteIfUnused(currencyId)
                if (deleted > 0) {
                    if (currencyDao.countDefault() == 0) {
                        currencyDao.getFirstOrderedId()?.let { fallbackId ->
                            currencyDao.setDefault(currencyId = fallbackId, updateDatetime = now)
                        }
                    }
                    CurrencyDeleteResult.DELETED
                } else if (currencyDao.getById(currencyId) == null) {
                    CurrencyDeleteResult.NOT_FOUND
                } else {
                    CurrencyDeleteResult.IN_USE
                }
            }
        }
}
