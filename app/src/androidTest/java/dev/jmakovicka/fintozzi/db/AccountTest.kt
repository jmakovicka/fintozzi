package dev.jmakovicka.fintozzi.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.entities.CategoryEntity
import dev.jmakovicka.fintozzi.db.entities.TransactionEntity
import dev.jmakovicka.fintozzi.db.entities.TransactionEntityKey
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException

@RunWith(AndroidJUnit4::class)
class AccountTest {
    private lateinit var currencyDao: CurrencyDao
    private lateinit var accountDao: AccountDao
    private lateinit var categoryDao: CategoryDao
    private lateinit var transactionDao: TransactionDao
    private lateinit var db: MainDatabase

    private var accountId1: Long = 0
    private var accountId2: Long = 0
    private var accountId3: Long = 0

    private lateinit var currencyIds: List<Long>
    private lateinit var categoryIds1: List<Long>
    private lateinit var categoryIds2: List<Long>

    private fun assertAccountBalances(vararg expectedBalances: Pair<Long, Long>) {
        for ((accountId, expectedBalance) in expectedBalances) {
            assertEquals(expectedBalance, transactionDao.getTotalAmountForAccount(accountId))
        }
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

        val currency = createDefaultCurrency()
        currencyIds = currencyDao.insertAll(currency)

        accountId1 = accountDao.insertAll(createDefaultAccount(currencyIds[0])).first()
        accountId2 = accountDao.insertAll(createDefaultAccount(currencyIds[0])).first()
        accountId3 = accountDao.insertAll(createDefaultAccount(currencyIds[0])).first()

        categoryIds1 =
            categoryDao.insertAll(CategoryEntity(title = "A"), CategoryEntity(title = "B"))
        categoryIds2 =
            categoryDao.insertAll(
                CategoryEntity(title = "A1", parentId = categoryIds1[0]),
                CategoryEntity(title = "A2", parentId = categoryIds1[0])
            )
        categoryDao.insertAll(
            CategoryEntity(title = "AA1", parentId = categoryIds2[0])
        )
    }

    @After
    @Throws(IOException::class)
    fun closeDb() {
        db.close()
    }

    @Test
    fun shouldUpdateAccountTotalWhenCreditTransactionIsAdded() {
        transactionDao.insert(TransactionEntity(fromAccountId = accountId1, fromAmount = 1000))
        assertAccountBalances(accountId1 to 1000)

        transactionDao.insert(TransactionEntity(fromAccountId = accountId1, fromAmount = 1234))
        assertAccountBalances(accountId1 to 2234)
    }

    @Test
    fun shouldUpdateAccountTotalWhenDebitTransactionIsAdded() {
        transactionDao.insert(TransactionEntity(fromAccountId = accountId1, fromAmount = -1000))
        assertAccountBalances(accountId1 to -1000)

        transactionDao.insert(TransactionEntity(fromAccountId = accountId1, fromAmount = -1234))
        assertAccountBalances(accountId1 to -2234)
    }

    @Test
    fun shouldUpdateAccountTotalWhenCreditTransactionIsUpdatedWithBiggerAmount() {
        val transaction1 = TransactionEntity(fromAccountId = accountId1, fromAmount = 1000)
        val transactionId = transactionDao.insert(transaction1)
        assertAccountBalances(accountId1 to 1000)

        val transaction2 = transaction1.copy(id = transactionId, fromAmount = 1234)
        transactionDao.upsert(transaction2)
        assertAccountBalances(accountId1 to 1234)
    }

    @Test
    fun shouldUpdateAccountTotalWhenCreditTransactionIsUpdatedWithLesserAmount() {
        val transaction1 = TransactionEntity(fromAccountId = accountId1, fromAmount = 1000)
        val transactionId = transactionDao.insert(transaction1)
        assertAccountBalances(accountId1 to 1000)

        val transaction2 = transaction1.copy(id = transactionId, fromAmount = 900)
        transactionDao.upsert(transaction2)
        assertAccountBalances(accountId1 to 900)
    }

    @Test
    fun shouldUpdateAccountTotalWhenDebitTransactionIsUpdatedWithLesserAmount() {
        val transaction1 = TransactionEntity(fromAccountId = accountId1, fromAmount = -1000)
        val transactionId = transactionDao.insert(transaction1)
        assertAccountBalances(accountId1 to -1000)

        val transaction2 = transaction1.copy(id = transactionId, fromAmount = -900)
        transactionDao.upsert(transaction2)
        assertAccountBalances(accountId1 to -900)
    }

    @Test
    fun shouldUpdateAccountTotalWhenDebitTransactionIsUpdatedWithBiggerAmount() {
        val transaction1 = TransactionEntity(fromAccountId = accountId1, fromAmount = -1000)
        val transactionId = transactionDao.insert(transaction1)
        assertAccountBalances(accountId1 to -1000)

        val transaction2 = transaction1.copy(id = transactionId, fromAmount = -1920)
        transactionDao.upsert(transaction2)
        assertAccountBalances(accountId1 to -1920)
    }

    @Test
    fun shouldUpdateAccountTotalWhenCreditTransactionIsConvertedToDebitAndBack() {
        val transaction1 = TransactionEntity(fromAccountId = accountId1, fromAmount = 1000)
        val transactionId = transactionDao.insert(transaction1)
        assertAccountBalances(accountId1 to 1000)

        val transaction2 = transaction1.copy(id = transactionId, fromAmount = -550)
        transactionDao.upsert(transaction2)
        assertAccountBalances(accountId1 to -550)

        val transaction3 = transaction1.copy(id = transactionId, fromAmount = 226)
        transactionDao.upsert(transaction3)
        assertAccountBalances(accountId1 to 226)
    }

    @Test
    fun shouldUpdateAccountTotalWhenDebitTransactionIsConvertedToCreditAndBack() {
        val transaction1 = TransactionEntity(fromAccountId = accountId1, fromAmount = -1000)
        val transactionId = transactionDao.insert(transaction1)
        assertAccountBalances(accountId1 to -1000)

        val transaction2 = transaction1.copy(id = transactionId, fromAmount = 245)
        transactionDao.upsert(transaction2)
        assertAccountBalances(accountId1 to 245)

        val transaction3 = transaction1.copy(id = transactionId, fromAmount = -110)
        transactionDao.upsert(transaction3)
        assertAccountBalances(accountId1 to -110)

    }

    @Test
    fun shouldUpdateAccountTotalAfterMixOfDebitAndCreditTransactions() {
        val transaction1 = TransactionEntity(fromAccountId = accountId1, fromAmount = 1000)
        val transactionId1 = transactionDao.insert(transaction1)
        assertAccountBalances(accountId1 to 1000)

        val transaction2 = transaction1.copy(id = transactionId1, fromAmount = 900)
        transactionDao.upsert(transaction2)
        assertAccountBalances(accountId1 to 900)

        val transaction3 = TransactionEntity(fromAccountId = accountId1, fromAmount = -123)
        val transactionId3 = transactionDao.insert(transaction3)
        assertAccountBalances(accountId1 to 777)

        val transaction4 = transaction3.copy(id = transactionId3, fromAmount = -120)
        transactionDao.upsert(transaction4)
        assertAccountBalances(accountId1 to 780)

        val transaction5 = TransactionEntity(fromAccountId = accountId1, fromAmount = 100)
        transactionDao.insert(transaction5)
        assertAccountBalances(accountId1 to 880)

        val transaction6 = TransactionEntity(fromAccountId = accountId1, fromAmount = -80)
        transactionDao.insert(transaction6)
        assertAccountBalances(accountId1 to 800)
    }

    @Test
    fun shouldUpdateAccountTotalWhenTransactionIsDeleted() {
        transactionDao.insert(TransactionEntity(fromAccountId = accountId1, fromAmount = 1000))
        assertAccountBalances(accountId1 to 1000)

        val transactionId2 =
            transactionDao.insert(TransactionEntity(fromAccountId = accountId1, fromAmount = 1234))
        assertAccountBalances(accountId1 to 2234)

        val transaction3 = TransactionEntity(fromAccountId = accountId1, fromAmount = -234)
        transactionDao.insert(transaction3)
        assertAccountBalances(accountId1 to 2000)

        transactionDao.delete(TransactionEntityKey(id = transactionId2))
        assertAccountBalances(accountId1 to 766)
    }

    @Test
    fun shouldUpdateAccountsTotalWhenTransferIsAdded() {
        transactionDao.insert(TransactionEntity(fromAccountId = accountId1, fromAmount = 1000))
        transactionDao.insert(TransactionEntity(fromAccountId = accountId2, fromAmount = 2000))
        assertAccountBalances(accountId1 to 1000, accountId2 to 2000)

        val transaction3 = TransactionEntity(
            fromAccountId = accountId1,
            fromAmount = -500,
            toAccountId = accountId2,
            toAmount = 400
        )
        transactionDao.insert(transaction3)
        assertAccountBalances(accountId1 to 500, accountId2 to 2400)
    }

    @Test
    fun shouldUpdateAccountsTotalWhenTransferIsUpdated() {
        val transaction1 = TransactionEntity(fromAccountId = accountId1, fromAmount = 1000)
        transactionDao.insert(transaction1)
        val transaction2 = TransactionEntity(fromAccountId = accountId2, fromAmount = 2000)
        transactionDao.insert(transaction2)
        assertAccountBalances(accountId1 to 1000, accountId2 to 2000)

        val transaction3 = TransactionEntity(
            fromAccountId = accountId1,
            fromAmount = -500,
            toAccountId = accountId2,
            toAmount = 400
        )
        val transactionId3 = transactionDao.insert(transaction3)
        assertAccountBalances(accountId1 to 500, accountId2 to 2400)

        val transaction4 = transaction3.copy(id = transactionId3, fromAmount = -600, toAmount = 500)
        transactionDao.upsert(transaction4)
        assertAccountBalances(accountId1 to 400, accountId2 to 2500)
    }

    @Test
    fun shouldUpdateAccountsTotalWhenTransferIsDeleted() {
        transactionDao.insert(TransactionEntity(fromAccountId = accountId1, fromAmount = 1000))
        transactionDao.insert(TransactionEntity(fromAccountId = accountId2, fromAmount = 2000))
        assertAccountBalances(accountId1 to 1000, accountId2 to 2000)

        val transaction3 = TransactionEntity(
            fromAccountId = accountId1,
            fromAmount = -500,
            toAccountId = accountId2,
            toAmount = 400
        )
        val transactionId3 = transactionDao.insert(transaction3)
        assertAccountBalances(accountId1 to 500, accountId2 to 2400)

        transactionDao.delete(TransactionEntityKey(id = transactionId3))
        assertAccountBalances(accountId1 to 1000, accountId2 to 2000)
    }

    @Test
    fun shouldUpdateAccountTotalWhenRegularSplitIsAdded() {
        val transaction1 = TransactionEntity(fromAccountId = accountId1, fromAmount = 1000)
        transactionDao.insert(transaction1)
        assertAccountBalances(accountId1 to 1000)

        transactionDao.insertWithSplits(
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = -500
            ),
            listOf(
                TransactionEntity(
                    fromAccountId = accountId1,
                    fromAmount = -400,
                    categoryId = categoryIds2[0]
                ),
                TransactionEntity(
                    fromAccountId = accountId1,
                    fromAmount = -100,
                    categoryId = categoryIds2[1]
                )
            )
        )

        assertAccountBalances(accountId1 to 500)
    }

    @Test
    fun shouldUpdateAccountTotalWhenRegularSplitIsUpdated() {
        val transaction1 = TransactionEntity(fromAccountId = accountId1, fromAmount = 1000)
        transactionDao.insert(transaction1)
        assertAccountBalances(accountId1 to 1000)

        val transaction2 = TransactionEntity(
            fromAccountId = accountId1,
            fromAmount = 500
        )
        val transactionId2 = transactionDao.insertWithSplits(
            transaction2,
            listOf(
                TransactionEntity(
                    fromAccountId = accountId1,
                    fromAmount = 400,
                    categoryId = categoryIds2[0]
                ),
                TransactionEntity(
                    fromAccountId = accountId1,
                    fromAmount = 100,
                    categoryId = categoryIds2[1]
                )
            )
        )
        assertAccountBalances(accountId1 to 1500)

        val splits = transactionDao.getSplitsForTransaction(transactionId2)
        assertEquals(2, splits.size)

        val transaction3 = transaction2.copy(id = transactionId2, fromAmount = 800)
        val splits3 = listOf(splits[0].copy(fromAmount = 500), splits[1].copy(fromAmount = 300))
        transactionDao.upsertWithSplits(transaction3, splits3)
        assertAccountBalances(accountId1 to 1800)
    }

    @Test
    fun shouldUpdateAccountTotalWhenRegularSplitIsDeleted() {
        val transaction1 = TransactionEntity(fromAccountId = accountId1, fromAmount = 1000)
        transactionDao.insert(transaction1)
        assertAccountBalances(accountId1 to 1000)

        val transaction2 = TransactionEntity(
            fromAccountId = accountId1,
            fromAmount = 500
        )
        val transactionId2 = transactionDao.insertWithSplits(
            transaction2,
            listOf(
                TransactionEntity(
                    fromAccountId = accountId1,
                    fromAmount = 400,
                    categoryId = categoryIds2[0]
                ),
                TransactionEntity(
                    fromAccountId = accountId1,
                    fromAmount = 100,
                    categoryId = categoryIds2[1]
                )
            )
        )
        assertAccountBalances(accountId1 to 1500)

        transactionDao.delete(TransactionEntityKey(id = transactionId2))
        assertAccountBalances(accountId1 to 1000)
    }

    @Test
    fun shouldUpdateAccountTotalWhenTransferSplitIsAdded() {
        transactionDao.insert(TransactionEntity(fromAccountId = accountId1, fromAmount = 1000))
        transactionDao.insert(TransactionEntity(fromAccountId = accountId2, fromAmount = 2000))
        assertAccountBalances(accountId1 to 1000, accountId2 to 2000)

        transactionDao.insertWithSplits(
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = -500
            ),
            listOf(
                TransactionEntity(
                    fromAccountId = accountId1,
                    fromAmount = -500,
                    toAccountId = accountId2,
                    toAmount = 200,
                )
            )
        )
        assertAccountBalances(accountId1 to 500, accountId2 to 2200)
    }

    @Test
    fun shouldUpdateAccountTotalWhenTransferSplitIsUpdated() {
        transactionDao.insert(TransactionEntity(fromAccountId = accountId1, fromAmount = 1000))
        transactionDao.insert(TransactionEntity(fromAccountId = accountId2, fromAmount = 2000))
        assertAccountBalances(accountId1 to 1000, accountId2 to 2000)

        val transaction3 = TransactionEntity(
            fromAccountId = accountId1,
            fromAmount = -500
        )

        val transactionId3 = transactionDao.insertWithSplits(
            transaction3,
            listOf(
                TransactionEntity(
                    fromAccountId = accountId1,
                    fromAmount = -500,
                    toAccountId = accountId2,
                    toAmount = 200,
                )
            )
        )
        assertAccountBalances(accountId1 to 500, accountId2 to 2200)

        val splits = transactionDao.getSplitsForTransaction(transactionId3)
        assertEquals(1, splits.size)

        val transaction4 = transaction3.copy(id = transactionId3, fromAmount = -400)
        val splits4 = listOf(splits[0].copy(fromAmount = -400, toAmount = 100))
        transactionDao.upsertWithSplits(transaction4, splits4)

        assertAccountBalances(accountId1 to 600, accountId2 to 2100)
    }

    @Test
    fun shouldUpdateAccountTotalWhenTransferSplitIsDeleted() {
        transactionDao.insert(TransactionEntity(fromAccountId = accountId1, fromAmount = 1000))
        transactionDao.insert(TransactionEntity(fromAccountId = accountId2, fromAmount = 2000))
        assertAccountBalances(accountId1 to 1000, accountId2 to 2000)

        val transactionId3 = transactionDao.insertWithSplits(
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = -500
            ),
            listOf(
                TransactionEntity(
                    fromAccountId = accountId1,
                    fromAmount = -500,
                    toAccountId = accountId2,
                    toAmount = 200,
                )
            )
        )
        assertAccountBalances(accountId1 to 500, accountId2 to 2200)

        transactionDao.delete(TransactionEntityKey(id = transactionId3))
        assertAccountBalances(accountId1 to 1000, accountId2 to 2000)
    }

    @Test
    fun shouldUpdateAccountTotalWhenTransferSplitWithMultipleTransfersIsAdded() {
        transactionDao.insert(TransactionEntity(fromAccountId = accountId1, fromAmount = 2000))
        transactionDao.insert(TransactionEntity(fromAccountId = accountId2, fromAmount = 3000))
        transactionDao.insert(TransactionEntity(fromAccountId = accountId3, fromAmount = 4000))
        assertAccountBalances(
            accountId1 to 2000,
            accountId2 to 3000,
            accountId3 to 4000
        )

        transactionDao.insertWithSplits(
            TransactionEntity(
                fromAccountId = accountId1,
                fromAmount = -1000
            ),
            listOf(
                TransactionEntity(
                    fromAccountId = accountId1,
                    fromAmount = -100,
                    toAccountId = accountId2,
                    toAmount = 50,
                ),
                TransactionEntity(
                    fromAccountId = accountId1,
                    fromAmount = -200,
                    toAccountId = accountId2,
                    toAmount = 60,
                ),
                TransactionEntity(
                    fromAccountId = accountId1,
                    fromAmount = -300,
                    toAccountId = accountId2,
                    toAmount = 70,
                ),
                TransactionEntity(
                    fromAccountId = accountId1,
                    fromAmount = -100,
                    toAccountId = accountId3,
                    toAmount = 80,
                ),
                TransactionEntity(
                    fromAccountId = accountId1,
                    fromAmount = -300,
                    toAccountId = accountId3,
                    toAmount = 90,
                ),
            )
        )
        assertAccountBalances(
            accountId1 to 1000,
            accountId2 to 3180,
            accountId3 to 4170
        )
    }
}
