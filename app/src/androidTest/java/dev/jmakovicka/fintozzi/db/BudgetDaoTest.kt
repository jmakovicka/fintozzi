package dev.jmakovicka.fintozzi.db

import android.content.Context
import androidx.room3.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.jmakovicka.fintozzi.data.repository.BudgetRepository
import dev.jmakovicka.fintozzi.db.entities.Budget
import dev.jmakovicka.fintozzi.db.entities.BudgetCategory
import dev.jmakovicka.fintozzi.db.entities.BudgetId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.Transaction
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.time.Instant

@RunWith(AndroidJUnit4::class)
class BudgetDaoTest {

    private lateinit var db: MainDatabase
    private lateinit var budgetRepository: BudgetRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, MainDatabase::class.java).build()
        budgetRepository = BudgetRepository(
            database = db,
            budgetDao = db.budgetDao(),
            budgetCategoryDao = db.budgetCategoryDao(),
            budgetProjectDao = db.budgetProjectDao(),
            accountDao = db.accountDao(),
            currencyDao = db.currencyDao(),
            categoryDao = db.categoryDao(),
            projectDao = db.projectDao(),
            exchangeRateDao = db.currencyExchangeRateDao(),
            blotterDao = db.blotterDao(),
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun observeBudgetBlotter_matchesSubcategoriesSplitsAndExcludesSplitParents() = runTest {
        val currencyIds = createCurrencies(
            db.currencyDao(),
            listOf(Currency(name = "USD", title = "US Dollar", symbol = "$", isDefault = true)),
        )
        val usdId = currencyIds.getValue("USD")
        val accountIds = createAccounts(db.accountDao(), mapOf("Checking" to "USD"), currencyIds)
        val checkingId = accountIds.getValue("Checking")
        val categoryIds = createDefaultCategories(db.categoryDao())
        val catA = categoryIds.getValue("A")
        val catA1 = categoryIds.getValue("A1")
        val catB = categoryIds.getValue("B")

        val novStart = Instant.parse("2026-11-01T00:00:00Z")
        val novEnd = Instant.parse("2026-11-30T23:59:59Z")

        val budgetId = BudgetId(
            db.budgetDao().insert(
                Budget(
                    title = "Category A Budget",
                    amount = 200_00L,
                    includeSubcategories = true,
                    includeCredit = true,
                    startDate = novStart,
                    endDate = novEnd,
                    budgetCurrencyId = usdId,
                ),
            ),
        )
        db.budgetCategoryDao().insertAll(BudgetCategory(budgetId = budgetId, categoryId = catA))

        // Insert a split transaction: parent (-100) with child 1 in A1 (-60) and child 2 in B (-40)
        val splitDate = Instant.parse("2026-11-10T10:00:00Z")
        db.transactionDao().insertTransaction(
            transaction = Transaction(
                fromAccountId = checkingId,
                fromAmount = -100_00L,
                datetime = splitDate,
                note = "Split receipt",
            ),
            splits = listOf(
                Transaction(
                    fromAccountId = checkingId,
                    categoryId = catA1,
                    fromAmount = -60_00L,
                    datetime = splitDate,
                    note = "Subcategory A1",
                ),
                Transaction(
                    fromAccountId = checkingId,
                    categoryId = catB,
                    fromAmount = -40_00L,
                    datetime = splitDate,
                    note = "Category B",
                ),
            ),
        )

        val blotterData = budgetRepository.observeBudgetBlotter(budgetId).first()
        assertNotNull(blotterData)
        assertEquals(-60_00L, blotterData!!.computed.spent)
        assertEquals(140_00L, blotterData.computed.balance)
        assertEquals(1, blotterData.transactions.size)
        assertEquals(-60_00L, blotterData.transactions.single().budgetSignedAmount)
    }

    @Test
    fun deleteBudgetOneEntry_andDeleteBudgetAllEntries_handleRecurringSeries() = runTest {
        val currencyIds = createCurrencies(
            db.currencyDao(),
            listOf(Currency(name = "USD", title = "US Dollar", symbol = "$", isDefault = true)),
        )
        val usdId = currencyIds.getValue("USD")

        val rootId = BudgetId(
            db.budgetDao().insert(
                Budget(
                    title = "Monthly Rent",
                    amount = 1000_00L,
                    recurNum = 0,
                    budgetCurrencyId = usdId,
                ),
            ),
        )
        val child1Id = BudgetId(
            db.budgetDao().insert(
                Budget(
                    title = "Monthly Rent",
                    amount = 1000_00L,
                    recurNum = 1,
                    parentBudgetId = rootId,
                    budgetCurrencyId = usdId,
                ),
            ),
        )
        val child2Id = BudgetId(
            db.budgetDao().insert(
                Budget(
                    title = "Monthly Rent",
                    amount = 1000_00L,
                    recurNum = 2,
                    parentBudgetId = rootId,
                    budgetCurrencyId = usdId,
                ),
            ),
        )

        // Deleting one child leaves root and other child intact
        budgetRepository.deleteBudgetOneEntry(child1Id)
        assertNull(db.budgetDao().getById(child1Id))
        assertNotNull(db.budgetDao().getById(rootId))
        assertNotNull(db.budgetDao().getById(child2Id))

        // Deleting all entries from remaining child removes root and all children
        budgetRepository.deleteBudgetAllEntries(child2Id)
        assertEquals(0, db.budgetDao().getAll().size)
    }
}
