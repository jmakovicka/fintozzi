package dev.jmakovicka.fintozzi.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.BlotterDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.di.AppModule
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import javax.inject.Inject

@RunWith(AndroidJUnit4::class)
@HiltAndroidTest
@UninstallModules(AppModule::class)
class TransactionDaoTest {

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
    lateinit var transactionDao: TransactionDao

    @Inject
    lateinit var blotterDao: BlotterDao

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun testCanInsertTransaction() = runBlocking {
        val transactions = transactionDao.getAll()
        assertEquals(0, transactions.size)
    }

    @Test
    fun `blotter entry loads root category with null parentId`() = runBlocking {
        val currencyIds = createCurrencies(
            currencyDao,
            listOf(Currency(title = "Euro", name = "EUR", symbol = "€"))
        )
        val accountIds = createAccounts(accountDao, mapOf("Cash" to "EUR"), currencyIds)
        val categoryIds = createDefaultCategories(categoryDao)

        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash"]!!,
                categoryId = categoryIds["A"],
                fromAmount = -1000
            )
        )

        val entries = blotterDao.getTransactionsForAccount(accountIds["Cash"]!!)
        assertEquals(1, entries.size)
        assertNotNull(entries.single().category)
        assertEquals("A", entries.single().category!!.title)
        assertNull(entries.single().category!!.parentId)
    }
}
