package dev.jmakovicka.fintozzi.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.entities.TransactionEntity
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
    private lateinit var transactionDao: TransactionDao
    private lateinit var db: MainDatabase
    private var accountId1: Long = 0
    private var accountId2: Long = 0

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(
            context, MainDatabase::class.java).build()
        accountDao = db.accountDao()
        currencyDao = db.currencyDao()
        transactionDao = db.transactionDao()

        val currency = createDefaultCurrency()
        currencyDao.insertAll(currency)
        accountId1 = accountDao.insertAll(createDefaultAccount(currency)).first()
        accountId2 = accountDao.insertAll(createDefaultAccount(currency)).first()
    }

    @After
    @Throws(IOException::class)
    fun closeDb() {
        db.close()
    }

    @Test
    fun shouldUpdateAccountTotalWhenCreditTransactionIsAdded() {
        transactionDao.insert(TransactionEntity(fromAccountId = accountId1, fromAmount = 1000))
        assertEquals(1000, transactionDao.getTotalAmountForAccount(accountId1))

        transactionDao.insert(TransactionEntity(fromAccountId = accountId1, fromAmount = 1234))
        assertEquals(2234, transactionDao.getTotalAmountForAccount(accountId1))
    }

    @Test
    fun shouldUpdateAccountTotalWhenDebitTransactionIsAdded() {
        transactionDao.insert(TransactionEntity(fromAccountId = accountId1, fromAmount = -1000))
        assertEquals(-1000, transactionDao.getTotalAmountForAccount(accountId1))

        transactionDao.insert(TransactionEntity(fromAccountId = accountId1, fromAmount = -1234))
        assertEquals(-2234, transactionDao.getTotalAmountForAccount(accountId1))
    }

    @Test
    fun shouldUpdateAccountTotalWhenCreditTransactionIsUpdatedWithBiggerAmount() {
        val transaction1 = TransactionEntity(fromAccountId = accountId1, fromAmount = 1000)
        val transactionId = transactionDao.insert(transaction1)
        assertEquals(1000, transactionDao.getTotalAmountForAccount(accountId1))

        val transaction2 = transaction1.copy(id = transactionId, fromAmount = 1234)
        transactionDao.upsert(transaction2)
        assertEquals(1234, transactionDao.getTotalAmountForAccount(accountId1))
    }

    @Test
    fun shouldUpdateAccountTotalWhenCreditTransactionIsUpdatedWithLesserAmount() {
        val transaction1 = TransactionEntity(fromAccountId = accountId1, fromAmount = 1000)
        val transactionId = transactionDao.insert(transaction1)
        assertEquals(1000, transactionDao.getTotalAmountForAccount(accountId1))

        val transaction2 = transaction1.copy(id = transactionId, fromAmount = 900)
        transactionDao.upsert(transaction2)
        assertEquals(900, transactionDao.getTotalAmountForAccount(accountId1))
    }

    @Test
    fun shouldUpdateAccountTotalWhenDebitTransactionIsUpdatedWithLesserAmount() {
        val transaction1 = TransactionEntity(fromAccountId = accountId1, fromAmount = -1000)
        val transactionId = transactionDao.insert(transaction1)
        assertEquals(-1000, transactionDao.getTotalAmountForAccount(accountId1))

        val transaction2 = transaction1.copy(id = transactionId, fromAmount = -900)
        transactionDao.upsert(transaction2)
        assertEquals(-900, transactionDao.getTotalAmountForAccount(accountId1))
    }

    @Test
    fun shouldUpdateAccountTotalWhenDebitTransactionIsUpdatedWithBiggerAmount() {
        val transaction1 = TransactionEntity(fromAccountId = accountId1, fromAmount = -1000)
        val transactionId = transactionDao.insert(transaction1)
        assertEquals(-1000, transactionDao.getTotalAmountForAccount(accountId1))

        val transaction2 = transaction1.copy(id = transactionId, fromAmount = -1920)
        transactionDao.upsert(transaction2)
        assertEquals(-1920, transactionDao.getTotalAmountForAccount(accountId1))
    }

    @Test
    fun shouldUpdateAccountTotalWhenCreditTransactionIsConvertedToDebitAndBack() {
        val transaction1 = TransactionEntity(fromAccountId = accountId1, fromAmount = 1000)
        val transactionId = transactionDao.insert(transaction1)
        assertEquals(1000, transactionDao.getTotalAmountForAccount(accountId1))

        val transaction2 = transaction1.copy(id = transactionId, fromAmount = -550)
        transactionDao.upsert(transaction2)
        assertEquals(-550, transactionDao.getTotalAmountForAccount(accountId1))

        val transaction3 = transaction1.copy(id = transactionId, fromAmount = 226)
        transactionDao.upsert(transaction3)
        assertEquals(226, transactionDao.getTotalAmountForAccount(accountId1))
    }

    @Test
    fun shouldUpdateAccountTotalWhenDebitTransactionIsConvertedToCreditAndBack() {
        val transaction1 = TransactionEntity(fromAccountId = accountId1, fromAmount = -1000)
        val transactionId = transactionDao.insert(transaction1)
        assertEquals(-1000, transactionDao.getTotalAmountForAccount(accountId1))

        val transaction2 = transaction1.copy(id = transactionId, fromAmount = 245)
        transactionDao.upsert(transaction2)
        assertEquals(245, transactionDao.getTotalAmountForAccount(accountId1))

        val transaction3 = transaction1.copy(id = transactionId, fromAmount = -110)
        transactionDao.upsert(transaction3)
        assertEquals(-110, transactionDao.getTotalAmountForAccount(accountId1))

    }

    @Test
    fun shouldUpdateAccountTotalAfterMixOfDebitAndCreditTransactions() {
        val transaction1 = TransactionEntity(fromAccountId = accountId1, fromAmount = 1000)
        val transactionId1 = transactionDao.insert(transaction1)
        assertEquals(1000, transactionDao.getTotalAmountForAccount(accountId1))

        val transaction2 = transaction1.copy(id = transactionId1, fromAmount = 900)
        transactionDao.upsert(transaction2)
        assertEquals(900, transactionDao.getTotalAmountForAccount(accountId1))

        val transaction3 = TransactionEntity(fromAccountId = accountId1, fromAmount = -123)
        val transactionId3 = transactionDao.insert(transaction3)
        assertEquals(777, transactionDao.getTotalAmountForAccount(accountId1))

        val transaction4 = transaction3.copy(id = transactionId3, fromAmount = -120)
        transactionDao.upsert(transaction4)
        assertEquals(780, transactionDao.getTotalAmountForAccount(accountId1))

        val transaction5 = TransactionEntity(fromAccountId = accountId1, fromAmount = 100)
        transactionDao.insert(transaction5)
        assertEquals(880, transactionDao.getTotalAmountForAccount(accountId1))

        val transaction6 = TransactionEntity(fromAccountId = accountId1, fromAmount = -80)
        transactionDao.insert(transaction6)
        assertEquals(800, transactionDao.getTotalAmountForAccount(accountId1))
    }

    @Test
    fun shouldUpdateAccountTotalWhenTransactionIsDeleted() {
        val transaction1 = TransactionEntity(fromAccountId = accountId1, fromAmount = 1000)
        transactionDao.insert(transaction1)
        assertEquals(1000, transactionDao.getTotalAmountForAccount(accountId1))

        val transaction2 = TransactionEntity(fromAccountId = accountId1, fromAmount = 1234)
        val transactionId2 = transactionDao.insert(transaction2)
        assertEquals(2234, transactionDao.getTotalAmountForAccount(accountId1))

        val transaction3 = TransactionEntity(fromAccountId = accountId1, fromAmount = -234)
        transactionDao.insert(transaction3)
        assertEquals(2000, transactionDao.getTotalAmountForAccount(accountId1))

        transactionDao.delete(TransactionEntity(id = transactionId2))
        assertEquals(766, transactionDao.getTotalAmountForAccount(accountId1))
    }

    @Test
    fun shouldUpdateAccountsTotalWhenTransferIsAdded() {
        val transaction1 = TransactionEntity(fromAccountId = accountId1, fromAmount = 1000)
        transactionDao.insert(transaction1)
        val transaction2 = TransactionEntity(fromAccountId = accountId2, fromAmount = 2000)
        transactionDao.insert(transaction2)
        assertEquals(1000, transactionDao.getTotalAmountForAccount(accountId1))
        assertEquals(2000, transactionDao.getTotalAmountForAccount(accountId2))

        val transaction3 = TransactionEntity(
            fromAccountId = accountId1,
            fromAmount = -500,
            toAccountId = accountId2,
            toAmount = 400
        )
        transactionDao.insert(transaction3)
        assertEquals(500, transactionDao.getTotalAmountForAccount(accountId1))
        assertEquals(2400, transactionDao.getTotalAmountForAccount(accountId2))
    }

    @Test
    fun shouldUpdateAccountsTotalWhenTransferIsUpdated() {
        val transaction1 = TransactionEntity(fromAccountId = accountId1, fromAmount = 1000)
        transactionDao.insert(transaction1)
        val transaction2 = TransactionEntity(fromAccountId = accountId2, fromAmount = 2000)
        transactionDao.insert(transaction2)
        assertEquals(1000, transactionDao.getTotalAmountForAccount(accountId1))
        assertEquals(2000, transactionDao.getTotalAmountForAccount(accountId2))

        val transaction3 = TransactionEntity(
            fromAccountId = accountId1,
            fromAmount = -500,
            toAccountId = accountId2,
            toAmount = 400
        )
        val transactionId3 = transactionDao.insert(transaction3)
        assertEquals(500, transactionDao.getTotalAmountForAccount(accountId1))
        assertEquals(2400, transactionDao.getTotalAmountForAccount(accountId2))

        val transaction4 = transaction3.copy(id = transactionId3, fromAmount = -600, toAmount = 500)
        transactionDao.upsert(transaction4)
        assertEquals(400, transactionDao.getTotalAmountForAccount(accountId1))
        assertEquals(2500, transactionDao.getTotalAmountForAccount(accountId2))
    }

    @Test
    fun shouldUpdateAccountsTotalWhenTransferIsDeleted() {
        val transaction1 = TransactionEntity(fromAccountId = accountId1, fromAmount = 1000)
        transactionDao.insert(transaction1)
        val transaction2 = TransactionEntity(fromAccountId = accountId2, fromAmount = 2000)
        transactionDao.insert(transaction2)
        assertEquals(1000, transactionDao.getTotalAmountForAccount(accountId1))
        assertEquals(2000, transactionDao.getTotalAmountForAccount(accountId2))

        val transaction3 = TransactionEntity(
            fromAccountId = accountId1,
            fromAmount = -500,
            toAccountId = accountId2,
            toAmount = 400
        )
        val transactionId3 = transactionDao.insert(transaction3)
        assertEquals(500, transactionDao.getTotalAmountForAccount(accountId1))
        assertEquals(2400, transactionDao.getTotalAmountForAccount(accountId2))

        transactionDao.delete(TransactionEntity(id = transactionId3))
        assertEquals(1000, transactionDao.getTotalAmountForAccount(accountId1))
        assertEquals(2000, transactionDao.getTotalAmountForAccount(accountId2))
    }
}
