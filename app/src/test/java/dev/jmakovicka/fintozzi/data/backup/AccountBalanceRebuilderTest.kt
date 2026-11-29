package dev.jmakovicka.fintozzi.data.backup

import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.RunningBalance
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import kotlin.time.Instant

class AccountBalanceRebuilderTest {

    private val currencyId = CurrencyId(1)
    private val cash = Account(
        id = AccountId(1),
        title = "Cash",
        creationDatetime = Instant.fromEpochMilliseconds(1000),
        currencyId = currencyId,
        totalAmount = Amount(999_999), // stale value that must be recalculated
    )
    private val bank = Account(
        id = AccountId(2),
        title = "Bank",
        creationDatetime = Instant.fromEpochMilliseconds(1000),
        currencyId = currencyId,
    )
    private val unused = Account(
        id = AccountId(3),
        title = "Unused",
        creationDatetime = Instant.fromEpochMilliseconds(1000),
        currencyId = currencyId,
        totalAmount = Amount(1234),
        lastTransactionDatetime = Instant.fromEpochMilliseconds(5000),
    )

    @Test
    fun `rebuilds balances for regular expenses, transfers, splits, and self-transfers while ignoring templates`() {
        val t1 = Instant.fromEpochMilliseconds(10_000)
        val t2 = Instant.fromEpochMilliseconds(20_000)
        val t3 = Instant.fromEpochMilliseconds(30_000)
        val t4 = Instant.fromEpochMilliseconds(30_000) // same timestamp as t3

        val transactions = listOf(
            // Opening income on Cash: +10000
            Transaction(
                id = TransactionId(1),
                fromAccountId = cash.id,
                fromAmount = Amount(10_000),
                datetime = t1,
            ),
            // Transfer Cash -> Bank: -3000 / +3000
            Transaction(
                id = TransactionId(2),
                fromAccountId = cash.id,
                toAccountId = bank.id,
                fromAmount = Amount(-3_000),
                toAmount = Amount(3_000),
                datetime = t2,
            ),
            // Split parent on Cash (-2000) with expense child (-1500) and transfer child (-500 -> Bank +500)
            Transaction(
                id = TransactionId(3),
                fromAccountId = cash.id,
                fromAmount = Amount(-2_000),
                isSplitParent = true,
                datetime = t3,
            ),
            Transaction(
                id = TransactionId(4),
                fromAccountId = cash.id,
                fromAmount = Amount(-1_500),
                parentId = TransactionId(3),
                datetime = t3,
            ),
            Transaction(
                id = TransactionId(5),
                fromAccountId = cash.id,
                toAccountId = bank.id,
                fromAmount = Amount(-500),
                toAmount = Amount(500),
                parentId = TransactionId(3),
                datetime = t3,
            ),
            // Self-transfer on Bank at same timestamp t4 (id=6 > id=5): net -100
            Transaction(
                id = TransactionId(6),
                fromAccountId = bank.id,
                toAccountId = bank.id,
                fromAmount = Amount(-500),
                toAmount = Amount(400),
                datetime = t4,
            ),
            // Template & scheduled must be ignored
            Transaction(
                id = TransactionId(7),
                fromAccountId = cash.id,
                fromAmount = Amount(-99_999),
                type = TransactionType.TEMPLATE,
                datetime = Instant.fromEpochMilliseconds(40_000),
            ),
            Transaction(
                id = TransactionId(8),
                fromAccountId = bank.id,
                fromAmount = Amount(-88_888),
                type = TransactionType.SCHEDULED,
                datetime = Instant.fromEpochMilliseconds(50_000),
            ),
        )

        val rebuilt = AccountBalanceRebuilder.rebuild(listOf(cash, bank, unused), transactions)
        val byId = rebuilt.accounts.associateBy { it.id }

        // Cash: 10000 - 3000 - 2000 = 5000
        assertEquals(Amount(5_000L), byId[cash.id]?.totalAmount)
        assertEquals(t3, byId[cash.id]?.lastTransactionDatetime)

        // Bank: +3000 + 500 - 100 = 3400
        assertEquals(Amount(3_400L), byId[bank.id]?.totalAmount)
        assertEquals(t4, byId[bank.id]?.lastTransactionDatetime)

        // Unused account reset to 0 / null
        assertEquals(Amount.ZERO, byId[unused.id]?.totalAmount)
        assertNull(byId[unused.id]?.lastTransactionDatetime)

        val cashBalances = rebuilt.runningBalances.filter { it.accountId == cash.id }
        assertEquals(
            listOf(
                RunningBalance(cash.id, TransactionId(1), t1, Amount(10_000)),
                RunningBalance(cash.id, TransactionId(2), t2, Amount(7_000)),
                RunningBalance(cash.id, TransactionId(3), t3, Amount(5_000)),
            ),
            cashBalances,
        )

        val bankBalances = rebuilt.runningBalances.filter { it.accountId == bank.id }
        assertEquals(
            listOf(
                RunningBalance(bank.id, TransactionId(2), t2, Amount(3_000)),
                RunningBalance(bank.id, TransactionId(5), t3, Amount(3_500)),
                RunningBalance(bank.id, TransactionId(6), t4, Amount(3_400)),
            ),
            bankBalances,
        )
    }

    @Test
    fun `rebuilds balances for transfer-in splits without double-counting parent or omitting source`() {
        val t1 = Instant.fromEpochMilliseconds(10_000)
        val t2 = Instant.fromEpochMilliseconds(20_000)

        val transactions = listOf(
            // Opening balances: Cash +1000, Bank +5000
            Transaction(
                id = TransactionId(1),
                fromAccountId = cash.id,
                fromAmount = Amount(1_000),
                datetime = t1,
            ),
            Transaction(
                id = TransactionId(2),
                fromAccountId = bank.id,
                fromAmount = Amount(5_000),
                datetime = t1,
            ),
            // Split parent on Cash (+1500) = +1000 category income + +500 transfer-in from Bank (-500)
            Transaction(
                id = TransactionId(3),
                fromAccountId = cash.id,
                fromAmount = Amount(1_500),
                isSplitParent = true,
                datetime = t2,
            ),
            Transaction(
                id = TransactionId(4),
                fromAccountId = cash.id,
                fromAmount = Amount(1_000),
                parentId = TransactionId(3),
                datetime = t2,
            ),
            // Transfer-in split child: fromAccountId = Bank, toAccountId = Cash (parent's account)
            Transaction(
                id = TransactionId(5),
                fromAccountId = bank.id,
                toAccountId = cash.id,
                fromAmount = Amount(-500),
                toAmount = Amount(500),
                parentId = TransactionId(3),
                datetime = t2,
            ),
        )

        val rebuilt = AccountBalanceRebuilder.rebuild(listOf(cash, bank), transactions)
        val byId = rebuilt.accounts.associateBy { it.id }

        // Cash: 1000 + 1500 = 2500 (NOT 3000!)
        assertEquals(Amount(2_500L), byId[cash.id]?.totalAmount)
        // Bank: 5000 - 500 = 4500 (source leg applied!)
        assertEquals(Amount(4_500L), byId[bank.id]?.totalAmount)

        assertEquals(
            listOf(
                RunningBalance(cash.id, TransactionId(1), t1, Amount(1_000)),
                RunningBalance(cash.id, TransactionId(3), t2, Amount(2_500)),
            ),
            rebuilt.runningBalances.filter { it.accountId == cash.id },
        )
        assertEquals(
            listOf(
                RunningBalance(bank.id, TransactionId(2), t1, Amount(5_000)),
                RunningBalance(bank.id, TransactionId(5), t2, Amount(4_500)),
            ),
            rebuilt.runningBalances.filter { it.accountId == bank.id },
        )
    }
}
