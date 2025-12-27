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

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(
            context, MainDatabase::class.java).build()
        accountDao = db.accountDao()
        currencyDao = db.currencyDao()
        transactionDao = db.transactionDao()
    }

    @After
    @Throws(IOException::class)
    fun closeDb() {
        db.close()
    }

    @Test
    fun createAccount() {
        val c1 = createDefaultCurrency()
        currencyDao.insertAll(c1)
        val a1 = createDefaultAccount(c1)
        accountDao.insertAll(a1)

        val total = transactionDao.getTotalAmountForAccount(a1.id)
        println("total $total")
        db.clearAllTables()
    }

    @Test
    fun shouldUpdateAccountTotalWhenCreditTransactionIsAdded() {
        val c1 = createDefaultCurrency()
        currencyDao.insertAll(c1)
        val a1 = createDefaultAccount(c1)
        val a1id = accountDao.insertAll(a1).first()

        transactionDao.insertAll(TransactionEntity(fromAccountId = a1id, fromAmount = 1000))
        assertEquals(1000, transactionDao.getTotalAmountForAccount(a1id))

        transactionDao.insertAll(TransactionEntity(fromAccountId = a1id, fromAmount = 1234))
        assertEquals(2234, transactionDao.getTotalAmountForAccount(a1id))

    }
}
