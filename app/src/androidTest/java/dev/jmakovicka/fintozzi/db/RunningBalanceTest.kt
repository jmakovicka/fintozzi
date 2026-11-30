package dev.jmakovicka.fintozzi.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.BlotterDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.RunningBalanceDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import dev.jmakovicka.fintozzi.di.AppModule
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import javax.inject.Inject
import kotlin.time.Instant

@RunWith(AndroidJUnit4::class)
@HiltAndroidTest
@UninstallModules(AppModule::class)
class RunningBalanceTest {

    @get:Rule
    var hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var db: MainDatabase
    @Inject
    lateinit var currencyDao: CurrencyDao
    @Inject
    lateinit var accountDao: AccountDao
    @Inject
    lateinit var categoryDao: CategoryDao
    @Inject
    lateinit var runningBalanceDao: RunningBalanceDao
    @Inject
    lateinit var transactionDao: TransactionDao
    @Inject
    lateinit var blotterDao: BlotterDao

    private lateinit var accountIds: Map<String, AccountId>
    private lateinit var currencyIds: Map<String, CurrencyId>
    private lateinit var categoryIds: Map<String, CategoryId>

    private suspend fun assertFromAccountBalanceForTransaction(
        transaction: Transaction, expectedBalance: Long
    ) {
        assertEquals(
            Amount(expectedBalance), transactionDao.getAccountRunningBalance(
                transaction.fromAccountId, transaction.datetime, transaction.id
            )
        )
    }

    private suspend fun assertToAccountBalanceForTransaction(
        transaction: Transaction, expectedBalance: Long
    ) {
        assertEquals(
            Amount(expectedBalance), transactionDao.getAccountRunningBalance(
                transaction.toAccountId!!, transaction.datetime, transaction.id
            )
        )
    }

    private suspend fun assertAccountFinalBalance(accountName: String, expectedBalance: Long) {
        val accountId = requireNotNull(accountIds[accountName]) { "Account $accountName not found" }
        assertEquals(Amount(expectedBalance), runningBalanceDao.getLastAccountRunningBalance(accountId))
        assertEquals(Amount(expectedBalance), accountDao.getTotalAmountForAccount(accountId))
    }

    /**
     * Verifies both ledgers for [accountName] agree completely:
     * 1. Every regular transaction affecting the account has exactly one `RunningBalance` row
     *    in `(datetime, transactionId)` order with the exact cumulative sum.
     * 2. No extra/orphaned `RunningBalance` rows exist for the account.
     * 3. `Account.totalAmount`, the last `RunningBalance` row, and `Account.lastTransactionDatetime`
     *    all match the recomputed ledger.
     */
    private suspend fun assertAccountBooksAgree(accountName: String, expectedTotal: Long) {
        val accountId = requireNotNull(accountIds[accountName]) { "Account $accountName not found" }
        val expectedAmount = Amount(expectedTotal)

        val allTransactions = transactionDao.getAll()
        val parentFromAccountById = allTransactions
            .filter { it.parentId == null }
            .associate { it.id to it.fromAccountId }
        val expectedEntries = allTransactions
            .asSequence()
            .filter { it.type == TransactionType.REGULAR }
            .mapNotNull { tx ->
                if (tx.parentId == null) {
                    when {
                        tx.fromAccountId == accountId && tx.toAccountId == accountId ->
                            Triple(tx.id, tx.datetime, tx.fromAmount + tx.toAmount)
                        tx.fromAccountId == accountId ->
                            Triple(tx.id, tx.datetime, tx.fromAmount)
                        tx.toAccountId == accountId ->
                            Triple(tx.id, tx.datetime, tx.toAmount)
                        else -> null
                    }
                } else {
                    val parentAccountId = parentFromAccountById[tx.parentId] ?: tx.fromAccountId
                    if (dev.jmakovicka.fintozzi.db.entities.SplitTransactionRules.isTransferInSplit(tx, parentAccountId)) {
                        if (tx.fromAccountId == accountId) Triple(tx.id, tx.datetime, tx.fromAmount) else null
                    } else {
                        if (tx.toAccountId == accountId) Triple(tx.id, tx.datetime, tx.toAmount) else null
                    }
                }
            }
            .sortedWith(compareBy<Triple<TransactionId, Instant, Amount>> { it.second }.thenBy { it.first.value })
            .toList()

        val actualRows = runningBalanceDao.getAll()
            .filter { it.accountId == accountId }
            .sortedWith(compareBy({ it.datetime }, { it.transactionId.value }))

        assertEquals(
            "$accountName: RunningBalance row count should match affecting transactions",
            expectedEntries.size,
            actualRows.size,
        )

        var runningSum = Amount.ZERO
        for (i in expectedEntries.indices) {
            val (txId, dt, delta) = expectedEntries[i]
            val row = actualRows[i]
            runningSum += delta
            assertEquals("$accountName: row $i transactionId", txId, row.transactionId)
            assertEquals("$accountName: row $i datetime", dt, row.datetime)
            assertEquals("$accountName: row $i running balance", runningSum, row.balance)
        }

        assertEquals("$accountName: recomputed total", expectedAmount, runningSum)
        assertEquals("$accountName: Account.totalAmount", expectedAmount, accountDao.getTotalAmountForAccount(accountId))
        if (expectedEntries.isNotEmpty()) {
            assertEquals(
                "$accountName: last RunningBalance row",
                expectedAmount,
                runningBalanceDao.getLastAccountRunningBalance(accountId),
            )
            assertEquals(
                "$accountName: lastTransactionDatetime",
                expectedEntries.last().second,
                accountDao.getLastTransactionDatetimeForAccount(accountId),
            )
        }
    }

    private suspend fun assertLastTransactionDatetime(accountName: String, expectedDatetime: Instant) {
        val accountId = requireNotNull(accountIds[accountName]) { "Account $accountName not found" }
        assertEquals(
            expectedDatetime,
            accountDao.getLastTransactionDatetimeForAccount(accountId)
        )
    }

    @Before
    fun createDb() = runBlocking {
        hiltRule.inject()

        currencyIds = createCurrencies(
            currencyDao, listOf(
                Currency(
                    title = "Singapore Dollar",
                    name = "SGD",
                    symbol = "S$"
                )
            )
        )

        accountIds = createAccounts(
            accountDao,
            mapOf("Cash1" to "SGD", "Cash2" to "SGD", "Cash3" to "SGD"),
            currencyIds
        )

        categoryIds = createDefaultCategories(categoryDao)
    }

    @After
    @Throws(IOException::class)
    fun closeDb() {
        db.close()
    }

    @Test
    fun `should update running balance for single account`() = runBlocking {
        val t1 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!, fromAmount = Amount(1000)
            )
        )
        val t2 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!, fromAmount = Amount(1234)
            )
        )
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(t2, 2234)
        assertAccountFinalBalance("Cash1", 2234)
    }

    @Test
    fun `should update running balance for single account with transactions having exactly the same datetime`() = runBlocking {
        val dt = Instant.parse("2025-01-01T00:00:00Z")
        val t1 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!, fromAmount = Amount(1000), datetime = dt
            )
        )
        val t2 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!, fromAmount = Amount(2000), datetime = dt
            )
        )
        val t3 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!, fromAmount = Amount(3000), datetime = dt
            )
        )
        val t4 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!, fromAmount = Amount(4000), datetime = dt
            )
        )
        val t5 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!, fromAmount = Amount(5000), datetime = dt
            )
        )
        assertAccountFinalBalance("Cash1", 15000)
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(t2, 3000)
        assertFromAccountBalanceForTransaction(t3, 6000)
        assertFromAccountBalanceForTransaction(t4, 10000)
        assertFromAccountBalanceForTransaction(t5, 15000)
    }

    @Test
    fun `should not duplicate running balance with splits`() = runBlocking {
        // add new transaction before split
        val t1 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!, fromAmount = Amount(2000)
            )
        )
        // insert new split
        val t2 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!, fromAmount = Amount(1000)
            ), listOf(
                Transaction(
                    fromAccountId = accountIds["Cash1"]!!, fromAmount = Amount(600), categoryId = categoryIds["A"]
                ), Transaction(
                    fromAccountId = accountIds["Cash1"]!!, fromAmount = Amount(400), categoryId = categoryIds["B"]
                )
            )
        )
        assertFromAccountBalanceForTransaction(t1, 2000)
        assertFromAccountBalanceForTransaction(t2, 3000)
        assertAccountFinalBalance("Cash1", 3000)
        // add new transaction after split
        val t3 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!, fromAmount = Amount(-1500)
            )
        )
        assertFromAccountBalanceForTransaction(t1, 2000)
        assertFromAccountBalanceForTransaction(t2, 3000)
        assertFromAccountBalanceForTransaction(t3, 1500)
        assertAccountFinalBalance("Cash1", 1500)
    }

    @Test
    fun `should update running balance for two accounts`() = runBlocking {
        val t1 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!, fromAmount = Amount(1000)
            )
        )
        val t2 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash2"]!!, fromAmount = Amount(2000)
            )
        )
        val t3 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-500),
                toAccountId = accountIds["Cash2"]!!,
                toAmount = Amount(500)
            )
        )
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(t2, 2000)
        assertFromAccountBalanceForTransaction(t3, 500)
        assertToAccountBalanceForTransaction(t3, 2500)
        assertAccountFinalBalance("Cash1", 500)
        assertAccountFinalBalance("Cash2", 2500)
    }

    @Test
    fun `should update running balance for account which has transfer to the same account`() = runBlocking {
        val t1 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!, fromAmount = Amount(1000)
            )
        )
        val t2 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash2"]!!, fromAmount = Amount(2000)
            )
        )
        val t3 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-500),
                toAccountId = accountIds["Cash1"]!!,
                toAmount = Amount(500)
            )
        )
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(t2, 2000)
        // Original unit test returns balance = 0 for transaction3
        // DatabaseAdapter.rebuildRunningBalanceForAccount mentions
        // "weird bug when a transfer is done from an account to the same account"
        assertFromAccountBalanceForTransaction(t3, 1000)
        assertAccountFinalBalance("Cash1", 1000)
        assertAccountFinalBalance("Cash2", 2000)

        val t4 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!, fromAmount = Amount(700)
            )
        )
        assertFromAccountBalanceForTransaction(t4, 1700)
        assertAccountFinalBalance("Cash1", 1700)
        transactionDao.deleteTransaction(t3)
        assertFromAccountBalanceForTransaction(t4, 1700)
        assertAccountFinalBalance("Cash1", 1700)
    }

    @Test
    fun `should update running balance for two accounts with transfer split`() = runBlocking {
        val t1 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!, fromAmount = Amount(1000)
            )
        )
        val t2 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash2"]!!, fromAmount = Amount(2000)
            )
        )
        val t3 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!, fromAmount = Amount(-100)
            ), listOf(
                Transaction(
                    fromAccountId = accountIds["Cash1"]!!,
                    fromAmount = Amount(-100),
                    toAccountId = accountIds["Cash2"]!!,
                    toAmount = Amount(50)
                )
            )
        )
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(t2, 2000)
        assertFromAccountBalanceForTransaction(t3, 900)
        val splits = transactionDao.getSplitsForTransaction(t3.id)
        assertEquals(1, splits.size)
        // running balance is attached to the split, not to the parent transaction!
        assertToAccountBalanceForTransaction(splits[0], 2050)
        assertAccountFinalBalance("Cash1", 900)
        assertAccountFinalBalance("Cash2", 2050)
    }

    @Test
    fun `should update running balance for two accounts with transfer split with multiple transfers`() = runBlocking {
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!, fromAmount = Amount(2000)
            )
        )
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash2"]!!, fromAmount = Amount(3000)
            )
        )
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash3"]!!, fromAmount = Amount(4000)
            )
        )
        val t4 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!, fromAmount = Amount(-1000)
            ), listOf(
                Transaction(
                    fromAccountId = accountIds["Cash1"]!!,
                    fromAmount = Amount(-100),
                    toAccountId = accountIds["Cash2"]!!,
                    toAmount = Amount(50)
                ),
                Transaction(
                    fromAccountId = accountIds["Cash1"]!!,
                    fromAmount = Amount(-200),
                    toAccountId = accountIds["Cash2"]!!,
                    toAmount = Amount(60)
                ),
                Transaction(
                    fromAccountId = accountIds["Cash1"]!!,
                    fromAmount = Amount(-300),
                    toAccountId = accountIds["Cash2"]!!,
                    toAmount = Amount(70)
                ),
                Transaction(
                    fromAccountId = accountIds["Cash1"]!!,
                    fromAmount = Amount(-100),
                    toAccountId = accountIds["Cash3"]!!,
                    toAmount = Amount(80)
                ),
                Transaction(
                    fromAccountId = accountIds["Cash1"]!!,
                    fromAmount = Amount(-300),
                    toAccountId = accountIds["Cash3"]!!,
                    toAmount = Amount(90)
                ),
            )
        )
        assertAccountFinalBalance("Cash1", 1000)
        assertAccountFinalBalance("Cash2", 3180)
        assertAccountFinalBalance("Cash3", 4170)
        val splits = transactionDao.getSplitsForTransaction(t4.id)
        assertEquals(5, splits.size)
        assertToAccountBalanceForTransaction(splits[0], 3050)
        assertToAccountBalanceForTransaction(splits[1], 3110)
        assertToAccountBalanceForTransaction(splits[2], 3180)
        assertToAccountBalanceForTransaction(splits[3], 4080)
        assertToAccountBalanceForTransaction(splits[4], 4170)
    }

    @Test
    fun `should update running balance for two accounts when updating transfer split`() = runBlocking {
        val datetime1 = Instant.parse("2025-01-01T00:00:00.000Z")
        val datetime2 = Instant.parse("2025-01-01T00:00:00.001Z")
        val datetime3 = Instant.parse("2025-01-01T00:00:00.002Z")
        val t1 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!, fromAmount = Amount(1000), datetime = datetime1
            )
        )
        val t2 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash2"]!!, fromAmount = Amount(2000), datetime = datetime1
            )
        )
        val t3 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!, fromAmount = Amount(-100), datetime = datetime2
            ), listOf(
                Transaction(
                    fromAccountId = accountIds["Cash1"]!!,
                    fromAmount = Amount(-100),
                    toAccountId = accountIds["Cash2"]!!,
                    toAmount = Amount(50),
                    datetime = datetime2
                )
            )
        )
        val t4 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!, fromAmount = Amount(-100), datetime = datetime3
            )
        )
        val t5 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash2"]!!, fromAmount = Amount(-100), datetime = datetime3
            )
        )
        assertAccountFinalBalance("Cash1", 800)
        assertAccountFinalBalance("Cash2", 1950)
        // update split -100 -> +50 >>> -200 -> +100
        val splits = transactionDao.getSplitsForTransaction(t3.id)
        transactionDao.upsertTransaction(
            t3.copy(fromAmount = Amount(-200)),
            listOf(splits[0].copy(fromAmount = Amount(-200), toAmount = Amount(100)))
        )
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(t2, 2000)
        assertFromAccountBalanceForTransaction(t3, 800)
        assertFromAccountBalanceForTransaction(t4, 700)
        assertFromAccountBalanceForTransaction(t5, 2000)
        assertAccountFinalBalance("Cash1", 700)
        assertAccountFinalBalance("Cash2", 2000)
    }

    @Test
    fun `should update running balance when deleting transfer split`() = runBlocking {
        val t1 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!, fromAmount = Amount(1000)
            )
        )
        val t2 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash2"]!!, fromAmount = Amount(2000)
            )
        )
        assertAccountFinalBalance("Cash1", 1000)
        assertAccountFinalBalance("Cash2", 2000)
        val t3 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!, fromAmount = Amount(-200)
            ), listOf(
                Transaction(
                    fromAccountId = accountIds["Cash1"]!!,
                    fromAmount = Amount(-200),
                    toAccountId = accountIds["Cash2"]!!,
                    toAmount = Amount(100),
                )
            )
        )
        assertAccountFinalBalance("Cash1", 800)
        assertAccountFinalBalance("Cash2", 2100)
        transactionDao.deleteTransaction(t3)
        assertAccountFinalBalance("Cash1", 1000)
        assertAccountFinalBalance("Cash2", 2000)
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(t2, 2000)
    }

    @Test
    fun `should update running balance when inserting new transaction`() = runBlocking {
        // *  | time  | amount | balance
        // t1 | 11:00 | +1000  | +1000
        // t2 | 11:05 | -500   | +500
        // t3 | 12:00 | -250   | +250
        val t1 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(1000),
                datetime = Instant.parse("2025-01-01T11:00:00Z")
            )
        )
        val t2 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-500),
                datetime = Instant.parse("2025-01-01T11:05:00Z")
            )
        )
        val t3 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-250),
                datetime = Instant.parse("2025-01-01T12:00:00Z")
            )
        )
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(t2, 500)
        assertFromAccountBalanceForTransaction(t3, 250)
        assertAccountFinalBalance("Cash1", 250)
        assertLastTransactionDatetime("Cash1", Instant.parse("2025-01-01T12:00:00Z"))
        // *  | time  | amount | balance
        // t1 | 11:00 | +1000  | +1000
        // t2 | 11:05 | -500   | +500
        // t3 | 12:00 | -250   | +250
        // t4 | 13:20 | +100   | +350 <- insert at the bottom
        val t4 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(100),
                datetime = Instant.parse("2025-01-01T13:20:00Z")
            )
        )
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(t2, 500)
        assertFromAccountBalanceForTransaction(t3, 250)
        assertFromAccountBalanceForTransaction(t4, 350)
        assertAccountFinalBalance("Cash1", 350)
        assertLastTransactionDatetime("Cash1", Instant.parse("2025-01-01T13:20:00Z"))
        // *  | time  | amount | balance
        // t1 | 11:00 | +1000  | +1000
        // t2 | 11:05 | -500   | +500
        // t5 | 11:10 | -50    | +450 <- insert in the middle
        // t3 | 12:00 | -250   | +200
        // t4 | 13:20 | +100   | +300
        val t5 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-50),
                datetime = Instant.parse("2025-01-01T11:10:00Z")
            )
        )
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(t2, 500)
        assertFromAccountBalanceForTransaction(t5, 450)
        assertFromAccountBalanceForTransaction(t3, 200)
        assertFromAccountBalanceForTransaction(t4, 300)
        assertAccountFinalBalance("Cash1", 300)
        assertLastTransactionDatetime("Cash1", Instant.parse("2025-01-01T13:20:00Z"))
        // *  | time  | amount | balance
        // t6 | 10:00 | +150   | +150 <- insert at the top
        // t1 | 11:00 | +1000  | +1150
        // t2 | 11:05 | -500   | +650
        // t5 | 11:10 | -50    | +600
        // t3 | 12:00 | -250   | +350
        // t4 | 13:20 | +100   | +450
        val t6 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(150),
                datetime = Instant.parse("2025-01-01T10:00:00Z")
            )
        )
        assertFromAccountBalanceForTransaction(t6, 150)
        assertFromAccountBalanceForTransaction(t1, 1150)
        assertFromAccountBalanceForTransaction(t2, 650)
        assertFromAccountBalanceForTransaction(t5, 600)
        assertFromAccountBalanceForTransaction(t3, 350)
        assertFromAccountBalanceForTransaction(t4, 450)
        assertAccountFinalBalance("Cash1", 450)
        assertLastTransactionDatetime("Cash1", Instant.parse("2025-01-01T13:20:00Z"))
    }

    @Test
    fun `should update running balance when updating amount on existing transaction`() = runBlocking {
        // *  | time  | amount | balance
        // t1 | 11:00 | +1000  | +1000
        // t2 | 11:05 | -500   | +500
        // t3 | 12:00 | -250   | +250
        val t1 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(1000),
                datetime = Instant.parse("2025-01-01T11:00:00Z")
            )
        )
        val t2 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-500),
                datetime = Instant.parse("2025-01-01T11:05:00Z")
            )
        )
        val t3 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-250),
                datetime = Instant.parse("2025-01-01T12:00:00Z")
            )
        )
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(t2, 500)
        assertFromAccountBalanceForTransaction(t3, 250)
        assertAccountFinalBalance("Cash1", 250)
        assertLastTransactionDatetime("Cash1", Instant.parse("2025-01-01T12:00:00Z"))
        // *  | time  | amount | balance
        // t1 | 11:00 | +1000  | +1000
        // t2 | 11:05 | -500   | +500
        // t3 | 12:00 | -350   | +150 <- update at the bottom
        transactionDao.upsertTransaction(t3.copy(fromAmount = Amount(-350)))
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(t2, 500)
        assertFromAccountBalanceForTransaction(t3, 150)
        assertAccountFinalBalance("Cash1", 150)
        assertLastTransactionDatetime("Cash1", Instant.parse("2025-01-01T12:00:00Z"))
        // *  | time  | amount | balance
        // t1 | 11:00 | +1000  | +1000
        // t2 | 11:05 | -400   | +600 <- update in the middle
        // t3 | 12:00 | -350   | +250
        transactionDao.upsertTransaction(t2.copy(fromAmount = Amount(-400)))
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(t2, 600)
        assertFromAccountBalanceForTransaction(t3, 250)
        assertAccountFinalBalance("Cash1", 250)
        assertLastTransactionDatetime("Cash1", Instant.parse("2025-01-01T12:00:00Z"))
        // *  | time  | amount | balance
        // t1 | 11:00 | +1200  | +1200 <- update at the top
        // t2 | 11:05 | -400   | +800
        // t3 | 12:00 | -350   | +450
        transactionDao.upsertTransaction(t1.copy(fromAmount = Amount(1200)))
        assertFromAccountBalanceForTransaction(t1, 1200)
        assertFromAccountBalanceForTransaction(t2, 800)
        assertFromAccountBalanceForTransaction(t3, 450)
        assertAccountFinalBalance("Cash1", 450)
        assertLastTransactionDatetime("Cash1", Instant.parse("2025-01-01T12:00:00Z"))
    }

    @Test
    fun `should update running balance when updating datetime on existing transaction`() = runBlocking {
        // *  | time  | amount | balance
        // t1 | 11:00 | +1000  | +1000
        // t2 | 11:05 | -500   | +500
        // t3 | 12:00 | -250   | +250
        val t1 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(1000),
                datetime = Instant.parse("2025-01-01T11:00:00Z")
            )
        )
        val t2 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-500),
                datetime = Instant.parse("2025-01-01T11:05:00Z")
            )
        )
        val t3 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-250),
                datetime = Instant.parse("2025-01-01T12:00:00Z")
            )
        )
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(t2, 500)
        assertFromAccountBalanceForTransaction(t3, 250)
        assertAccountFinalBalance("Cash1", 250)
        assertLastTransactionDatetime("Cash1", Instant.parse("2025-01-01T12:00:00Z"))
        // *  | time  | amount | balance
        // t1 | 11:00 | +1000  | +1000
        // t3 | 11:01 | -250   | +750 <- move up
        // t2 | 11:05 | -500   | +250
        val t32 =
            transactionDao.upsertTransaction(t3.copy(datetime = Instant.parse("2025-01-01T11:01:00Z")))
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(t32, 750)
        assertFromAccountBalanceForTransaction(t2, 250)
        assertAccountFinalBalance("Cash1", 250)
        assertLastTransactionDatetime("Cash1", Instant.parse("2025-01-01T11:05:00Z"))
        // *  | time  | amount | balance
        // t1 | 11:00 | +1000  | +1000
        // t2 | 11:05 | -500   | +500
        // t3 | 12:05 | -250   | +250 <- move down
        val t33 =
            transactionDao.upsertTransaction(t3.copy(datetime = Instant.parse("2025-01-01T12:05:00Z")))
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(t2, 500)
        assertFromAccountBalanceForTransaction(t33, 250)
        assertAccountFinalBalance("Cash1", 250)
        assertLastTransactionDatetime("Cash1", Instant.parse("2025-01-01T12:05:00Z"))
    }

    @Test
    fun `should update running balance when updating account on existing transaction`() = runBlocking {
        // A1  | time  | amount | balance
        // t11 | 11:00 | +1000  | +1000
        // t12 | 11:05 | -500   | +500
        // A2  | time  | amount | balance
        // t21 | 11:00 | +900   | +900
        // t22 | 12:00 | -100   | +800
        val t11 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(1000),
                datetime = Instant.parse("2025-01-01T11:00:00Z")
            )
        )
        val t12 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-500),
                datetime = Instant.parse("2025-01-01T11:05:00Z")
            )
        )
        val t21 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash2"]!!,
                fromAmount = Amount(900),
                datetime = Instant.parse("2025-01-01T11:00:00Z")
            )
        )
        val t22 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash2"]!!,
                fromAmount = Amount(-100),
                datetime = Instant.parse("2025-01-01T13:00:00Z")
            )
        )
        assertAccountFinalBalance("Cash1", 500)
        assertAccountFinalBalance("Cash2", 800)
        assertLastTransactionDatetime("Cash1", Instant.parse("2025-01-01T11:05:00Z"))
        assertLastTransactionDatetime("Cash2", Instant.parse("2025-01-01T13:00:00Z"))
        // A1  | time  | amount | balance
        // t11 | 11:00 | +1000  | +1000
        // t12 | 11:05 | -500   | +500
        // t22 | 12:00 | -100   | +400
        // A2  | time  | amount | balance
        // t21 | 11:00 | +900   | +900
        val t222 = transactionDao.upsertTransaction(t22.copy(fromAccountId = accountIds["Cash1"]!!))
        assertFromAccountBalanceForTransaction(t11, 1000)
        assertFromAccountBalanceForTransaction(t12, 500)
        assertFromAccountBalanceForTransaction(t222, 400)
        assertAccountFinalBalance("Cash1", 400)
        assertFromAccountBalanceForTransaction(t21, 900)
        assertAccountFinalBalance("Cash2", 900)
        assertLastTransactionDatetime("Cash1", Instant.parse("2025-01-01T13:00:00Z"))
        assertLastTransactionDatetime("Cash2", Instant.parse("2025-01-01T11:00:00Z"))
    }

    @Test
    fun `should update running balance when deleting existing transaction`() = runBlocking {
        // *  | time  | amount | balance
        // t1 | 11:00 | +1000  | +1000
        // t2 | 11:05 | -500   | +500
        // t3 | 12:00 | -250   | +250
        // t4 | 13:00 | -50    | +200
        val t1 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(1000),
                datetime = Instant.parse("2025-01-01T11:00:00Z")
            )
        )
        val t2 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-500),
                datetime = Instant.parse("2025-01-01T11:05:00Z")
            )
        )
        val t3 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-250),
                datetime = Instant.parse("2025-01-01T12:00:00Z")
            )
        )
        val t4 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-50),
                datetime = Instant.parse("2025-01-01T13:00:00Z")
            )
        )
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(t2, 500)
        assertFromAccountBalanceForTransaction(t3, 250)
        assertFromAccountBalanceForTransaction(t4, 200)
        assertAccountFinalBalance("Cash1", 200)
        assertLastTransactionDatetime("Cash1", Instant.parse("2025-01-01T13:00:00Z"))
        // *  | time  | amount | balance
        // t1 | 11:00 | +1000  | +1000
        // t2 | 11:05 | -500   | +500
        // t3 | 12:00 | -250   | +250
        // t4 | 13:00 | *      | * <- delete at the bottom
        transactionDao.deleteTransaction(t4)
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(t2, 500)
        assertFromAccountBalanceForTransaction(t3, 250)
        assertAccountFinalBalance("Cash1", 250)
        assertLastTransactionDatetime("Cash1", Instant.parse("2025-01-01T12:00:00Z"))
        // *  | time  | amount | balance
        // t1 | 11:00 | +1000  | +1000
        // t2 | 11:05 | *      | * <- delete in the middle
        // t3 | 12:00 | -250   | +750
        transactionDao.deleteTransaction(t2)
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(t3, 750)
        assertAccountFinalBalance("Cash1", 750)
        assertLastTransactionDatetime("Cash1", Instant.parse("2025-01-01T12:00:00Z"))
        // *  | time  | amount | balance
        // t1 | 11:00 | *      | * <- delete at the top
        // t3 | 12:00 | -250   | -250
        transactionDao.deleteTransaction(t1)
        assertFromAccountBalanceForTransaction(t3, -250)
        assertAccountFinalBalance("Cash1", -250)
        assertLastTransactionDatetime("Cash1", Instant.parse("2025-01-01T12:00:00Z"))
    }

    @Test
    fun `should update running balance when inserting new transfer`() = runBlocking {
        // A1  | time  | amount | balance
        // t11 | 11:00 | +1000  | +1000
        // t12 | 11:05 | -500   | +500
        // t13 | 12:00 | -250   | +250
        // A2  | time  | amount | balance
        // t21 | 11:00 | +900   | +900
        // t22 | 12:00 | -100   | +800
        val t11 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(1000),
                datetime = Instant.parse("2025-01-01T11:00:00Z")
            )
        )
        val t12 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-500),
                datetime = Instant.parse("2025-01-01T11:05:00Z")
            )
        )
        val t13 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-250),
                datetime = Instant.parse("2025-01-01T12:00:00Z")
            )
        )
        assertFromAccountBalanceForTransaction(t11, 1000)
        assertFromAccountBalanceForTransaction(t12, 500)
        assertFromAccountBalanceForTransaction(t13, 250)
        assertAccountFinalBalance("Cash1", 250)
        val t21 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash2"]!!,
                fromAmount = Amount(900),
                datetime = Instant.parse("2025-01-01T11:00:00Z")
            )
        )
        val t22 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash2"]!!,
                fromAmount = Amount(-100),
                datetime = Instant.parse("2025-01-01T13:00:00Z")
            )
        )
        assertFromAccountBalanceForTransaction(t21, 900)
        assertFromAccountBalanceForTransaction(t22, 800)
        assertAccountFinalBalance("Cash2", 800)
        // A1  | time  | amount | balance
        // t11 | 11:00 | +1000  | +1000
        // t12 | 11:05 | -500   | +500
        // t13 | 12:00 | -250   | +250
        // t14 | 12:30 | -100   | +150 -> A2
        // A2  | time  | amount | balance
        // t21 | 11:00 | +900   | +900
        // t14 | 12:30 | +100   | +1000 <- A1
        // t22 | 13:00 | -100   | +900
        val t14 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-100),
                toAccountId = accountIds["Cash2"]!!,
                toAmount = Amount(100),
                datetime = Instant.parse("2025-01-01T12:30:00Z")
            )
        )
        assertFromAccountBalanceForTransaction(t11, 1000)
        assertFromAccountBalanceForTransaction(t12, 500)
        assertFromAccountBalanceForTransaction(t13, 250)
        assertFromAccountBalanceForTransaction(t14, 150)
        assertAccountFinalBalance("Cash1", 150)
        assertFromAccountBalanceForTransaction(t21, 900)
        assertToAccountBalanceForTransaction(t14, 1000)
        assertFromAccountBalanceForTransaction(t22, 900)
        assertAccountFinalBalance("Cash2", 900)
        // A1  | time  | amount | balance
        // t11 | 11:00 | +1000  | +1000
        // t12 | 11:05 | -500   | +500
        // t13 | 12:00 | -250   | +250
        // t14 | 12:30 | -100   | +150 -> A2
        // t15 | 13:30 | -50    | +100 -> A2 (rate=0.4)
        // A2  | time  | amount | balance
        // t21 | 11:00 | +900   | +900
        // t14 | 12:30 | +100   | +1000 <- A1
        // t22 | 13:00 | -100   | +900
        // t15 | 13:30 | +20    | +920 <- A1
        val t15 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-50),
                toAccountId = accountIds["Cash2"]!!,
                toAmount = Amount(20),
                datetime = Instant.parse("2025-01-01T13:30:00Z")
            )
        )
        assertFromAccountBalanceForTransaction(t15, 100)
        assertAccountFinalBalance("Cash1", 100)
        assertToAccountBalanceForTransaction(t15, 920)
        assertAccountFinalBalance("Cash2", 920)
    }

    @Test
    fun `should update running balance when updating amount on existing transfer`() = runBlocking {
        // A1  | time  | amount | balance
        // t11 | 11:00 | +1000  | +1000
        // t12 | 11:05 | -500   | +500
        // t13 | 12:00 | -250   | +250
        // t14 | 12:30 | -100   | +150 -> A2
        // A2  | time  | amount | balance
        // t21 | 11:00 | +900   | +900
        // t14 | 12:30 | +100   | +1000 <- A1
        // t22 | 13:00 | -100   | +900
        val t11 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(1000),
                datetime = Instant.parse("2025-01-01T11:00:00Z")
            )
        )
        val t12 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-500),
                datetime = Instant.parse("2025-01-01T11:05:00Z")
            )
        )
        val t13 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-250),
                datetime = Instant.parse("2025-01-01T12:00:00Z")
            )
        )
        val t21 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash2"]!!,
                fromAmount = Amount(900),
                datetime = Instant.parse("2025-01-01T11:00:00Z")
            )
        )
        val t22 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash2"]!!,
                fromAmount = Amount(-100),
                datetime = Instant.parse("2025-01-01T13:00:00Z")
            )
        )
        val t14 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-100),
                toAccountId = accountIds["Cash2"]!!,
                toAmount = Amount(100),
                datetime = Instant.parse("2025-01-01T12:30:00Z")
            )
        )
        assertFromAccountBalanceForTransaction(t11, 1000)
        assertFromAccountBalanceForTransaction(t12, 500)
        assertFromAccountBalanceForTransaction(t13, 250)
        assertFromAccountBalanceForTransaction(t14, 150)
        assertAccountFinalBalance("Cash1", 150)
        assertFromAccountBalanceForTransaction(t21, 900)
        assertToAccountBalanceForTransaction(t14, 1000)
        assertFromAccountBalanceForTransaction(t22, 900)
        assertAccountFinalBalance("Cash2", 900)
        // A1  | time  | amount | balance
        // t11 | 11:00 | +1000  | +1000
        // t12 | 11:05 | -500   | +500
        // t13 | 12:00 | -250   | +250
        // t14 | 12:30 | -200   | +50 -> A2 <- update amount
        // A2  | time  | amount | balance
        // t21 | 11:00 | +900   | +900
        // t14 | 12:30 | +250   | +1150 <- A1 <- update amount
        // t22 | 13:00 | -100   | +1050
        val t142 = transactionDao.upsertTransaction(t14.copy(fromAmount = Amount(-200), toAmount = Amount(250)))
        assertFromAccountBalanceForTransaction(t11, 1000)
        assertFromAccountBalanceForTransaction(t12, 500)
        assertFromAccountBalanceForTransaction(t13, 250)
        assertFromAccountBalanceForTransaction(t142, 50)
        assertAccountFinalBalance("Cash1", 50)
        assertFromAccountBalanceForTransaction(t21, 900)
        assertToAccountBalanceForTransaction(t142, 1150)
        assertFromAccountBalanceForTransaction(t22, 1050)
        assertAccountFinalBalance("Cash2", 1050)
    }

    @Test
    fun `should update running balance when updating datetime on existing transfer`() = runBlocking {
        // A1  | time  | amount | balance
        // t11 | 11:00 | +1000  | +1000
        // t12 | 11:05 | -500   | +500
        // t13 | 12:00 | -250   | +250
        // t14 | 12:30 | -100   | +150 -> A2
        // A2  | time  | amount | balance
        // t21 | 12:00 | +900   | +900
        // t14 | 12:30 | +100   | +1000 <- A1
        // t22 | 13:00 | -100   | +900
        val t11 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(1000),
                datetime = Instant.parse("2025-01-01T11:00:00Z")
            )
        )
        val t12 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-500),
                datetime = Instant.parse("2025-01-01T11:05:00Z")
            )
        )
        val t13 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-250),
                datetime = Instant.parse("2025-01-01T12:00:00Z")
            )
        )
        val t21 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash2"]!!,
                fromAmount = Amount(900),
                datetime = Instant.parse("2025-01-01T12:00:00Z")
            )
        )
        val t22 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash2"]!!,
                fromAmount = Amount(-100),
                datetime = Instant.parse("2025-01-01T13:00:00Z")
            )
        )
        val t14 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-100),
                toAccountId = accountIds["Cash2"]!!,
                toAmount = Amount(100),
                datetime = Instant.parse("2025-01-01T12:30:00Z")
            )
        )
        assertFromAccountBalanceForTransaction(t11, 1000)
        assertFromAccountBalanceForTransaction(t12, 500)
        assertFromAccountBalanceForTransaction(t13, 250)
        assertFromAccountBalanceForTransaction(t14, 150)
        assertAccountFinalBalance("Cash1", 150)
        assertFromAccountBalanceForTransaction(t21, 900)
        assertToAccountBalanceForTransaction(t14, 1000)
        assertFromAccountBalanceForTransaction(t22, 900)
        assertAccountFinalBalance("Cash2", 900)
        // A1  | time  | amount | balance
        // t11 | 11:00 | +1000  | +1000
        // t12 | 11:05 | -500   | +500
        // t14 | 11:10 | -100   | +400 -> A2 <- move up
        // t13 | 12:00 | -250   | +150
        // A2  | time  | amount | balance
        // t14 | 11:10 | +100   | +100 <- A1
        // t21 | 12:00 | +900   | +1000
        // t22 | 13:00 | -100   | +900
        val t142 =
            transactionDao.upsertTransaction(t14.copy(datetime = Instant.parse("2025-01-01T11:10:00Z")))
        assertFromAccountBalanceForTransaction(t11, 1000)
        assertFromAccountBalanceForTransaction(t12, 500)
        assertFromAccountBalanceForTransaction(t142, 400)
        assertFromAccountBalanceForTransaction(t13, 150)
        assertAccountFinalBalance("Cash1", 150)
        assertToAccountBalanceForTransaction(t142, 100)
        assertFromAccountBalanceForTransaction(t21, 1000)
        assertFromAccountBalanceForTransaction(t22, 900)
        assertAccountFinalBalance("Cash2", 900)
    }

    @Test
    fun `should update running balance when updating account on existing transfer`() = runBlocking {
        // A1  | time  | amount | balance
        // t11 | 11:00 | +1000  | +1000
        // t12 | 12:30 | -100   | +900 -> A2
        // A2  | time  | amount | balance
        // t21 | 12:00 | +500   | +500
        // t12 | 12:30 | +100   | +600 <- A1
        // A3  | time  | amount | balance
        // t31 | 13:00 | +100   | +100
        val t11 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(1000),
                datetime = Instant.parse("2025-01-01T11:00:00Z")
            )
        )
        val t21 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash2"]!!,
                fromAmount = Amount(500),
                datetime = Instant.parse("2025-01-01T12:00:00Z")
            )
        )
        val t12 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-100),
                toAccountId = accountIds["Cash2"]!!,
                toAmount = Amount(100),
                datetime = Instant.parse("2025-01-01T12:30:00Z")
            )
        )
        val t31 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash3"]!!,
                fromAmount = Amount(100),
                datetime = Instant.parse("2025-01-01T13:00:00Z")
            )
        )
        assertFromAccountBalanceForTransaction(t11, 1000)
        assertFromAccountBalanceForTransaction(t12, 900)
        assertAccountFinalBalance("Cash1", 900)
        assertFromAccountBalanceForTransaction(t21, 500)
        assertToAccountBalanceForTransaction(t12, 600)
        assertAccountFinalBalance("Cash2", 600)
        assertFromAccountBalanceForTransaction(t31, 100)
        assertAccountFinalBalance("Cash3", 100)
        // A1  | time  | amount | balance
        // t11 | 11:00 | +1000  | +1000
        // t12 | 12:30 | -100   | +900 -> A3 <- update account
        // A2  | time  | amount | balance
        // t21 | 12:00 | +500   | +500
        // A3  | time  | amount | balance
        // t12 | 12:30 | +100   | +100 <- A1
        // t31 | 13:00 | +100   | +200
        val t122 = transactionDao.upsertTransaction(t12.copy(toAccountId = accountIds["Cash3"]!!))
        assertFromAccountBalanceForTransaction(t11, 1000)
        assertFromAccountBalanceForTransaction(t122, 900)
        assertAccountFinalBalance("Cash1", 900)
        assertFromAccountBalanceForTransaction(t21, 500)
        assertAccountFinalBalance("Cash2", 500)
        assertToAccountBalanceForTransaction(t122, 100)
        assertFromAccountBalanceForTransaction(t31, 200)
        assertAccountFinalBalance("Cash3", 200)
    }

    @Test
    fun `should not insert running balance rows for template or scheduled transactions`() = runBlocking {
        val regular = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(1000),
                datetime = Instant.parse("2025-01-01T10:00:00Z")
            )
        )
        val template = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-500),
                type = TransactionType.TEMPLATE,
                datetime = Instant.parse("2025-01-01T11:00:00Z")
            )
        )
        val scheduled = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                toAccountId = accountIds["Cash2"]!!,
                fromAmount = Amount(-200),
                toAmount = Amount(200),
                type = TransactionType.SCHEDULED,
                datetime = Instant.parse("2025-01-01T12:00:00Z")
            )
        )

        assertEquals(1, runningBalanceDao.getAll().size)
        assertFromAccountBalanceForTransaction(regular, 1000)
        assertAccountFinalBalance("Cash1", 1000)
        assertLastTransactionDatetime("Cash1", Instant.parse("2025-01-01T10:00:00Z"))

        transactionDao.deleteTransaction(template)
        transactionDao.deleteTransaction(scheduled)
        assertEquals(1, runningBalanceDao.getAll().size)
        assertAccountFinalBalance("Cash1", 1000)
    }

    @Test
    fun `should restore running balance when self-transfer is deleted`() = runBlocking {
        val t1 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(1000),
                datetime = Instant.parse("2025-01-01T10:00:00Z")
            )
        )
        val selfTransfer = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                toAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-500),
                toAmount = Amount(300),
                datetime = Instant.parse("2025-01-01T11:00:00Z")
            )
        )
        val t3 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(50),
                datetime = Instant.parse("2025-01-01T12:00:00Z")
            )
        )
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(selfTransfer, 800)
        assertFromAccountBalanceForTransaction(t3, 850)
        assertAccountFinalBalance("Cash1", 850)

        transactionDao.deleteTransaction(selfTransfer)
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(t3, 1050)
        assertAccountFinalBalance("Cash1", 1050)
    }

    @Test
    fun `should return null last transaction datetime when account has no transactions`() = runBlocking {
        val accountId = accountIds["Cash1"]!!
        assertNull(accountDao.getLastTransactionDatetimeForAccount(accountId))
        assertNull(runningBalanceDao.getLastAccountTransactionDatetime(accountId))
    }

    @Test
    fun `should keep books in sync when deleting earlier of two same-timestamp transactions`() = runBlocking {
        val dt = Instant.parse("2025-01-01T12:00:00Z")
        val first = transactionDao.insertTransaction(
            Transaction(fromAccountId = accountIds["Cash1"]!!, fromAmount = Amount(-50_000), datetime = dt),
        )
        transactionDao.insertTransaction(
            Transaction(fromAccountId = accountIds["Cash1"]!!, fromAmount = Amount(-30_000), datetime = dt),
        )
        assertAccountBooksAgree("Cash1", -80_000)

        transactionDao.deleteTransaction(first)

        assertAccountBooksAgree("Cash1", -30_000)
    }

    @Test
    fun `should keep books in sync when deleting later of two same-timestamp transactions`() = runBlocking {
        val dt = Instant.parse("2025-01-01T12:00:00Z")
        transactionDao.insertTransaction(
            Transaction(fromAccountId = accountIds["Cash1"]!!, fromAmount = Amount(-50_000), datetime = dt),
        )
        val second = transactionDao.insertTransaction(
            Transaction(fromAccountId = accountIds["Cash1"]!!, fromAmount = Amount(-30_000), datetime = dt),
        )
        assertAccountBooksAgree("Cash1", -80_000)

        transactionDao.deleteTransaction(second)

        assertAccountBooksAgree("Cash1", -50_000)
    }

    @Test
    fun `should keep books in sync when moving older transaction onto newer transaction timestamp`() = runBlocking {
        val t1 = Instant.parse("2025-01-01T12:00:00Z")
        val t2 = Instant.parse("2025-01-01T12:01:00Z")
        val older = transactionDao.insertTransaction(
            Transaction(fromAccountId = accountIds["Cash1"]!!, fromAmount = Amount(-50_000), datetime = t1),
        )
        transactionDao.insertTransaction(
            Transaction(fromAccountId = accountIds["Cash1"]!!, fromAmount = Amount(-30_000), datetime = t2),
        )

        // older has smaller id than newer, so after moving onto t2 it sorts BEFORE newer
        transactionDao.upsertTransaction(older.copy(datetime = t2))

        assertAccountBooksAgree("Cash1", -80_000)
    }

    @Test
    fun `should keep books in sync when swapping transfer accounts from A to B into B to A`() = runBlocking {
        val t0 = Instant.parse("2025-01-01T11:59:00Z")
        val t1 = Instant.parse("2025-01-01T12:00:00Z")
        val a = accountIds["Cash1"]!!
        val b = accountIds["Cash2"]!!
        val c = accountIds["Cash3"]!!

        transactionDao.insertTransaction(Transaction(fromAccountId = a, fromAmount = Amount(-10_000), datetime = t0))
        transactionDao.insertTransaction(Transaction(fromAccountId = b, fromAmount = Amount(-20_000), datetime = t0))
        transactionDao.insertTransaction(Transaction(fromAccountId = c, fromAmount = Amount(-30_000), datetime = t0))

        val transfer = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = a,
                toAccountId = b,
                fromAmount = Amount(-500),
                toAmount = Amount(500),
                datetime = t1,
            ),
        )

        transactionDao.upsertTransaction(transfer.copy(fromAccountId = b, toAccountId = a))

        assertAccountBooksAgree("Cash1", -10_000 + 500)
        assertAccountBooksAgree("Cash2", -20_000 - 500)
        assertAccountBooksAgree("Cash3", -30_000)
    }

    @Test
    fun `should keep books in sync when transfer receiving account becomes sending account`() = runBlocking {
        val t0 = Instant.parse("2025-01-01T11:59:00Z")
        val t1 = Instant.parse("2025-01-01T12:00:00Z")
        val a = accountIds["Cash1"]!!
        val b = accountIds["Cash2"]!!
        val c = accountIds["Cash3"]!!

        transactionDao.insertTransaction(Transaction(fromAccountId = a, fromAmount = Amount(-10_000), datetime = t0))
        transactionDao.insertTransaction(Transaction(fromAccountId = b, fromAmount = Amount(-20_000), datetime = t0))
        transactionDao.insertTransaction(Transaction(fromAccountId = c, fromAmount = Amount(-30_000), datetime = t0))

        val transfer = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = a,
                toAccountId = b,
                fromAmount = Amount(-500),
                toAmount = Amount(500),
                datetime = t1,
            ),
        )

        // A -> B edited into B -> C
        transactionDao.upsertTransaction(transfer.copy(fromAccountId = b, toAccountId = c))

        assertAccountBooksAgree("Cash1", -10_000)
        assertAccountBooksAgree("Cash2", -20_000 - 500)
        assertAccountBooksAgree("Cash3", -30_000 + 500)
    }

    @Test
    fun `should keep books in sync when transfer sending account becomes receiving account`() = runBlocking {
        val t0 = Instant.parse("2025-01-01T11:59:00Z")
        val t1 = Instant.parse("2025-01-01T12:00:00Z")
        val a = accountIds["Cash1"]!!
        val b = accountIds["Cash2"]!!
        val c = accountIds["Cash3"]!!

        transactionDao.insertTransaction(Transaction(fromAccountId = a, fromAmount = Amount(-10_000), datetime = t0))
        transactionDao.insertTransaction(Transaction(fromAccountId = b, fromAmount = Amount(-20_000), datetime = t0))
        transactionDao.insertTransaction(Transaction(fromAccountId = c, fromAmount = Amount(-30_000), datetime = t0))

        val transfer = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = a,
                toAccountId = b,
                fromAmount = Amount(-500),
                toAmount = Amount(500),
                datetime = t1,
            ),
        )

        // A -> B edited into C -> A
        transactionDao.upsertTransaction(transfer.copy(fromAccountId = c, toAccountId = a))

        assertAccountBooksAgree("Cash1", -10_000 + 500)
        assertAccountBooksAgree("Cash2", -20_000)
        assertAccountBooksAgree("Cash3", -30_000 - 500)
    }

    @Test
    fun `should keep books in sync when swapping transfer accounts with later transactions`() = runBlocking {
        val t0 = Instant.parse("2025-01-01T11:59:00Z")
        val t1 = Instant.parse("2025-01-01T12:00:00Z")
        val t2 = Instant.parse("2025-01-01T12:01:00Z")
        val a = accountIds["Cash1"]!!
        val b = accountIds["Cash2"]!!
        val c = accountIds["Cash3"]!!

        transactionDao.insertTransaction(Transaction(fromAccountId = a, fromAmount = Amount(-10_000), datetime = t0))
        transactionDao.insertTransaction(Transaction(fromAccountId = b, fromAmount = Amount(-20_000), datetime = t0))
        transactionDao.insertTransaction(Transaction(fromAccountId = c, fromAmount = Amount(-30_000), datetime = t0))

        val transfer = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = a,
                toAccountId = b,
                fromAmount = Amount(-500),
                toAmount = Amount(500),
                datetime = t1,
            ),
        )
        transactionDao.insertTransaction(Transaction(fromAccountId = a, fromAmount = Amount(-100), datetime = t2))
        transactionDao.insertTransaction(Transaction(fromAccountId = b, fromAmount = Amount(-200), datetime = t2))

        transactionDao.upsertTransaction(transfer.copy(fromAccountId = b, toAccountId = a))

        assertAccountBooksAgree("Cash1", -10_000 + 500 - 100)
        assertAccountBooksAgree("Cash2", -20_000 - 500 - 200)
        assertAccountBooksAgree("Cash3", -30_000)
    }

    @Test
    fun `should maintain running balances and blotter views for transfer in splits across insert reparent and delete`() = runBlocking {
        val t0 = Instant.parse("2025-02-01T10:00:00Z")
        val t1 = Instant.parse("2025-02-01T11:00:00Z")
        val a = accountIds["Cash1"]!!
        val b = accountIds["Cash2"]!!
        val c = accountIds["Cash3"]!!

        transactionDao.insertTransaction(Transaction(fromAccountId = a, fromAmount = Amount(1_000), datetime = t0))
        transactionDao.insertTransaction(Transaction(fromAccountId = b, fromAmount = Amount(5_000), datetime = t0))
        transactionDao.insertTransaction(Transaction(fromAccountId = c, fromAmount = Amount(2_000), datetime = t0))

        // Insert split on Cash1 (+1500) = +1000 category income + +500 transfer-in from Cash2 (-500)
        val parent = transactionDao.insertTransaction(
            transaction = Transaction(
                fromAccountId = a,
                fromAmount = Amount(1_500),
                datetime = t1,
            ),
            splits = listOf(
                Transaction(
                    fromAccountId = a,
                    categoryId = categoryIds["A"],
                    fromAmount = Amount(1_000),
                    datetime = t1,
                ),
                Transaction(
                    fromAccountId = b,
                    toAccountId = a,
                    fromAmount = Amount(-500),
                    toAmount = Amount(500),
                    datetime = t1,
                ),
            ),
        )

        assertAccountBooksAgree("Cash1", 2_500)
        assertAccountBooksAgree("Cash2", 4_500)
        assertAccountBooksAgree("Cash3", 2_000)

        // Cash1 blotter shows opening tx + parent split once (NOT transfer-in child)
        val blotterCash1 = blotterDao.getTransactionsForAccount(a)
        assertEquals(2, blotterCash1.size)
        val parentBlotterEntry = blotterCash1.single { it.transaction.id == parent.id }
        assertEquals(Amount(2_500), parentBlotterEntry.fromAccountBalance)

        // Cash2 blotter shows opening tx + transfer-in split child once with both running balances resolved
        val splits = transactionDao.getSplitsForTransaction(parent.id)
        val transferInChild = splits.single { it.toAccountId == a }
        val blotterCash2 = blotterDao.getTransactionsForAccount(b)
        assertEquals(2, blotterCash2.size)
        val childBlotterEntry = blotterCash2.single { it.transaction.id == transferInChild.id }
        assertEquals(Amount(4_500), childBlotterEntry.fromAccountBalance)
        assertEquals(Amount(2_500), childBlotterEntry.toAccountBalance)

        // Search on collapsed global blotter matches the transfer-in source account ("Cash2")
        val searchHits = blotterDao.getFilteredBlotterPage(
            periodStart = null,
            periodEndExclusive = null,
            accountId = null,
            currencyId = null,
            hasCategoryFilter = false,
            categoryIds = listOf(CategoryId(-1)),
            hasPayeeFilter = false,
            payeeIds = listOf(dev.jmakovicka.fintozzi.db.entities.PayeeId(-1)),
            hasTagFilter = false,
            tagIds = listOf(dev.jmakovicka.fintozzi.db.entities.TagId(-1)),
            notePattern = null,
            hasStatusFilter = false,
            statuses = dev.jmakovicka.fintozzi.data.repository.BlotterRepository.SENTINEL_STATUSES,
            expandSplits = false,
            limit = 50,
            offset = 0,
            searchPattern = "%cash2%",
        )
        assertEquals(setOf(parent.id), searchHits.filter { it.transaction.datetime == t1 }.map { it.transaction.id }.toSet())

        // Reparent the split transaction from Cash1 -> Cash3 (keeping transfer-in from Cash2, updating amount to 700)
        val categoryChild = splits.single { it.toAccountId == null }
        transactionDao.upsertTransaction(
            transaction = parent.copy(fromAccountId = c, fromAmount = Amount(1_700)),
            splits = listOf(
                categoryChild.copy(fromAccountId = c, fromAmount = Amount(1_000)),
                transferInChild.copy(
                    fromAccountId = b,
                    toAccountId = c,
                    fromAmount = Amount(-700),
                    toAmount = Amount(700),
                ),
            ),
        )

        assertAccountBooksAgree("Cash1", 1_000)
        assertAccountBooksAgree("Cash2", 4_300)
        assertAccountBooksAgree("Cash3", 3_700)

        // Delete the split transaction -> all 3 accounts revert cleanly
        transactionDao.deleteTransaction(parent)
        assertAccountBooksAgree("Cash1", 1_000)
        assertAccountBooksAgree("Cash2", 5_000)
        assertAccountBooksAgree("Cash3", 2_000)
    }

    @Test
    fun `should reject invalid split account combinations that do not touch parent account`() = runBlocking {
        val t1 = Instant.parse("2025-02-02T10:00:00Z")
        val a = accountIds["Cash1"]!!
        val b = accountIds["Cash2"]!!
        val c = accountIds["Cash3"]!!

        // Unrelated transfer B -> C under parent on A
        var rejectedUnrelated = false
        try {
            transactionDao.insertTransaction(
                transaction = Transaction(fromAccountId = a, fromAmount = Amount(500), datetime = t1),
                splits = listOf(
                    Transaction(
                        fromAccountId = b,
                        toAccountId = c,
                        fromAmount = Amount(-500),
                        toAmount = Amount(500),
                        datetime = t1,
                    ),
                ),
            )
        } catch (_: IllegalArgumentException) {
            rejectedUnrelated = true
        }
        assertEquals(true, rejectedUnrelated)

        // Category split on wrong account B under parent on A
        var rejectedWrongCategoryAccount = false
        try {
            transactionDao.insertTransaction(
                transaction = Transaction(fromAccountId = a, fromAmount = Amount(-500), datetime = t1),
                splits = listOf(
                    Transaction(
                        fromAccountId = b,
                        categoryId = categoryIds["A"],
                        fromAmount = Amount(-500),
                        datetime = t1,
                    ),
                ),
            )
        } catch (_: IllegalArgumentException) {
            rejectedWrongCategoryAccount = true
        }
        assertEquals(true, rejectedWrongCategoryAccount)
    }
}
