package dev.jmakovicka.fintozzi.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dev.jmakovicka.fintozzi.data.csv.CsvImportError
import dev.jmakovicka.fintozzi.data.csv.CsvImportException
import dev.jmakovicka.fintozzi.data.repository.CsvImportRepository
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.PayeeDao
import dev.jmakovicka.fintozzi.db.dao.ProjectDao
import dev.jmakovicka.fintozzi.db.dao.RunningBalanceDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.Project
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.di.AppModule
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.StringReader
import javax.inject.Inject
import kotlin.time.Instant

@RunWith(AndroidJUnit4::class)
@HiltAndroidTest
@UninstallModules(AppModule::class)
class CsvImportRepositoryTest {

    @get:Rule
    var hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var db: MainDatabase

    @Inject
    lateinit var csvImportRepository: CsvImportRepository

    @Inject
    lateinit var accountDao: AccountDao

    @Inject
    lateinit var currencyDao: CurrencyDao

    @Inject
    lateinit var categoryDao: CategoryDao

    @Inject
    lateinit var payeeDao: PayeeDao

    @Inject
    lateinit var projectDao: ProjectDao

    @Inject
    lateinit var transactionDao: TransactionDao

    @Inject
    lateinit var runningBalanceDao: RunningBalanceDao

    private val utc = TimeZone.UTC

    private fun instant(year: Int, month: Int, day: Int, hour: Int = 0): Instant =
        LocalDateTime(LocalDate(year, month, day), LocalTime(hour, 0, 0)).toInstant(utc)

    @Before
    fun setup() {
        hiltRule.inject()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun importsTransactionsAutoCreatesEntitiesAndRebuildsRunningBalances() = runBlocking {
        val eurId = CurrencyId(
            currencyDao.insert(Currency(name = "EUR", title = "Euro", symbol = "€", isDefault = true)),
        )
        val accountId = AccountId(
            accountDao.insert(
                Account(
                    title = "Main Checking",
                    creationDatetime = instant(2026, 1, 1),
                    currencyId = eurId,
                ),
            ),
        )
        // Seed an existing transaction on 2026-03-10 (+100.00 EUR) so we verify chronological
        // running balance rebuilding when importing both earlier and later CSV rows.
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountId,
                fromAmount = 100_00L,
                datetime = instant(2026, 3, 10, 12),
                note = "Initial deposit",
            ),
        )
        // Seed existing root category, payee, and project to verify reuse without duplication.
        val existingFoodId = CategoryId(
            categoryDao.insert(Category(title = "Food", type = CategoryType.EXPENSE)),
        )
        payeeDao.insert(Payee(title = "Bakery"))
        projectDao.insert(Project(title = "Vacation"))

        val csv = """
            date,time,amount,currency,original amount,original currency,category,parent,payee,project,note,status
            2026-03-05,09:00:00,-25.00,EUR,,,Groceries,Food,Bakery,No project,Morning bread,CL
            03/15/2026,14:30,-40.00,EUR,-45.00,USD,Hotels:City,,Booking,Vacation,Hotel stay,4
            20.03.2026,,200.00,EUR,,,Salary,,Employer,,Bonus,PN
        """.trimIndent()

        val summary = csvImportRepository.importFromReader(
            accountId = accountId,
            reader = StringReader(csv),
            timeZone = utc,
            now = instant(2026, 3, 21, 10),
        )

        assertEquals("Main Checking", summary.accountTitle)
        assertEquals(3, summary.importedTransactionsCount)
        // Created categories: Food->Groceries, Hotels, Hotels->City, Salary (Food reused)
        assertEquals(4, summary.createdCategoriesCount)
        // Created payees: Booking, Employer (Bakery reused)
        assertEquals(2, summary.createdPayeesCount)
        // Created projects: 0 (Vacation reused, "No project" ignored)
        assertEquals(0, summary.createdProjectsCount)
        // Created currencies: USD (EUR already exists)
        assertEquals(1, summary.createdCurrenciesCount)

        // Verify category hierarchy & inferred types
        val categories = categoryDao.getAll()
        val groceries = categories.firstOrNull { it.title == "Groceries" }
        assertNotNull(groceries)
        assertEquals(existingFoodId.value, groceries!!.parentId?.value)
        assertEquals(CategoryType.EXPENSE, groceries.type)

        val hotels = categories.firstOrNull { it.title == "Hotels" }
        val city = categories.firstOrNull { it.title == "City" }
        assertNotNull(hotels)
        assertNotNull(city)
        assertEquals(hotels!!.id, city!!.parentId)
        assertEquals(CategoryType.EXPENSE, hotels.type)
        assertEquals(CategoryType.EXPENSE, city.type)

        val salary = categories.firstOrNull { it.title == "Salary" }
        assertNotNull(salary)
        assertNull(salary!!.parentId)
        assertEquals(CategoryType.INCOME, salary.type)

        // Verify foreign currency transaction details
        val usd = currencyDao.getAll().firstOrNull { it.name == "USD" }
        assertNotNull(usd)
        val transactions = transactionDao.getAll().sortedBy { it.datetime }
        assertEquals(4, transactions.size)

        val breadTx = transactions[0]
        assertEquals(-25_00L, breadTx.fromAmount)
        assertEquals(groceries.id, breadTx.categoryId)
        assertNull(breadTx.projectId)
        assertEquals(TransactionStatus.CLEARED, breadTx.status)

        val hotelTx = transactions[2]
        assertEquals(-40_00L, hotelTx.fromAmount)
        assertEquals(-45_00L, hotelTx.originalFromAmount)
        assertEquals(usd!!.id.value, hotelTx.originalCurrencyId?.value)
        assertEquals(TransactionStatus.RECONCILED, hotelTx.status)

        // Verify account total and chronological running balances:
        // Mar 5 (-25.00) -> -25.00
        // Mar 10 (+100.00) -> +75.00
        // Mar 15 (-40.00) -> +35.00
        // Mar 20 (+200.00) -> +235.00
        val updatedAccount = accountDao.getById(accountId)!!
        assertEquals(235_00L, updatedAccount.totalAmount)
        assertEquals(transactions.last().datetime, updatedAccount.lastTransactionDatetime)

        val runningBalances = runningBalanceDao.getAll().sortedBy { it.datetime }
        assertEquals(listOf(-25_00L, 75_00L, 35_00L, 235_00L), runningBalances.map { it.balance })
    }

    @Test
    fun failedImportDoesNotPersistAnyPartialData() = runBlocking {
        val eurId = CurrencyId(
            currencyDao.insert(Currency(name = "EUR", title = "Euro", symbol = "€", isDefault = true)),
        )
        val accountId = AccountId(
            accountDao.insert(
                Account(
                    title = "Main Checking",
                    creationDatetime = instant(2026, 1, 1),
                    currencyId = eurId,
                ),
            ),
        )

        val csv = """
            date,amount,currency,category,payee,project
            2026-03-01,-10.00,EUR,Coffee,Cafe,Personal
            2026-03-02,-20.00,USD,Dinner,Bistro,Travel
        """.trimIndent()

        try {
            csvImportRepository.importFromReader(
                accountId = accountId,
                reader = StringReader(csv),
                timeZone = utc,
            )
            fail("Expected CsvImportException for currency mismatch")
        } catch (ex: CsvImportException) {
            assertEquals(
                CsvImportError.CurrencyMismatch(rowNumber = 3, expectedCurrency = "EUR", actualCurrency = "USD"),
                ex.error,
            )
        }

        assertTrue(transactionDao.getAll().isEmpty())
        assertTrue(categoryDao.getAll().isEmpty())
        assertTrue(payeeDao.getAll().isEmpty())
        assertTrue(projectDao.getAll().isEmpty())
        assertEquals(0L, accountDao.getById(accountId)!!.totalAmount)
    }
}
