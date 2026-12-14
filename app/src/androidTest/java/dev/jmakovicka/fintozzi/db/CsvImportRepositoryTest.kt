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
import dev.jmakovicka.fintozzi.db.dao.RunningBalanceDao
import dev.jmakovicka.fintozzi.db.dao.TagDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.dao.TransactionTagDao
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.Tag
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.di.AppModule
import kotlinx.coroutines.flow.first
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
import java.io.FilterReader
import java.io.IOException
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
    lateinit var tagDao: TagDao

    @Inject
    lateinit var transactionTagDao: TransactionTagDao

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
    fun `imports transactions auto-creates entities and rebuilds running balances`() = runBlocking {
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
                fromAmount = Amount(100_00L),
                datetime = instant(2026, 3, 10, 12),
                note = "Initial deposit",
            ),
        )
        // Seed existing root category, payee, and tag to verify reuse without duplication.
        val existingFoodId = CategoryId(
            categoryDao.insert(Category(title = "Food", type = CategoryType.EXPENSE)),
        )
        payeeDao.insert(Payee(title = "Bakery"))
        val existingVacationTagId = TagId(tagDao.insert(Tag(title = "Vacation")))

        val csv = """
            date,time,amount,currency,original amount,original currency,category,parent,payee,project,note,status
            2026-03-05,09:00:00,-25.00,EUR,,,Groceries,Food,Bakery,No project,Morning bread,CL
            03/15/2026,14:30,-40.00,EUR,-45.00,USD,Hotels:City,,Booking,Vacation;Business,Hotel stay,4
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
        // Created tags: 1 ("Business" created; "Vacation" reused, "No project" ignored)
        assertEquals(1, summary.createdTagsCount)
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

        // Verify foreign currency transaction details & tags
        val usd = currencyDao.getAll().firstOrNull { it.name == "USD" }
        assertNotNull(usd)
        val businessTag = tagDao.getAll().firstOrNull { it.title == "Business" }
        assertNotNull(businessTag)
        val transactions = transactionDao.getAll().sortedBy { it.datetime }
        assertEquals(4, transactions.size)

        val breadTx = transactions[0]
        assertEquals(Amount(-25_00L), breadTx.fromAmount)
        assertEquals(groceries.id, breadTx.categoryId)
        assertTrue(transactionTagDao.getByTransactionId(breadTx.id).isEmpty())
        assertEquals(TransactionStatus.CLEARED, breadTx.status)

        val hotelTx = transactions[2]
        assertEquals(Amount(-40_00L), hotelTx.fromAmount)
        assertEquals(Amount(-45_00L), hotelTx.originalFromAmount)
        assertEquals(usd!!.id.value, hotelTx.originalCurrencyId?.value)
        assertEquals(
            setOf(existingVacationTagId, businessTag!!.id),
            transactionTagDao.getByTransactionId(hotelTx.id).map { it.tagId }.toSet(),
        )
        assertEquals(TransactionStatus.RECONCILED, hotelTx.status)

        // Verify account total and chronological running balances:
        // Mar 5 (-25.00) -> -25.00
        // Mar 10 (+100.00) -> +75.00
        // Mar 15 (-40.00) -> +35.00
        // Mar 20 (+200.00) -> +235.00
        val updatedAccount = accountDao.getById(accountId)!!
        assertEquals(Amount(235_00L), updatedAccount.totalAmount)
        assertEquals(transactions.last().datetime, updatedAccount.lastTransactionDatetime)

        val runningBalances = runningBalanceDao.getAll().sortedBy { it.datetime }
        assertEquals(listOf(Amount(-25_00L), Amount(75_00L), Amount(35_00L), Amount(235_00L)), runningBalances.map { it.balance })
    }

    @Test
    fun `failed import does not persist any partial data`() = runBlocking {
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
        assertTrue(tagDao.getAll().isEmpty())
        assertEquals(Amount.ZERO, accountDao.getById(accountId)!!.totalAmount)
    }

    @Test
    fun `pairs unambiguous opposite transactions into transfers and rebuilds balances`() = runBlocking {
        val eurId = CurrencyId(
            currencyDao.insert(Currency(name = "EUR", title = "Euro", symbol = "€", isDefault = true)),
        )
        val usdId = CurrencyId(
            currencyDao.insert(Currency(name = "USD", title = "US Dollar", symbol = "$")),
        )
        val checkingId = AccountId(
            accountDao.insert(
                Account(
                    title = "Checking",
                    creationDatetime = instant(2026, 1, 1),
                    currencyId = eurId,
                ),
            ),
        )
        val savingsId = AccountId(
            accountDao.insert(
                Account(
                    title = "Savings",
                    creationDatetime = instant(2026, 1, 1),
                    currencyId = eurId,
                ),
            ),
        )
        val usdAccountId = AccountId(
            accountDao.insert(
                Account(
                    title = "USD Wallet",
                    creationDatetime = instant(2026, 1, 1),
                    currencyId = usdId,
                ),
            ),
        )

        // Seed counter-account transactions:
        // 1) Savings +500.00 on Mar 10 09:00 -> will pair with Checking -500.00 (Checking -> Savings)
        val savingsIn = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = savingsId,
                fromAmount = Amount(500_00L),
                datetime = instant(2026, 3, 10, 9),
                note = "Deposit from checking",
            ),
        )
        // 2) Savings -120.00 on Mar 12 15:00 -> will pair with Checking +120.00 (Savings -> Checking)
        val savingsOut = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = savingsId,
                fromAmount = Amount(-120_00L),
                datetime = instant(2026, 3, 12, 15),
                note = "Back to checking",
            ),
        )
        // 3) USD Wallet +80.00 on Mar 14 10:00 -> different currency, MUST NOT pair even if passed!
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = usdAccountId,
                fromAmount = Amount(80_00L),
                datetime = instant(2026, 3, 14, 10),
            ),
        )
        // 4) Savings +50.00 with a payee on Mar 15 10:00 -> has payee, MUST NOT pair!
        val friendId = dev.jmakovicka.fintozzi.db.entities.PayeeId(
            payeeDao.insert(Payee(title = "Friend")),
        )
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = savingsId,
                fromAmount = Amount(50_00L),
                datetime = instant(2026, 3, 15, 10),
                payeeId = friendId,
            ),
        )

        val checkingCsv = """
            date,time,amount,currency,payee,note,status
            2026-03-10,09:00:00,-500.00,EUR,,Move to savings,CL
            2026-03-12,15:00:00,120.00,EUR,,Withdraw from savings,RC
            2026-03-14,10:00:00,-80.00,EUR,,Different currency row,UR
            2026-03-15,10:00:00,-50.00,EUR,,Counter has payee,UR
            2026-03-16,12:00:00,-20.00,EUR,Cafe,Coffee,UR
        """.trimIndent()

        val summary = csvImportRepository.importFromReader(
            accountId = checkingId,
            reader = StringReader(checkingCsv),
            counterAccountIds = setOf(savingsId, usdAccountId),
            timeZone = utc,
            now = instant(2026, 3, 20, 10),
        )

        assertEquals(2, summary.pairedTransfersCount)
        assertEquals(3, summary.importedTransactionsCount)

        // Verify the two existing Savings rows were converted into transfers in place.
        val transferOut = transactionDao.getTransaction(savingsIn.id)!!
        assertEquals(checkingId.value, transferOut.fromAccountId.value)
        assertEquals(savingsId.value, transferOut.toAccountId?.value)
        assertEquals(Amount(-500_00L), transferOut.fromAmount)
        assertEquals(Amount(500_00L), transferOut.toAmount)
        assertEquals("Deposit from checking\nMove to savings", transferOut.note)
        assertEquals(TransactionStatus.CLEARED, transferOut.status)

        val transferIn = transactionDao.getTransaction(savingsOut.id)!!
        assertEquals(savingsId.value, transferIn.fromAccountId.value)
        assertEquals(checkingId.value, transferIn.toAccountId?.value)
        assertEquals(Amount(-120_00L), transferIn.fromAmount)
        assertEquals(Amount(120_00L), transferIn.toAmount)
        assertEquals("Back to checking\nWithdraw from savings", transferIn.note)
        assertEquals(TransactionStatus.RECONCILED, transferIn.status)

        // Checking total: -500 + 120 - 80 - 50 - 20 = -530.00
        assertEquals(Amount(-530_00L), accountDao.getById(checkingId)!!.totalAmount)
        // Savings total unchanged: +500 - 120 + 50 = +430.00
        assertEquals(Amount(430_00L), accountDao.getById(savingsId)!!.totalAmount)

        val checkingBalances = runningBalanceDao.getAll()
            .filter { it.accountId == checkingId }
            .sortedBy { it.datetime }
            .map { it.balance }
        assertEquals(
            listOf(Amount(-500_00L), Amount(-380_00L), Amount(-460_00L), Amount(-510_00L), Amount(-530_00L)),
            checkingBalances,
        )

        val savingsBalances = runningBalanceDao.getAll()
            .filter { it.accountId == savingsId }
            .sortedBy { it.datetime }
            .map { it.balance }
        assertEquals(listOf(Amount(500_00L), Amount(380_00L), Amount(430_00L)), savingsBalances)
    }

    @Test
    fun `observe active accounts matches accounts screen sort order`() = runBlocking {
        val eurId = CurrencyId(
            currencyDao.insert(Currency(name = "EUR", title = "Euro", symbol = "€", isDefault = true)),
        )
        accountDao.insert(
            Account(
                title = "Beta",
                creationDatetime = instant(2026, 1, 1),
                currencyId = eurId,
                sortOrder = 5,
                isActive = true,
            ),
        )
        accountDao.insert(
            Account(
                title = "Alpha",
                creationDatetime = instant(2026, 1, 1),
                currencyId = eurId,
                sortOrder = 5,
                isActive = true,
            ),
        )
        accountDao.insert(
            Account(
                title = "Primary",
                creationDatetime = instant(2026, 1, 1),
                currencyId = eurId,
                sortOrder = 100,
                isActive = true,
            ),
        )
        accountDao.insert(
            Account(
                title = "Archived",
                creationDatetime = instant(2026, 1, 1),
                currencyId = eurId,
                sortOrder = 999,
                isActive = false,
            ),
        )

        val titles = csvImportRepository.observeActiveAccounts().first().map { it.account.title }
        assertEquals(listOf("Primary", "Alpha", "Beta"), titles)
    }

    @Test
    fun `import aborts cleanly when currency decimals change during CSV parsing`() = runBlocking {
        val eurId = CurrencyId(
            currencyDao.insert(Currency(name = "EUR", title = "Euro", symbol = "€", decimals = 2, isDefault = true)),
        )
        val checkingId = AccountId(
            accountDao.insert(
                Account(
                    title = "Checking",
                    creationDatetime = instant(2026, 1, 1),
                    currencyId = eurId,
                ),
            ),
        )

        val csv = """
            date,time,account,amount,currency,original amount,original currency,category,parent,payee,tags,status,note
            2026-03-10,12:00:00,Checking,-12.50,EUR,,,Food,,Cafe,,CL,Lunch
        """.trimIndent()

        var mutated = false
        val mutatingReader = object : FilterReader(StringReader(csv)) {
            override fun read(cbuf: CharArray, off: Int, len: Int): Int {
                if (!mutated) {
                    mutated = true
                    runBlocking {
                        val existing = currencyDao.getById(eurId)!!
                        currencyDao.upsert(existing.copy(decimals = 3))
                    }
                }
                return super.read(cbuf, off, len)
            }
        }

        try {
            csvImportRepository.importFromReader(
                accountId = checkingId,
                reader = mutatingReader,
                timeZone = utc,
                now = instant(2026, 3, 20, 10),
            )
            fail("Expected IOException when account currency decimals changed during parsing")
        } catch (_: IOException) {
            // Expected
        }

        assertTrue(transactionDao.getAll().isEmpty())
        assertEquals(Amount.ZERO, accountDao.getById(checkingId)!!.totalAmount)
    }
}
