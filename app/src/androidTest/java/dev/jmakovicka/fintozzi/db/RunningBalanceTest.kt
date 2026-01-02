package dev.jmakovicka.fintozzi.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.entities.TransactionEntity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import kotlin.time.Instant

@RunWith(AndroidJUnit4::class)
class RunningBalanceTest {
    private lateinit var currencyDao: CurrencyDao
    private lateinit var accountDao: AccountDao
    private lateinit var categoryDao: CategoryDao
    private lateinit var transactionDao: TransactionDao
    private lateinit var db: MainDatabase

    private var accountId1: Long = 0
    private var accountId2: Long = 0
    private var accountId3: Long = 0

    private var currencyId: Long = 0
    private lateinit var categoryIds: Map<String, Long>

    private fun assertFromAccountBalanceForTransaction(
        transaction: TransactionEntity, expectedBalance: Long
    ) {
        assertEquals(
            expectedBalance, transactionDao.getAccountRunningBalance(
                transaction.fromAccountId, transaction.datetime, transaction.id
            )
        )
    }

    private fun assertToAccountBalanceForTransaction(
        transaction: TransactionEntity, expectedBalance: Long
    ) {
        assertEquals(
            expectedBalance, transactionDao.getAccountRunningBalance(
                transaction.toAccountId!!, transaction.datetime, transaction.id
            )
        )
    }

    private fun assertAccountFinalBalance(accountId: Long, expectedBalance: Long) {
        assertEquals(expectedBalance, transactionDao.getLastAccountRunningBalance(accountId))
    }

    private fun assertLastTransactionDatetime(accountId: Long, expectedDatetime: Instant) {
        assertEquals(
            expectedDatetime,
            transactionDao.getLastTransactionDatetimeForAccount(accountId)
        )
    }

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(
            context, MainDatabase::class.java
        ).build()
        accountDao = db.accountDao()
        currencyDao = db.currencyDao()
        categoryDao = db.categoryDao()
        transactionDao = db.transactionDao()

        currencyId = createDefaultCurrency(currencyDao)

        accountId1 = createDefaultAccount(accountDao, currencyId)
        accountId2 = createDefaultAccount(accountDao, currencyId)
        accountId3 = createDefaultAccount(accountDao, currencyId)

        categoryIds = createDefaultCategories(categoryDao)
    }

    @After
    @Throws(IOException::class)
    fun closeDb() {
        db.close()
    }

    @Test
    fun `should update running balance for single account`() {
        val t1 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1, fromAmount = 1000
            )
        )
        val t2 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1, fromAmount = 1234
            )
        )
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(t2, 2234)
        assertAccountFinalBalance(accountId1, 2234)
    }

    @Test
    fun `should update running balance for single account with transactions having exactly the same datetime`() {
        val dt = Instant.parse("2025-01-01T00:00:00Z")
        val t1 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1, fromAmount = 1000, datetime = dt
            )
        )
        val t2 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1, fromAmount = 2000, datetime = dt
            )
        )
        val t3 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1, fromAmount = 3000, datetime = dt
            )
        )
        val t4 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1, fromAmount = 4000, datetime = dt
            )
        )
        val t5 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1, fromAmount = 5000, datetime = dt
            )
        )
        assertAccountFinalBalance(accountId1, 15000)
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(t2, 3000)
        assertFromAccountBalanceForTransaction(t3, 6000)
        assertFromAccountBalanceForTransaction(t4, 10000)
        assertFromAccountBalanceForTransaction(t5, 15000)
    }

    @Test
    fun `should not duplicate running balance with splits`() {
        // add new transaction before split
        val t1 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1, fromAmount = 2000
            )
        )
        // insert new split
        val t2 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1, fromAmount = 1000
            ), listOf(
                TransactionEntity(
                    fromAccountId = accountId1, fromAmount = 600, categoryId = categoryIds["A"]
                ), TransactionEntity(
                    fromAccountId = accountId1, fromAmount = 400, categoryId = categoryIds["B"]
                )
            )
        )
        assertFromAccountBalanceForTransaction(t1, 2000)
        assertFromAccountBalanceForTransaction(t2, 3000)
        assertAccountFinalBalance(accountId1, 3000)
        // add new transaction after split
        val t3 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1, fromAmount = -1500
            )
        )
        assertFromAccountBalanceForTransaction(t1, 2000)
        assertFromAccountBalanceForTransaction(t2, 3000)
        assertFromAccountBalanceForTransaction(t3, 1500)
        assertAccountFinalBalance(accountId1, 1500)
    }

    @Test
    fun `should update running balance for two accounts`() {
        val t1 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1, fromAmount = 1000
            )
        )
        val t2 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId2, fromAmount = 2000
            )
        )
        val t3 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = -500,
                toAccountId = accountId2,
                toAmount = 500
            )
        )
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(t2, 2000)
        assertFromAccountBalanceForTransaction(t3, 500)
        assertToAccountBalanceForTransaction(t3, 2500)
        assertAccountFinalBalance(accountId1, 500)
        assertAccountFinalBalance(accountId2, 2500)
    }

    @Test
    fun `should update running balance for account which has transfer to the same account`() {
        val t1 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1, fromAmount = 1000
            )
        )
        val t2 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId2, fromAmount = 2000
            )
        )
        val t3 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = -500,
                toAccountId = accountId1,
                toAmount = 500
            )
        )
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(t2, 2000)
        // Original unit test returns balance = 0 for transaction3
        // DatabaseAdapter.rebuildRunningBalanceForAccount mentions
        // "weird bug when a transfer is done from an account to the same account"
        assertFromAccountBalanceForTransaction(t3, 1000)
        assertAccountFinalBalance(accountId1, 1000)
        assertAccountFinalBalance(accountId2, 2000)

        val t4 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1, fromAmount = 700
            )
        )
        assertFromAccountBalanceForTransaction(t4, 1700)
        assertAccountFinalBalance(accountId1, 1700)
        transactionDao.deleteTransaction(t3)
        assertFromAccountBalanceForTransaction(t4, 1700)
        assertAccountFinalBalance(accountId1, 1700)
    }

    @Test
    fun `should update running balance for two accounts with transfer split`() {
        val t1 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1, fromAmount = 1000
            )
        )
        val t2 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId2, fromAmount = 2000
            )
        )
        val t3 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1, fromAmount = -100
            ), listOf(
                TransactionEntity(
                    fromAccountId = accountId1,
                    fromAmount = -100,
                    toAccountId = accountId2,
                    toAmount = 50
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
        assertAccountFinalBalance(accountId1, 900)
        assertAccountFinalBalance(accountId2, 2050)
    }

    @Test
    fun `should update running balance for two accounts with transfer split with multiple transfers`() {
        transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1, fromAmount = 2000
            )
        )
        transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId2, fromAmount = 3000
            )
        )
        transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId3, fromAmount = 4000
            )
        )
        val t4 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1, fromAmount = -1000
            ), listOf(
                TransactionEntity(
                    fromAccountId = accountId1,
                    fromAmount = -100,
                    toAccountId = accountId2,
                    toAmount = 50
                ),
                TransactionEntity(
                    fromAccountId = accountId1,
                    fromAmount = -200,
                    toAccountId = accountId2,
                    toAmount = 60
                ),
                TransactionEntity(
                    fromAccountId = accountId1,
                    fromAmount = -300,
                    toAccountId = accountId2,
                    toAmount = 70
                ),
                TransactionEntity(
                    fromAccountId = accountId1,
                    fromAmount = -100,
                    toAccountId = accountId3,
                    toAmount = 80
                ),
                TransactionEntity(
                    fromAccountId = accountId1,
                    fromAmount = -300,
                    toAccountId = accountId3,
                    toAmount = 90
                ),
            )
        )
        assertAccountFinalBalance(accountId1, 1000)
        assertAccountFinalBalance(accountId2, 3180)
        assertAccountFinalBalance(accountId3, 4170)
        val splits = transactionDao.getSplitsForTransaction(t4.id)
        assertEquals(5, splits.size)
        assertToAccountBalanceForTransaction(splits[0], 3050)
        assertToAccountBalanceForTransaction(splits[1], 3110)
        assertToAccountBalanceForTransaction(splits[2], 3180)
        assertToAccountBalanceForTransaction(splits[3], 4080)
        assertToAccountBalanceForTransaction(splits[4], 4170)
    }

    @Test
    fun `should update running balance for two accounts when updating transfer split`() {
        val datetime1 = Instant.parse("2025-01-01T00:00:00.000Z")
        val datetime2 = Instant.parse("2025-01-01T00:00:00.001Z")
        val datetime3 = Instant.parse("2025-01-01T00:00:00.002Z")
        val t1 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1, fromAmount = 1000, datetime = datetime1
            )
        )
        val t2 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId2, fromAmount = 2000, datetime = datetime1
            )
        )
        val t3 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1, fromAmount = -100, datetime = datetime2
            ), listOf(
                TransactionEntity(
                    fromAccountId = accountId1,
                    fromAmount = -100,
                    toAccountId = accountId2,
                    toAmount = 50,
                    datetime = datetime2
                )
            )
        )
        val t4 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1, fromAmount = -100, datetime = datetime3
            )
        )
        val t5 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId2, fromAmount = -100, datetime = datetime3
            )
        )
        assertAccountFinalBalance(accountId1, 800)
        assertAccountFinalBalance(accountId2, 1950)
        // update split -100 -> +50 >>> -200 -> +100
        val splits = transactionDao.getSplitsForTransaction(t3.id)
        transactionDao.upsertTransaction(
            t3.copy(fromAmount = -200),
            listOf(splits[0].copy(fromAmount = -200, toAmount = 100))
        )
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(t2, 2000)
        assertFromAccountBalanceForTransaction(t3, 800)
        assertFromAccountBalanceForTransaction(t4, 700)
        assertFromAccountBalanceForTransaction(t5, 2000)
        assertAccountFinalBalance(accountId1, 700)
        assertAccountFinalBalance(accountId2, 2000)
    }

    @Test
    fun `should update running balance when deleting transfer split`() {
        val t1 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1, fromAmount = 1000
            )
        )
        val t2 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId2, fromAmount = 2000
            )
        )
        assertAccountFinalBalance(accountId1, 1000)
        assertAccountFinalBalance(accountId2, 2000)
        val t3 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1, fromAmount = -200
            ), listOf(
                TransactionEntity(
                    fromAccountId = accountId1,
                    fromAmount = -200,
                    toAccountId = accountId2,
                    toAmount = 100,
                )
            )
        )
        assertAccountFinalBalance(accountId1, 800)
        assertAccountFinalBalance(accountId2, 2100)
        transactionDao.deleteTransaction(t3)
        assertAccountFinalBalance(accountId1, 1000)
        assertAccountFinalBalance(accountId2, 2000)
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(t2, 2000)
    }

    @Test
    fun `should update running balance when inserting new transaction`() {
        // *  | time  | amount | balance
        // t1 | 11:00 | +1000  | +1000
        // t2 | 11:05 | -500   | +500
        // t3 | 12:00 | -250   | +250
        val t1 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = 1000,
                datetime = Instant.parse("2025-01-01T11:00:00Z")
            )
        )
        val t2 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = -500,
                datetime = Instant.parse("2025-01-01T11:05:00Z")
            )
        )
        val t3 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = -250,
                datetime = Instant.parse("2025-01-01T12:00:00Z")
            )
        )
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(t2, 500)
        assertFromAccountBalanceForTransaction(t3, 250)
        assertAccountFinalBalance(accountId1, 250)
        assertLastTransactionDatetime(accountId1, Instant.parse("2025-01-01T12:00:00Z"))
        // *  | time  | amount | balance
        // t1 | 11:00 | +1000  | +1000
        // t2 | 11:05 | -500   | +500
        // t3 | 12:00 | -250   | +250
        // t4 | 13:20 | +100   | +350 <- insert at the bottom
        val t4 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = 100,
                datetime = Instant.parse("2025-01-01T13:20:00Z")
            )
        )
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(t2, 500)
        assertFromAccountBalanceForTransaction(t3, 250)
        assertFromAccountBalanceForTransaction(t4, 350)
        assertAccountFinalBalance(accountId1, 350)
        assertLastTransactionDatetime(accountId1, Instant.parse("2025-01-01T13:20:00Z"))
        // *  | time  | amount | balance
        // t1 | 11:00 | +1000  | +1000
        // t2 | 11:05 | -500   | +500
        // t5 | 11:10 | -50    | +450 <- insert in the middle
        // t3 | 12:00 | -250   | +200
        // t4 | 13:20 | +100   | +300
        val t5 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = -50,
                datetime = Instant.parse("2025-01-01T11:10:00Z")
            )
        )
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(t2, 500)
        assertFromAccountBalanceForTransaction(t5, 450)
        assertFromAccountBalanceForTransaction(t3, 200)
        assertFromAccountBalanceForTransaction(t4, 300)
        assertAccountFinalBalance(accountId1, 300)
        assertLastTransactionDatetime(accountId1, Instant.parse("2025-01-01T13:20:00Z"))
        // *  | time  | amount | balance
        // t6 | 10:00 | +150   | +150 <- insert at the top
        // t1 | 11:00 | +1000  | +1150
        // t2 | 11:05 | -500   | +650
        // t5 | 11:10 | -50    | +600
        // t3 | 12:00 | -250   | +350
        // t4 | 13:20 | +100   | +450
        val t6 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = 150,
                datetime = Instant.parse("2025-01-01T10:00:00Z")
            )
        )
        assertFromAccountBalanceForTransaction(t6, 150)
        assertFromAccountBalanceForTransaction(t1, 1150)
        assertFromAccountBalanceForTransaction(t2, 650)
        assertFromAccountBalanceForTransaction(t5, 600)
        assertFromAccountBalanceForTransaction(t3, 350)
        assertFromAccountBalanceForTransaction(t4, 450)
        assertAccountFinalBalance(accountId1, 450)
        assertLastTransactionDatetime(accountId1, Instant.parse("2025-01-01T13:20:00Z"))
    }

    @Test
    fun `should update running balance when updating amount on existing transaction`() {
        // *  | time  | amount | balance
        // t1 | 11:00 | +1000  | +1000
        // t2 | 11:05 | -500   | +500
        // t3 | 12:00 | -250   | +250
        val t1 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = 1000,
                datetime = Instant.parse("2025-01-01T11:00:00Z")
            )
        )
        val t2 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = -500,
                datetime = Instant.parse("2025-01-01T11:05:00Z")
            )
        )
        val t3 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = -250,
                datetime = Instant.parse("2025-01-01T12:00:00Z")
            )
        )
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(t2, 500)
        assertFromAccountBalanceForTransaction(t3, 250)
        assertAccountFinalBalance(accountId1, 250)
        assertLastTransactionDatetime(accountId1, Instant.parse("2025-01-01T12:00:00Z"))
        // *  | time  | amount | balance
        // t1 | 11:00 | +1000  | +1000
        // t2 | 11:05 | -500   | +500
        // t3 | 12:00 | -350   | +150 <- update at the bottom
        transactionDao.upsertTransaction(t3.copy(fromAmount = -350))
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(t2, 500)
        assertFromAccountBalanceForTransaction(t3, 150)
        assertAccountFinalBalance(accountId1, 150)
        assertLastTransactionDatetime(accountId1, Instant.parse("2025-01-01T12:00:00Z"))
        // *  | time  | amount | balance
        // t1 | 11:00 | +1000  | +1000
        // t2 | 11:05 | -400   | +600 <- update in the middle
        // t3 | 12:00 | -350   | +250
        transactionDao.upsertTransaction(t2.copy(fromAmount = -400))
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(t2, 600)
        assertFromAccountBalanceForTransaction(t3, 250)
        assertAccountFinalBalance(accountId1, 250)
        assertLastTransactionDatetime(accountId1, Instant.parse("2025-01-01T12:00:00Z"))
        // *  | time  | amount | balance
        // t1 | 11:00 | +1200  | +1200 <- update at the top
        // t2 | 11:05 | -400   | +800
        // t3 | 12:00 | -350   | +450
        transactionDao.upsertTransaction(t1.copy(fromAmount = 1200))
        assertFromAccountBalanceForTransaction(t1, 1200)
        assertFromAccountBalanceForTransaction(t2, 800)
        assertFromAccountBalanceForTransaction(t3, 450)
        assertAccountFinalBalance(accountId1, 450)
        assertLastTransactionDatetime(accountId1, Instant.parse("2025-01-01T12:00:00Z"))
    }

    @Test
    fun `should update running balance when updating datetime on existing transaction`() {
        // *  | time  | amount | balance
        // t1 | 11:00 | +1000  | +1000
        // t2 | 11:05 | -500   | +500
        // t3 | 12:00 | -250   | +250
        val t1 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = 1000,
                datetime = Instant.parse("2025-01-01T11:00:00Z")
            )
        )
        val t2 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = -500,
                datetime = Instant.parse("2025-01-01T11:05:00Z")
            )
        )
        val t3 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = -250,
                datetime = Instant.parse("2025-01-01T12:00:00Z")
            )
        )
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(t2, 500)
        assertFromAccountBalanceForTransaction(t3, 250)
        assertAccountFinalBalance(accountId1, 250)
        assertLastTransactionDatetime(accountId1, Instant.parse("2025-01-01T12:00:00Z"))
        // *  | time  | amount | balance
        // t1 | 11:00 | +1000  | +1000
        // t3 | 11:01 | -250   | +750 <- move up
        // t2 | 11:05 | -500   | +250
        val t32 =
            transactionDao.upsertTransaction(t3.copy(datetime = Instant.parse("2025-01-01T11:01:00Z")))
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(t32, 750)
        assertFromAccountBalanceForTransaction(t2, 250)
        assertAccountFinalBalance(accountId1, 250)
        assertLastTransactionDatetime(accountId1, Instant.parse("2025-01-01T11:05:00Z"))
        // *  | time  | amount | balance
        // t1 | 11:00 | +1000  | +1000
        // t2 | 11:05 | -500   | +500
        // t3 | 12:05 | -250   | +250 <- move down
        val t33 =
            transactionDao.upsertTransaction(t3.copy(datetime = Instant.parse("2025-01-01T12:05:00Z")))
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(t2, 500)
        assertFromAccountBalanceForTransaction(t33, 250)
        assertAccountFinalBalance(accountId1, 250)
        assertLastTransactionDatetime(accountId1, Instant.parse("2025-01-01T12:05:00Z"))
    }

    @Test
    fun `should update running balance when updating account on existing transaction`() {
        // A1  | time  | amount | balance
        // t11 | 11:00 | +1000  | +1000
        // t12 | 11:05 | -500   | +500
        // A2  | time  | amount | balance
        // t21 | 11:00 | +900   | +900
        // t22 | 12:00 | -100   | +800
        val t11 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = 1000,
                datetime = Instant.parse("2025-01-01T11:00:00Z")
            )
        )
        val t12 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = -500,
                datetime = Instant.parse("2025-01-01T11:05:00Z")
            )
        )
        val t21 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId2,
                fromAmount = 900,
                datetime = Instant.parse("2025-01-01T11:00:00Z")
            )
        )
        val t22 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId2,
                fromAmount = -100,
                datetime = Instant.parse("2025-01-01T13:00:00Z")
            )
        )
        assertAccountFinalBalance(accountId1, 500)
        assertAccountFinalBalance(accountId2, 800)
        assertLastTransactionDatetime(accountId1, Instant.parse("2025-01-01T11:05:00Z"))
        assertLastTransactionDatetime(accountId2, Instant.parse("2025-01-01T13:00:00Z"))
        // A1  | time  | amount | balance
        // t11 | 11:00 | +1000  | +1000
        // t12 | 11:05 | -500   | +500
        // t22 | 12:00 | -100   | +400
        // A2  | time  | amount | balance
        // t21 | 11:00 | +900   | +900
        val t222 = transactionDao.upsertTransaction(t22.copy(fromAccountId = accountId1))
        assertFromAccountBalanceForTransaction(t11, 1000)
        assertFromAccountBalanceForTransaction(t12, 500)
        assertFromAccountBalanceForTransaction(t222, 400)
        assertAccountFinalBalance(accountId1, 400)
        assertFromAccountBalanceForTransaction(t21, 900)
        assertAccountFinalBalance(accountId2, 900)
        assertLastTransactionDatetime(accountId1, Instant.parse("2025-01-01T13:00:00Z"))
        assertLastTransactionDatetime(accountId2, Instant.parse("2025-01-01T11:00:00Z"))
    }

    @Test
    fun `should update running balance when deleting existing transaction`() {
        // *  | time  | amount | balance
        // t1 | 11:00 | +1000  | +1000
        // t2 | 11:05 | -500   | +500
        // t3 | 12:00 | -250   | +250
        // t4 | 13:00 | -50    | +200
        val t1 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = 1000,
                datetime = Instant.parse("2025-01-01T11:00:00Z")
            )
        )
        val t2 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = -500,
                datetime = Instant.parse("2025-01-01T11:05:00Z")
            )
        )
        val t3 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = -250,
                datetime = Instant.parse("2025-01-01T12:00:00Z")
            )
        )
        val t4 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = -50,
                datetime = Instant.parse("2025-01-01T13:00:00Z")
            )
        )
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(t2, 500)
        assertFromAccountBalanceForTransaction(t3, 250)
        assertFromAccountBalanceForTransaction(t4, 200)
        assertAccountFinalBalance(accountId1, 200)
        assertLastTransactionDatetime(accountId1, Instant.parse("2025-01-01T13:00:00Z"))
        // *  | time  | amount | balance
        // t1 | 11:00 | +1000  | +1000
        // t2 | 11:05 | -500   | +500
        // t3 | 12:00 | -250   | +250
        // t4 | 13:00 | *      | * <- delete at the bottom
        transactionDao.deleteTransaction(t4)
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(t2, 500)
        assertFromAccountBalanceForTransaction(t3, 250)
        assertAccountFinalBalance(accountId1, 250)
        assertLastTransactionDatetime(accountId1, Instant.parse("2025-01-01T12:00:00Z"))
        // *  | time  | amount | balance
        // t1 | 11:00 | +1000  | +1000
        // t2 | 11:05 | *      | * <- delete in the middle
        // t3 | 12:00 | -250   | +750
        transactionDao.deleteTransaction(t2)
        assertFromAccountBalanceForTransaction(t1, 1000)
        assertFromAccountBalanceForTransaction(t3, 750)
        assertAccountFinalBalance(accountId1, 750)
        assertLastTransactionDatetime(accountId1, Instant.parse("2025-01-01T12:00:00Z"))
        // *  | time  | amount | balance
        // t1 | 11:00 | *      | * <- delete at the top
        // t3 | 12:00 | -250   | -250
        transactionDao.deleteTransaction(t1)
        assertFromAccountBalanceForTransaction(t3, -250)
        assertAccountFinalBalance(accountId1, -250)
        assertLastTransactionDatetime(accountId1, Instant.parse("2025-01-01T12:00:00Z"))
    }

    @Test
    fun `should update running balance when inserting new transfer`() {
        // A1  | time  | amount | balance
        // t11 | 11:00 | +1000  | +1000
        // t12 | 11:05 | -500   | +500
        // t13 | 12:00 | -250   | +250
        // A2  | time  | amount | balance
        // t21 | 11:00 | +900   | +900
        // t22 | 12:00 | -100   | +800
        val t11 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = 1000,
                datetime = Instant.parse("2025-01-01T11:00:00Z")
            )
        )
        val t12 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = -500,
                datetime = Instant.parse("2025-01-01T11:05:00Z")
            )
        )
        val t13 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = -250,
                datetime = Instant.parse("2025-01-01T12:00:00Z")
            )
        )
        assertFromAccountBalanceForTransaction(t11, 1000)
        assertFromAccountBalanceForTransaction(t12, 500)
        assertFromAccountBalanceForTransaction(t13, 250)
        assertAccountFinalBalance(accountId1, 250)
        val t21 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId2,
                fromAmount = 900,
                datetime = Instant.parse("2025-01-01T11:00:00Z")
            )
        )
        val t22 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId2,
                fromAmount = -100,
                datetime = Instant.parse("2025-01-01T13:00:00Z")
            )
        )
        assertFromAccountBalanceForTransaction(t21, 900)
        assertFromAccountBalanceForTransaction(t22, 800)
        assertAccountFinalBalance(accountId2, 800)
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
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = -100,
                toAccountId = accountId2,
                toAmount = 100,
                datetime = Instant.parse("2025-01-01T12:30:00Z")
            )
        )
        assertFromAccountBalanceForTransaction(t11, 1000)
        assertFromAccountBalanceForTransaction(t12, 500)
        assertFromAccountBalanceForTransaction(t13, 250)
        assertFromAccountBalanceForTransaction(t14, 150)
        assertAccountFinalBalance(accountId1, 150)
        assertFromAccountBalanceForTransaction(t21, 900)
        assertToAccountBalanceForTransaction(t14, 1000)
        assertFromAccountBalanceForTransaction(t22, 900)
        assertAccountFinalBalance(accountId2, 900)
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
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = -50,
                toAccountId = accountId2,
                toAmount = 20,
                datetime = Instant.parse("2025-01-01T13:30:00Z")
            )
        )
        assertFromAccountBalanceForTransaction(t15, 100)
        assertAccountFinalBalance(accountId1, 100)
        assertToAccountBalanceForTransaction(t15, 920)
        assertAccountFinalBalance(accountId2, 920)
    }

    @Test
    fun `should update running balance when updating amount on existing transfer`() {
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
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = 1000,
                datetime = Instant.parse("2025-01-01T11:00:00Z")
            )
        )
        val t12 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = -500,
                datetime = Instant.parse("2025-01-01T11:05:00Z")
            )
        )
        val t13 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = -250,
                datetime = Instant.parse("2025-01-01T12:00:00Z")
            )
        )
        val t21 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId2,
                fromAmount = 900,
                datetime = Instant.parse("2025-01-01T11:00:00Z")
            )
        )
        val t22 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId2,
                fromAmount = -100,
                datetime = Instant.parse("2025-01-01T13:00:00Z")
            )
        )
        val t14 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = -100,
                toAccountId = accountId2,
                toAmount = 100,
                datetime = Instant.parse("2025-01-01T12:30:00Z")
            )
        )
        assertFromAccountBalanceForTransaction(t11, 1000)
        assertFromAccountBalanceForTransaction(t12, 500)
        assertFromAccountBalanceForTransaction(t13, 250)
        assertFromAccountBalanceForTransaction(t14, 150)
        assertAccountFinalBalance(accountId1, 150)
        assertFromAccountBalanceForTransaction(t21, 900)
        assertToAccountBalanceForTransaction(t14, 1000)
        assertFromAccountBalanceForTransaction(t22, 900)
        assertAccountFinalBalance(accountId2, 900)
        // A1  | time  | amount | balance
        // t11 | 11:00 | +1000  | +1000
        // t12 | 11:05 | -500   | +500
        // t13 | 12:00 | -250   | +250
        // t14 | 12:30 | -200   | +50 -> A2 <- update amount
        // A2  | time  | amount | balance
        // t21 | 11:00 | +900   | +900
        // t14 | 12:30 | +250   | +1150 <- A1 <- update amount
        // t22 | 13:00 | -100   | +1050
        val t142 = transactionDao.upsertTransaction(t14.copy(fromAmount = -200, toAmount = +250))
        assertFromAccountBalanceForTransaction(t11, 1000)
        assertFromAccountBalanceForTransaction(t12, 500)
        assertFromAccountBalanceForTransaction(t13, 250)
        assertFromAccountBalanceForTransaction(t142, 50)
        assertAccountFinalBalance(accountId1, 50)
        assertFromAccountBalanceForTransaction(t21, 900)
        assertToAccountBalanceForTransaction(t142, 1150)
        assertFromAccountBalanceForTransaction(t22, 1050)
        assertAccountFinalBalance(accountId2, 1050)
    }

    @Test
    fun `should update running balance when updating datetime on existing transfer`() {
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
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = 1000,
                datetime = Instant.parse("2025-01-01T11:00:00Z")
            )
        )
        val t12 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = -500,
                datetime = Instant.parse("2025-01-01T11:05:00Z")
            )
        )
        val t13 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = -250,
                datetime = Instant.parse("2025-01-01T12:00:00Z")
            )
        )
        val t21 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId2,
                fromAmount = 900,
                datetime = Instant.parse("2025-01-01T12:00:00Z")
            )
        )
        val t22 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId2,
                fromAmount = -100,
                datetime = Instant.parse("2025-01-01T13:00:00Z")
            )
        )
        val t14 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = -100,
                toAccountId = accountId2,
                toAmount = 100,
                datetime = Instant.parse("2025-01-01T12:30:00Z")
            )
        )
        assertFromAccountBalanceForTransaction(t11, 1000)
        assertFromAccountBalanceForTransaction(t12, 500)
        assertFromAccountBalanceForTransaction(t13, 250)
        assertFromAccountBalanceForTransaction(t14, 150)
        assertAccountFinalBalance(accountId1, 150)
        assertFromAccountBalanceForTransaction(t21, 900)
        assertToAccountBalanceForTransaction(t14, 1000)
        assertFromAccountBalanceForTransaction(t22, 900)
        assertAccountFinalBalance(accountId2, 900)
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
        assertAccountFinalBalance(accountId1, 150)
        assertToAccountBalanceForTransaction(t142, 100)
        assertFromAccountBalanceForTransaction(t21, 1000)
        assertFromAccountBalanceForTransaction(t22, 900)
        assertAccountFinalBalance(accountId2, 900)
    }

    @Test
    fun `should update running balance when updating account on existing transfer`() {
        // A1  | time  | amount | balance
        // t11 | 11:00 | +1000  | +1000
        // t12 | 12:30 | -100   | +900 -> A2
        // A2  | time  | amount | balance
        // t21 | 12:00 | +500   | +500
        // t12 | 12:30 | +100   | +600 <- A1
        // A3  | time  | amount | balance
        // t31 | 13:00 | +100   | +100
        val t11 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = 1000,
                datetime = Instant.parse("2025-01-01T11:00:00Z")
            )
        )
        val t21 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId2,
                fromAmount = 500,
                datetime = Instant.parse("2025-01-01T12:00:00Z")
            )
        )
        val t12 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = -100,
                toAccountId = accountId2,
                toAmount = 100,
                datetime = Instant.parse("2025-01-01T12:30:00Z")
            )
        )
        val t31 = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountId3,
                fromAmount = 100,
                datetime = Instant.parse("2025-01-01T13:00:00Z")
            )
        )
        assertFromAccountBalanceForTransaction(t11, 1000)
        assertFromAccountBalanceForTransaction(t12, 900)
        assertAccountFinalBalance(accountId1, 900)
        assertFromAccountBalanceForTransaction(t21, 500)
        assertToAccountBalanceForTransaction(t12, 600)
        assertAccountFinalBalance(accountId2, 600)
        assertFromAccountBalanceForTransaction(t31, 100)
        assertAccountFinalBalance(accountId3, 100)
        // A1  | time  | amount | balance
        // t11 | 11:00 | +1000  | +1000
        // t12 | 12:30 | -100   | +900 -> A3 <- update account
        // A2  | time  | amount | balance
        // t21 | 12:00 | +500   | +500
        // A3  | time  | amount | balance
        // t12 | 12:30 | +100   | +100 <- A1
        // t31 | 13:00 | +100   | +200
        val t122 = transactionDao.upsertTransaction(t12.copy(toAccountId = accountId3))
        assertFromAccountBalanceForTransaction(t11, 1000)
        assertFromAccountBalanceForTransaction(t122, 900)
        assertAccountFinalBalance(accountId1, 900)
        assertFromAccountBalanceForTransaction(t21, 500)
        assertAccountFinalBalance(accountId2, 500)
        assertToAccountBalanceForTransaction(t122, 100)
        assertFromAccountBalanceForTransaction(t31, 200)
        assertAccountFinalBalance(accountId3, 200)
    }
}
