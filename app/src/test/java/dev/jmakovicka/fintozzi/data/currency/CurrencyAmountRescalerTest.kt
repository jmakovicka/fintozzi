package dev.jmakovicka.fintozzi.data.currency

import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.AccountType
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Budget
import dev.jmakovicka.fintozzi.db.entities.BudgetId
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import dev.jmakovicka.fintozzi.db.entities.sumOfAmount
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Instant

class CurrencyAmountRescalerTest {

    private val eurId = CurrencyId(1)
    private val usdId = CurrencyId(2)
    private val t1 = Instant.fromEpochMilliseconds(1_700_000_001_000L)
    private val t2 = Instant.fromEpochMilliseconds(1_700_000_002_000L)
    private val t3 = Instant.fromEpochMilliseconds(1_700_000_003_000L)

    private fun account(
        id: Long,
        currencyId: CurrencyId,
        totalLimit: Long = 0L,
        totalAmount: Long = 0L,
    ) = Account(
        id = AccountId(id),
        title = "Account $id",
        creationDatetime = t1,
        currencyId = currencyId,
        type = AccountType.CREDIT_CARD,
        totalLimit = Amount(totalLimit),
        totalAmount = Amount(totalAmount),
    )

    @Test
    fun `upscaling currency rescales transactions, limits, budgets, templates, and rebuilds running balances`() {
        val eurChecking = account(id = 1, currencyId = eurId, totalLimit = 50_000L)
        val eurSavings = account(id = 2, currencyId = eurId, totalLimit = 0L)
        val usdWallet = account(id = 3, currencyId = usdId, totalLimit = 20_000L)

        val regularExpense = Transaction(
            id = TransactionId(1),
            fromAccountId = eurChecking.id,
            fromAmount = Amount(-1_234L), // -12.34 EUR
            datetime = t1,
        )
        val crossCurrencyTransfer = Transaction(
            id = TransactionId(2),
            fromAccountId = eurChecking.id,
            toAccountId = usdWallet.id,
            fromAmount = Amount(-10_000L), // -100.00 EUR
            toAmount = Amount(11_000L), // +110.00 USD (unchanged)
            datetime = t2,
        )
        val usdExpenseWithOriginalEur = Transaction(
            id = TransactionId(3),
            fromAccountId = usdWallet.id,
            fromAmount = Amount(-5_500L), // -55.00 USD (unchanged)
            originalCurrencyId = eurId,
            originalFromAmount = Amount(-5_000L), // -50.00 EUR -> -50_000
            datetime = t2,
        )
        val sameCurrencyTransfer = Transaction(
            id = TransactionId(4),
            fromAccountId = eurChecking.id,
            toAccountId = eurSavings.id,
            fromAmount = Amount(-2_500L),
            toAmount = Amount(2_500L),
            datetime = t3,
        )
        val templateTx = Transaction(
            id = TransactionId(5),
            fromAccountId = eurChecking.id,
            fromAmount = Amount(-999L),
            datetime = t3,
            type = TransactionType.TEMPLATE,
        )
        val unrelatedUsdTx = Transaction(
            id = TransactionId(6),
            fromAccountId = usdWallet.id,
            fromAmount = Amount(-777L),
            datetime = t3,
        )

        val eurCurrencyBudget = Budget(
            id = BudgetId(1),
            title = "EUR Budget",
            budgetCurrencyId = eurId,
            amount = Amount(100_000L),
        )
        val eurAccountBudget = Budget(
            id = BudgetId(2),
            title = "Checking Budget",
            budgetAccountId = eurChecking.id,
            amount = Amount(40_000L),
        )
        val eurLegacyBudget = Budget(
            id = BudgetId(3),
            title = "Legacy EUR Budget",
            currencyId = eurId,
            amount = Amount(25_000L),
        )
        val usdBudget = Budget(
            id = BudgetId(4),
            title = "USD Budget",
            budgetCurrencyId = usdId,
            amount = Amount(80_000L),
        )

        val result = CurrencyAmountRescaler.rescaleForCurrencyEdit(
            currencyId = eurId,
            fromDecimals = 2,
            toDecimals = 3,
            accounts = listOf(eurChecking, eurSavings, usdWallet),
            transactions = listOf(
                regularExpense,
                crossCurrencyTransfer,
                usdExpenseWithOriginalEur,
                sameCurrencyTransfer,
                templateTx,
                unrelatedUsdTx,
            ),
            budgets = listOf(eurCurrencyBudget, eurAccountBudget, eurLegacyBudget, usdBudget),
        )

        val success = assertInstanceOf(CurrencyRescaleResult.Success::class.java, result)

        // Only EUR accounts returned, with rescaled limits and rebuilt totals
        assertEquals(setOf(eurChecking.id, eurSavings.id), success.updatedAccounts.map { it.id }.toSet())
        val updatedChecking = success.updatedAccounts.first { it.id == eurChecking.id }
        val updatedSavings = success.updatedAccounts.first { it.id == eurSavings.id }
        assertEquals(Amount(500_000L), updatedChecking.totalLimit)
        assertEquals(Amount(-137_340L), updatedChecking.totalAmount) // -12340 - 100000 - 25000 (template excluded)
        assertEquals(Amount(25_000L), updatedSavings.totalAmount)

        // Check updated transactions (unrelated USD tx omitted)
        val txById = success.updatedTransactions.associateBy { it.id }
        assertEquals(5, txById.size)
        assertEquals(Amount(-12_340L), txById.getValue(TransactionId(1)).fromAmount)
        assertEquals(Amount(-100_000L), txById.getValue(TransactionId(2)).fromAmount)
        assertEquals(Amount(11_000L), txById.getValue(TransactionId(2)).toAmount)
        assertEquals(Amount(-5_500L), txById.getValue(TransactionId(3)).fromAmount)
        assertEquals(Amount(-50_000L), txById.getValue(TransactionId(3)).originalFromAmount)
        assertEquals(Amount(-25_000L), txById.getValue(TransactionId(4)).fromAmount)
        assertEquals(Amount(25_000L), txById.getValue(TransactionId(4)).toAmount)
        assertEquals(Amount(-9_990L), txById.getValue(TransactionId(5)).fromAmount)

        // Check updated budgets (USD budget untouched)
        val budgetById = success.updatedBudgets.associateBy { it.id }
        assertEquals(3, budgetById.size)
        assertEquals(Amount(1_000_000L), budgetById.getValue(BudgetId(1)).amount)
        assertEquals(Amount(400_000L), budgetById.getValue(BudgetId(2)).amount)
        assertEquals(Amount(250_000L), budgetById.getValue(BudgetId(3)).amount)

        // Running balances for checking & savings match
        val checkingBalances = success.rebuiltRunningBalances
            .filter { it.accountId == eurChecking.id }
            .map { it.balance }
        assertEquals(
            listOf(Amount(-12_340L), Amount(-112_340L), Amount(-137_340L)),
            checkingBalances,
        )
        val savingsBalances = success.rebuiltRunningBalances
            .filter { it.accountId == eurSavings.id }
            .map { it.balance }
        assertEquals(listOf(Amount(25_000L)), savingsBalances)
    }

    @Test
    fun `downscaling reconciles split children and keeps same-currency split transfer balanced`() {
        val checking = account(id = 1, currencyId = eurId)
        val savings = account(id = 2, currencyId = eurId)

        // Parent = -1.00 EUR; children = -0.34, -0.33, -0.33 (sum == -1.00)
        // Downscale 2 -> 0: parent -> -1, children independently round to 0, 0, 0 -> last child adjusted to -1.
        val parent1 = Transaction(
            id = TransactionId(10),
            fromAccountId = checking.id,
            fromAmount = Amount(-100L),
            datetime = t1,
            isSplitParent = true,
        )
        val child1a = Transaction(
            id = TransactionId(11),
            parentId = parent1.id,
            fromAccountId = checking.id,
            fromAmount = Amount(-34L),
            datetime = t1,
        )
        val child1b = Transaction(
            id = TransactionId(12),
            parentId = parent1.id,
            fromAccountId = checking.id,
            fromAmount = Amount(-33L),
            datetime = t1,
        )
        val child1c = Transaction(
            id = TransactionId(13),
            parentId = parent1.id,
            fromAccountId = checking.id,
            fromAmount = Amount(-33L),
            datetime = t1,
        )

        // Parent2 = -1.00 EUR; child2a = -0.50 (expense -> -1), child2b = -0.50 transfer to savings (+0.50 -> +1)
        // Sum of children after rounding = -2 vs parent -1 -> diff = +1 -> child2b adjusted to 0 and toAmount = 0!
        val parent2 = Transaction(
            id = TransactionId(20),
            fromAccountId = checking.id,
            fromAmount = Amount(-100L),
            datetime = t2,
            isSplitParent = true,
        )
        val child2a = Transaction(
            id = TransactionId(21),
            parentId = parent2.id,
            fromAccountId = checking.id,
            fromAmount = Amount(-50L),
            datetime = t2,
        )
        val child2b = Transaction(
            id = TransactionId(22),
            parentId = parent2.id,
            fromAccountId = checking.id,
            toAccountId = savings.id,
            fromAmount = Amount(-50L),
            toAmount = Amount(50L),
            datetime = t2,
        )

        val result = CurrencyAmountRescaler.rescaleForCurrencyEdit(
            currencyId = eurId,
            fromDecimals = 2,
            toDecimals = 0,
            accounts = listOf(checking, savings),
            transactions = listOf(parent1, child1a, child1b, child1c, parent2, child2a, child2b),
            budgets = emptyList(),
        )

        val success = assertInstanceOf(CurrencyRescaleResult.Success::class.java, result)
        val txById = success.updatedTransactions.associateBy { it.id }

        val p1 = txById.getValue(parent1.id)
        val c1 = listOf(child1a.id, child1b.id, child1c.id).map { txById.getValue(it) }
        assertEquals(Amount(-1L), p1.fromAmount)
        assertEquals(p1.fromAmount, c1.sumOfAmount { it.fromAmount })
        assertEquals(Amount(-1L), txById.getValue(child1c.id).fromAmount)

        val p2 = txById.getValue(parent2.id)
        val c2a = txById.getValue(child2a.id)
        val c2b = txById.getValue(child2b.id)
        assertEquals(Amount(-1L), p2.fromAmount)
        assertEquals(p2.fromAmount, c2a.fromAmount + c2b.fromAmount)
        assertEquals(Amount.ZERO, c2b.fromAmount)
        assertEquals(Amount.ZERO, c2b.toAmount)

        val updatedSavings = success.updatedAccounts.first { it.id == savings.id }
        assertEquals(Amount.ZERO, updatedSavings.totalAmount)
    }

    @Test
    fun `downscaling reconciles multi-currency split originalFromAmount`() {
        val eurAccount = account(id = 1, currencyId = eurId)
        val parent = Transaction(
            id = TransactionId(30),
            fromAccountId = eurAccount.id,
            fromAmount = Amount(-100L),
            originalCurrencyId = usdId,
            originalFromAmount = Amount(-110L), // -1.10 USD -> -1 USD
            datetime = t1,
            isSplitParent = true,
        )
        val child1 = Transaction(
            id = TransactionId(31),
            parentId = parent.id,
            fromAccountId = eurAccount.id,
            fromAmount = Amount(-50L),
            originalCurrencyId = usdId,
            originalFromAmount = Amount(-55L), // -0.55 USD -> -1 USD
            datetime = t1,
        )
        val child2 = Transaction(
            id = TransactionId(32),
            parentId = parent.id,
            fromAccountId = eurAccount.id,
            fromAmount = Amount(-50L),
            originalCurrencyId = usdId,
            originalFromAmount = Amount(-55L), // -0.55 USD -> -1 USD, adjusted to 0 USD
            datetime = t1,
        )

        val result = CurrencyAmountRescaler.rescaleForCurrencyEdit(
            currencyId = usdId,
            fromDecimals = 2,
            toDecimals = 0,
            accounts = listOf(eurAccount),
            transactions = listOf(parent, child1, child2),
            budgets = emptyList(),
        )

        val success = assertInstanceOf(CurrencyRescaleResult.Success::class.java, result)
        val txById = success.updatedTransactions.associateBy { it.id }
        assertEquals(Amount(-1L), txById.getValue(parent.id).originalFromAmount)
        assertEquals(Amount(-1L), txById.getValue(child1.id).originalFromAmount)
        assertEquals(Amount.ZERO, txById.getValue(child2.id).originalFromAmount)
        // EUR fromAmounts untouched
        assertEquals(Amount(-100L), txById.getValue(parent.id).fromAmount)
        assertTrue(success.updatedAccounts.isEmpty())
    }

    @Test
    fun `upscaling detects single-amount overflow and running-balance sum overflow`() {
        val eurAccount = account(id = 1, currencyId = eurId)

        // Single transaction overflow
        val hugeTx = Transaction(
            id = TransactionId(1),
            fromAccountId = eurAccount.id,
            fromAmount = Amount(Long.MAX_VALUE / 2),
            datetime = t1,
        )
        val singleOverflow = CurrencyAmountRescaler.rescaleForCurrencyEdit(
            currencyId = eurId,
            fromDecimals = 2,
            toDecimals = 3,
            accounts = listOf(eurAccount),
            transactions = listOf(hugeTx),
            budgets = emptyList(),
        )
        assertEquals(CurrencyRescaleResult.Overflow, singleOverflow)

        // Running-balance sum overflow (each individual amount fits after *10, but sum exceeds Long.MAX_VALUE)
        val halfMaxAtScale2 = Long.MAX_VALUE / 15 // *10 = ~6.1e18 (fits), 2x = ~1.23e19 (overflows Long)
        val txA = Transaction(
            id = TransactionId(10),
            fromAccountId = eurAccount.id,
            fromAmount = Amount(halfMaxAtScale2),
            datetime = t1,
        )
        val txB = Transaction(
            id = TransactionId(11),
            fromAccountId = eurAccount.id,
            fromAmount = Amount(halfMaxAtScale2),
            datetime = t2,
        )
        val sumOverflow = CurrencyAmountRescaler.rescaleForCurrencyEdit(
            currencyId = eurId,
            fromDecimals = 2,
            toDecimals = 3,
            accounts = listOf(eurAccount),
            transactions = listOf(txA, txB),
            budgets = emptyList(),
        )
        assertEquals(CurrencyRescaleResult.Overflow, sumOverflow)
    }

    @Test
    fun `downscaling reconciles transfer-in split toAmount and equal-opposite fromAmount and rebuilds balances`() {
        val eurAccount = account(id = 1, currencyId = eurId)
        val eurAccount2 = account(id = 2, currencyId = eurId)
        // At 3 decimals: parent on eurAccount = +1.000 EUR (1000)
        //   child 1 (category): +0.333 EUR (333)
        //   child 2 (category): +0.333 EUR (333)
        //   child 3 (transfer-in eurAccount2 -> eurAccount): fromAmount = -334, toAmount = +334
        // Downscaling 3 -> 2 decimals:
        //   parent: 1000 -> 100
        //   child 1: 333 -> 33, child 2: 333 -> 33, child 3: 334 -> 33 (sum = 99, diff = +1)
        //   last child (id=33, transfer-in) must adjust toAmount: 33 -> 34 and equal-opposite fromAmount: -33 -> -34
        val parent = Transaction(
            id = TransactionId(30),
            fromAccountId = eurAccount.id,
            fromAmount = Amount(1_000L),
            isSplitParent = true,
            datetime = t1,
        )
        val child1 = Transaction(
            id = TransactionId(31),
            fromAccountId = eurAccount.id,
            fromAmount = Amount(333L),
            parentId = parent.id,
            datetime = t1,
        )
        val child2 = Transaction(
            id = TransactionId(32),
            fromAccountId = eurAccount.id,
            fromAmount = Amount(333L),
            parentId = parent.id,
            datetime = t1,
        )
        val transferInChild = Transaction(
            id = TransactionId(33),
            fromAccountId = eurAccount2.id,
            toAccountId = eurAccount.id,
            fromAmount = Amount(-334L),
            toAmount = Amount(334L),
            parentId = parent.id,
            datetime = t1,
        )

        val result = CurrencyAmountRescaler.rescaleForCurrencyEdit(
            currencyId = eurId,
            fromDecimals = 3,
            toDecimals = 2,
            accounts = listOf(eurAccount, eurAccount2),
            transactions = listOf(parent, child1, child2, transferInChild),
            budgets = emptyList(),
        )
        assertTrue(result is CurrencyRescaleResult.Success)
        val success = result as CurrencyRescaleResult.Success
        val txById = success.updatedTransactions.associateBy { it.id }

        assertEquals(Amount(100L), txById[parent.id]!!.fromAmount)
        assertEquals(Amount(33L), txById[child1.id]!!.fromAmount)
        assertEquals(Amount(33L), txById[child2.id]!!.fromAmount)
        assertEquals(Amount(-34L), txById[transferInChild.id]!!.fromAmount)
        assertEquals(Amount(34L), txById[transferInChild.id]!!.toAmount)

        val accountsById = success.updatedAccounts.associateBy { it.id }
        assertEquals(Amount(100L), accountsById[eurAccount.id]!!.totalAmount)
        assertEquals(Amount(-34L), accountsById[eurAccount2.id]!!.totalAmount)
    }
}
