package dev.jmakovicka.fintozzi.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException

@RunWith(AndroidJUnit4::class)
class AccountTest {
    private lateinit var currencyDao: CurrencyDao
    private lateinit var accountDao: AccountDao
    private lateinit var db: MainDatabase

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(
            context, MainDatabase::class.java).build()
        accountDao = db.accountDao()
        currencyDao = db.currencyDao()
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

        db.clearAllTables()
    }
}
