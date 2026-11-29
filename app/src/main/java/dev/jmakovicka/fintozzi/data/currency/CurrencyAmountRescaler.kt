package dev.jmakovicka.fintozzi.data.currency

import dev.jmakovicka.fintozzi.data.backup.AccountBalanceRebuilder
import dev.jmakovicka.fintozzi.data.format.MoneyFormatter
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Budget
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.RunningBalance
import dev.jmakovicka.fintozzi.db.entities.SplitTransactionRules
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionType

internal data class CurrencyScaleChange(
    val fromDecimals: Int,
    val toDecimals: Int,
) {
    val isNoOp: Boolean get() = fromDecimals == toDecimals
    val isDownscale: Boolean get() = toDecimals < fromDecimals
}

internal data class RescaledDataset(
    val accounts: List<Account>,
    val transactions: List<Transaction>,
    val budgets: List<Budget>,
)

internal sealed interface CurrencyRescaleResult {
    data class Success(
        val updatedAccounts: List<Account>,
        val updatedTransactions: List<Transaction>,
        val updatedBudgets: List<Budget>,
        val rebuiltRunningBalances: List<RunningBalance>,
    ) : CurrencyRescaleResult

    data object Overflow : CurrencyRescaleResult
}

/**
 * Pure domain helper that rescales monetary [Amount] values when currency decimal precision
 * changes (either during an interactive currency edit or during legacy Financisto backup
 * restoration).
 *
 * Rescaling rules:
 * - Account credit limits (`Account.totalLimit`) and cached totals (`Account.totalAmount`) are
 *   rescaled using the account's currency.
 * - Transactions (`REGULAR`, `TEMPLATE`, and `SCHEDULED`) rescale `fromAmount` by
 *   `fromAccount.currencyId`, `toAmount` by `toAccount.currencyId`, and `originalFromAmount` by
 *   `originalCurrencyId`.
 * - When downscaling, split children whose pre-rescale sum matched their parent are reconciled
 *   (adjusting the last child by `id`) so `sum(children) == parent` continues to hold. If the
 *   adjusted child was an equal-opposite same-currency transfer (`toAmount == -fromAmount`), its
 *   `toAmount` is updated to match `-newFromAmount`.
 * - Budgets are rescaled using their effective currency
 *   (`budgetCurrencyId ?: budgetAccount.currencyId ?: currencyId`).
 */
internal object CurrencyAmountRescaler {

    /**
     * Rescales all monetary amounts belonging to [currencyId] from [fromDecimals] to [toDecimals],
     * returning only the entities that need to be persisted plus rebuilt [RunningBalance] rows for
     * accounts in [currencyId].
     *
     * Returns [CurrencyRescaleResult.Overflow] if any rescaled amount or rebuilt running balance
     * overflows [Long].
     */
    fun rescaleForCurrencyEdit(
        currencyId: CurrencyId,
        fromDecimals: Int,
        toDecimals: Int,
        accounts: List<Account>,
        transactions: List<Transaction>,
        budgets: List<Budget>,
    ): CurrencyRescaleResult {
        val change = CurrencyScaleChange(fromDecimals = fromDecimals, toDecimals = toDecimals)
        if (change.isNoOp) {
            return CurrencyRescaleResult.Success(
                updatedAccounts = emptyList(),
                updatedTransactions = emptyList(),
                updatedBudgets = emptyList(),
                rebuiltRunningBalances = emptyList(),
            )
        }

        val dataset = rescaleDataset(
            scaleChanges = mapOf(currencyId to change),
            accounts = accounts,
            transactions = transactions,
            budgets = budgets,
            rescaleAccountTotals = false,
        ) ?: return CurrencyRescaleResult.Overflow

        val affectedAccounts = dataset.accounts.filter { it.currencyId == currencyId }
        val affectedAccountIds = affectedAccounts.mapTo(HashSet()) { it.id }

        if (hasRunningBalanceOverflow(affectedAccountIds, dataset.transactions)) {
            return CurrencyRescaleResult.Overflow
        }

        val rebuilt = AccountBalanceRebuilder.rebuild(
            accounts = affectedAccounts,
            transactions = dataset.transactions,
        )

        val changedTransactions = transactions.indices.mapNotNull { index ->
            val updated = dataset.transactions[index]
            updated.takeIf { it != transactions[index] }
        }
        val changedBudgets = budgets.indices.mapNotNull { index ->
            val updated = dataset.budgets[index]
            updated.takeIf { it != budgets[index] }
        }

        return CurrencyRescaleResult.Success(
            updatedAccounts = rebuilt.accounts,
            updatedTransactions = changedTransactions,
            updatedBudgets = changedBudgets,
            rebuiltRunningBalances = rebuilt.runningBalances,
        )
    }

    /**
     * Rescales an entire dataset according to [scaleChanges], preserving element order.
     * Returns `null` if any rescaled value overflows [Long].
     */
    fun rescaleDataset(
        scaleChanges: Map<CurrencyId, CurrencyScaleChange>,
        accounts: List<Account>,
        transactions: List<Transaction>,
        budgets: List<Budget>,
        rescaleAccountTotals: Boolean = true,
    ): RescaledDataset? {
        val activeChanges = scaleChanges.filterValues { !it.isNoOp }
        if (activeChanges.isEmpty()) {
            return RescaledDataset(
                accounts = accounts,
                transactions = transactions,
                budgets = budgets,
            )
        }

        val accountCurrencyById = accounts.associate { it.id to it.currencyId }

        val rescaledAccounts = ArrayList<Account>(accounts.size)
        for (account in accounts) {
            val change = activeChanges[account.currencyId]
            if (change == null) {
                rescaledAccounts.add(account)
            } else {
                val newLimit = rescaleOrNull(account.totalLimit, change) ?: return null
                val newTotal = if (rescaleAccountTotals) {
                    rescaleOrNull(account.totalAmount, change) ?: return null
                } else {
                    account.totalAmount
                }
                rescaledAccounts.add(
                    if (newLimit != account.totalLimit || newTotal != account.totalAmount) {
                        account.copy(totalLimit = newLimit, totalAmount = newTotal)
                    } else {
                        account
                    },
                )
            }
        }

        val rescaledTransactions = rescaleTransactions(
            transactions = transactions,
            accountCurrencyById = accountCurrencyById,
            activeChanges = activeChanges,
        ) ?: return null

        val rescaledBudgets = ArrayList<Budget>(budgets.size)
        for (budget in budgets) {
            val effectiveCurrencyId = budget.budgetCurrencyId
                ?: budget.budgetAccountId?.let(accountCurrencyById::get)
                ?: budget.currencyId
            val change = effectiveCurrencyId?.let(activeChanges::get)
            if (change == null) {
                rescaledBudgets.add(budget)
            } else {
                val newAmount = rescaleOrNull(budget.amount, change) ?: return null
                rescaledBudgets.add(
                    if (newAmount != budget.amount) budget.copy(amount = newAmount) else budget,
                )
            }
        }

        return RescaledDataset(
            accounts = rescaledAccounts,
            transactions = rescaledTransactions,
            budgets = rescaledBudgets,
        )
    }

    private fun rescaleTransactions(
        transactions: List<Transaction>,
        accountCurrencyById: Map<AccountId, CurrencyId>,
        activeChanges: Map<CurrencyId, CurrencyScaleChange>,
    ): List<Transaction>? {
        val mutable = ArrayList<Transaction>(transactions.size)
        for (tx in transactions) {
            val fromChange = accountCurrencyById[tx.fromAccountId]?.let(activeChanges::get)
            val toChange = tx.toAccountId?.let(accountCurrencyById::get)?.let(activeChanges::get)
            val origChange = tx.originalCurrencyId?.let(activeChanges::get)

            if (fromChange == null && toChange == null && origChange == null) {
                mutable.add(tx)
                continue
            }

            val newFromAmount = if (fromChange != null) {
                rescaleOrNull(tx.fromAmount, fromChange) ?: return null
            } else {
                tx.fromAmount
            }
            val newToAmount = if (toChange != null) {
                rescaleOrNull(tx.toAmount, toChange) ?: return null
            } else {
                tx.toAmount
            }
            val newOriginalFromAmount = if (origChange != null) {
                rescaleOrNull(tx.originalFromAmount, origChange) ?: return null
            } else {
                tx.originalFromAmount
            }

            mutable.add(
                if (
                    newFromAmount != tx.fromAmount ||
                    newToAmount != tx.toAmount ||
                    newOriginalFromAmount != tx.originalFromAmount
                ) {
                    tx.copy(
                        fromAmount = newFromAmount,
                        toAmount = newToAmount,
                        originalFromAmount = newOriginalFromAmount,
                    )
                } else {
                    tx
                },
            )
        }

        val hasAnyDownscale = activeChanges.values.any { it.isDownscale }
        if (!hasAnyDownscale) return mutable

        val childIndicesByParentId = HashMap<TransactionId, MutableList<Int>>()
        for (index in mutable.indices) {
            val parentId = mutable[index].parentId ?: continue
            childIndicesByParentId.getOrPut(parentId) { mutableListOf() }.add(index)
        }
        if (childIndicesByParentId.isEmpty()) return mutable

        for (parentIndex in mutable.indices) {
            val rescaledParent = mutable[parentIndex]
            if (rescaledParent.parentId != null) continue
            val childIndices = childIndicesByParentId[rescaledParent.id] ?: continue
            if (childIndices.isEmpty()) continue

            val origParent = transactions[parentIndex]

            // Reconcile parent-account amounts when the parent's account currency was downscaled.
            val parentAccountId = rescaledParent.fromAccountId
            val fromCurrencyId = accountCurrencyById[parentAccountId]
            val fromChange = fromCurrencyId?.let(activeChanges::get)
            if (fromChange != null && fromChange.isDownscale) {
                val origChildSum = sumExact(
                    childIndices.map {
                        SplitTransactionRules.parentAccountAmount(transactions[it], parentAccountId)
                    },
                )
                if (origChildSum == origParent.fromAmount) {
                    val rescaledChildSum = sumExact(
                        childIndices.map {
                            SplitTransactionRules.parentAccountAmount(mutable[it], parentAccountId)
                        },
                    ) ?: return null
                    val diff = subtractExact(rescaledParent.fromAmount, rescaledChildSum)
                        ?: return null
                    if (!diff.isZero) {
                        val targetIndex = childIndices.maxBy { mutable[it].id.value }
                        val targetOrig = transactions[targetIndex]
                        val targetRescaled = mutable[targetIndex]
                        val isTransferIn = SplitTransactionRules.isTransferInSplit(
                            targetRescaled,
                            parentAccountId,
                        )
                        val isSameCurrencyEqualOppositeTransfer =
                            targetOrig.toAccountId != null &&
                                accountCurrencyById[targetOrig.fromAccountId] == fromCurrencyId &&
                                accountCurrencyById[targetOrig.toAccountId] == fromCurrencyId &&
                                targetOrig.toAmount.value == negateExactOrNull(targetOrig.fromAmount.value)
                        mutable[targetIndex] = if (isTransferIn) {
                            val adjustedTo = addExact(targetRescaled.toAmount, diff) ?: return null
                            val adjustedFrom = if (isSameCurrencyEqualOppositeTransfer) {
                                Amount(negateExactOrNull(adjustedTo.value) ?: return null)
                            } else {
                                targetRescaled.fromAmount
                            }
                            targetRescaled.copy(
                                fromAmount = adjustedFrom,
                                toAmount = adjustedTo,
                            )
                        } else {
                            val adjustedFrom = addExact(targetRescaled.fromAmount, diff) ?: return null
                            val adjustedTo = if (isSameCurrencyEqualOppositeTransfer) {
                                Amount(negateExactOrNull(adjustedFrom.value) ?: return null)
                            } else {
                                targetRescaled.toAmount
                            }
                            targetRescaled.copy(
                                fromAmount = adjustedFrom,
                                toAmount = adjustedTo,
                            )
                        }
                    }
                }
            }

            // Reconcile originalFromAmount when the parent's original currency was downscaled.
            val originalCurrencyId = rescaledParent.originalCurrencyId
            val origChange = originalCurrencyId?.let(activeChanges::get)
            if (origChange != null && origChange.isDownscale) {
                val matchingChildIndices = childIndices.filter {
                    mutable[it].originalCurrencyId == originalCurrencyId
                }
                if (matchingChildIndices.isNotEmpty()) {
                    val origSum = sumExact(
                        matchingChildIndices.map { transactions[it].originalFromAmount },
                    )
                    if (origSum == origParent.originalFromAmount) {
                        val rescaledSum = sumExact(
                            matchingChildIndices.map { mutable[it].originalFromAmount },
                        ) ?: return null
                        val diff = subtractExact(rescaledParent.originalFromAmount, rescaledSum)
                            ?: return null
                        if (!diff.isZero) {
                            val targetIndex = matchingChildIndices.maxBy { mutable[it].id.value }
                            val targetRescaled = mutable[targetIndex]
                            val adjustedOriginal =
                                addExact(targetRescaled.originalFromAmount, diff) ?: return null
                            mutable[targetIndex] = targetRescaled.copy(
                                originalFromAmount = adjustedOriginal,
                            )
                        }
                    }
                }
            }
        }

        return mutable
    }

    private fun hasRunningBalanceOverflow(
        affectedAccountIds: Set<AccountId>,
        transactions: List<Transaction>,
    ): Boolean {
        if (affectedAccountIds.isEmpty()) return false
        val entriesByAccount = HashMap<AccountId, MutableList<Pair<Transaction, Amount>>>()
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
                    if (transaction.fromAccountId in affectedAccountIds) {
                        val delta = addExact(transaction.fromAmount, transaction.toAmount) ?: return true
                        entriesByAccount
                            .getOrPut(transaction.fromAccountId) { mutableListOf() }
                            .add(transaction to delta)
                    }
                    continue
                }

                if (transaction.fromAccountId in affectedAccountIds) {
                    entriesByAccount
                        .getOrPut(transaction.fromAccountId) { mutableListOf() }
                        .add(transaction to transaction.fromAmount)
                }

                val toAccountId = transaction.toAccountId
                if (toAccountId != null && toAccountId in affectedAccountIds) {
                    entriesByAccount
                        .getOrPut(toAccountId) { mutableListOf() }
                        .add(transaction to transaction.toAmount)
                }
                continue
            }

            val parentFromAccountId = parentFromAccountById[transaction.parentId]
                ?: transaction.fromAccountId
            if (SplitTransactionRules.isTransferInSplit(transaction, parentFromAccountId)) {
                if (transaction.fromAccountId in affectedAccountIds) {
                    entriesByAccount
                        .getOrPut(transaction.fromAccountId) { mutableListOf() }
                        .add(transaction to transaction.fromAmount)
                }
            } else {
                val toAccountId = transaction.toAccountId
                if (toAccountId != null && toAccountId in affectedAccountIds) {
                    entriesByAccount
                        .getOrPut(toAccountId) { mutableListOf() }
                        .add(transaction to transaction.toAmount)
                }
            }
        }

        for (entries in entriesByAccount.values) {
            entries.sortWith(
                compareBy<Pair<Transaction, Amount>> { it.first.datetime }
                    .thenBy { it.first.id.value },
            )
            var balance = 0L
            for ((_, delta) in entries) {
                balance = try {
                    Math.addExact(balance, delta.value)
                } catch (_: ArithmeticException) {
                    return true
                }
            }
        }
        return false
    }

    private fun rescaleOrNull(amount: Amount, change: CurrencyScaleChange): Amount? =
        MoneyFormatter.rescaleAmount(
            amount = amount,
            fromDecimals = change.fromDecimals,
            toDecimals = change.toDecimals,
        )

    private fun addExact(a: Amount, b: Amount): Amount? = try {
        Amount(Math.addExact(a.value, b.value))
    } catch (_: ArithmeticException) {
        null
    }

    private fun subtractExact(a: Amount, b: Amount): Amount? = try {
        Amount(Math.subtractExact(a.value, b.value))
    } catch (_: ArithmeticException) {
        null
    }

    private fun negateExactOrNull(value: Long): Long? = try {
        Math.negateExact(value)
    } catch (_: ArithmeticException) {
        null
    }

    private fun sumExact(amounts: List<Amount>): Amount? {
        var total = 0L
        for (amount in amounts) {
            total = try {
                Math.addExact(total, amount.value)
            } catch (_: ArithmeticException) {
                return null
            }
        }
        return Amount(total)
    }
}
