package dev.jmakovicka.fintozzi.db

import android.content.Context
import androidx.room3.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.jmakovicka.fintozzi.data.budget.BudgetRecurInterval
import dev.jmakovicka.fintozzi.data.budget.BudgetRecurPeriod
import dev.jmakovicka.fintozzi.data.budget.BudgetRecurrence
import dev.jmakovicka.fintozzi.data.repository.BudgetDraftForSave
import dev.jmakovicka.fintozzi.data.repository.BudgetRepository
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Budget
import dev.jmakovicka.fintozzi.db.entities.BudgetCategory
import dev.jmakovicka.fintozzi.db.entities.BudgetId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.Project
import dev.jmakovicka.fintozzi.db.entities.ProjectId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
                    amount = Amount(200_00L),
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
                fromAmount = Amount(-100_00L),
                datetime = splitDate,
                note = "Split receipt",
            ),
            splits = listOf(
                Transaction(
                    fromAccountId = checkingId,
                    categoryId = catA1,
                    fromAmount = Amount(-60_00L),
                    datetime = splitDate,
                    note = "Subcategory A1",
                ),
                Transaction(
                    fromAccountId = checkingId,
                    categoryId = catB,
                    fromAmount = Amount(-40_00L),
                    datetime = splitDate,
                    note = "Category B",
                ),
            ),
        )

        val blotterData = budgetRepository.observeBudgetBlotter(budgetId).first()
        assertNotNull(blotterData)
        assertEquals(Amount(-60_00L), blotterData!!.computed.spent)
        assertEquals(Amount(140_00L), blotterData.computed.balance)
        assertEquals(1, blotterData.transactions.size)
        assertEquals(Amount(-60_00L), blotterData.transactions.single().budgetSignedAmount)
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
                    amount = Amount(1000_00L),
                    recurNum = 0,
                    budgetCurrencyId = usdId,
                ),
            ),
        )
        val child1Id = BudgetId(
            db.budgetDao().insert(
                Budget(
                    title = "Monthly Rent",
                    amount = Amount(1000_00L),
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
                    amount = Amount(1000_00L),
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

    @Test
    fun saveBudget_singleNonRecurring_insertsBudgetAndJoinRows() = runTest {
        val currencyIds = createCurrencies(
            db.currencyDao(),
            listOf(Currency(name = "USD", title = "US Dollar", symbol = "$", isDefault = true)),
        )
        val usdId = currencyIds.getValue("USD")
        val categoryIds = createDefaultCategories(db.categoryDao())
        val catA = categoryIds.getValue("A")
        val projectId = ProjectId(db.projectDao().insertAll(Project(title = "Home")).single())

        val recurrence = BudgetRecurrence(
            interval = BudgetRecurInterval.NO_RECUR,
            startDate = LocalDate(2026, 11, 1),
            period = BudgetRecurPeriod.STOPS_ON_DATE,
            stopsOnDate = LocalDate(2026, 11, 30),
        )
        val rootId = budgetRepository.saveBudget(
            draft = BudgetDraftForSave(
                title = "  November Food  ",
                budgetCurrencyId = usdId,
                budgetAccountId = null,
                effectiveCurrencyId = usdId,
                amount = Amount(450_00L),
                includeSubcategories = true,
                includeCredit = false,
                expanded = true,
                categoryIds = setOf(catA),
                projectIds = setOf(projectId),
                recurrence = recurrence,
            ),
            now = Instant.parse("2026-11-01T12:00:00Z"),
            timeZone = TimeZone.UTC,
        )

        val allBudgets = db.budgetDao().getAll()
        assertEquals(1, allBudgets.size)
        val saved = allBudgets.single()
        assertEquals(rootId, saved.id)
        assertEquals("November Food", saved.title)
        assertEquals(Amount(450_00L), saved.amount)
        assertEquals(usdId.value, saved.budgetCurrencyId?.value)
        assertNull(saved.parentBudgetId)
        assertEquals(0, saved.recurNum)
        assertFalse(saved.includeCredit)
        assertTrue(saved.expanded)

        val loaded = budgetRepository.loadBudgetForEdit(rootId)
        assertNotNull(loaded)
        assertFalse(loaded!!.isRecurringSeries)
        assertEquals(setOf(catA), loaded.categoryIds)
        assertEquals(setOf(projectId), loaded.projectIds)
    }

    @Test
    fun saveBudget_recurringAndEditFromChild_replacesSeriesAndCopiesRelationsToEveryEntry() = runTest {
        val currencyIds = createCurrencies(
            db.currencyDao(),
            listOf(Currency(name = "USD", title = "US Dollar", symbol = "$", isDefault = true)),
        )
        val usdId = currencyIds.getValue("USD")
        val accountIds = createAccounts(db.accountDao(), mapOf("Checking" to "USD"), currencyIds)
        val checkingId = accountIds.getValue("Checking")
        val categoryIds = createDefaultCategories(db.categoryDao())
        val catA = categoryIds.getValue("A")
        val catB = categoryIds.getValue("B")
        val projectId = ProjectId(db.projectDao().insertAll(Project(title = "Trip")).single())

        val initialRootId = budgetRepository.saveBudget(
            draft = BudgetDraftForSave(
                title = "Monthly Savings",
                budgetCurrencyId = null,
                budgetAccountId = checkingId,
                effectiveCurrencyId = usdId,
                amount = Amount(-300_00L),
                includeSubcategories = true,
                includeCredit = true,
                expanded = false,
                categoryIds = setOf(catA),
                projectIds = setOf(projectId),
                recurrence = BudgetRecurrence(
                    interval = BudgetRecurInterval.MONTHLY,
                    startDate = LocalDate(2026, 1, 1),
                    period = BudgetRecurPeriod.EXACTLY_TIMES,
                    stopsOnDate = LocalDate(2026, 3, 31),
                    times = 3,
                ),
            ),
            timeZone = TimeZone.UTC,
        )

        val initialRows = db.budgetDao().getAll().sortedBy { it.recurNum }
        assertEquals(3, initialRows.size)
        assertNull(initialRows[0].parentBudgetId)
        assertEquals(initialRootId.value, initialRows[1].parentBudgetId?.value)
        assertEquals(initialRootId.value, initialRows[2].parentBudgetId?.value)
        initialRows.forEach { row ->
            assertEquals(listOf(catA), db.budgetCategoryDao().getByBudgetId(row.id).map { it.categoryId })
            assertEquals(listOf(projectId), db.budgetProjectDao().getByBudgetId(row.id).map { it.projectId })
        }

        // Loading from a child entry redirects to root and flags recurring series
        val child2Id = initialRows[2].id
        val loadedFromChild = budgetRepository.loadBudgetForEdit(child2Id)
        assertNotNull(loadedFromChild)
        assertEquals(initialRootId, loadedFromChild!!.rootBudget.id)
        assertTrue(loadedFromChild.isRecurringSeries)

        // Saving edited draft replaces all 3 old entries with 2 updated entries and new category
        val newRootId = budgetRepository.saveBudget(
            draft = BudgetDraftForSave(
                existingRootId = loadedFromChild.rootBudget.id,
                title = "Updated Savings",
                budgetCurrencyId = usdId,
                budgetAccountId = null,
                effectiveCurrencyId = usdId,
                amount = Amount(-500_00L),
                includeSubcategories = false,
                includeCredit = true,
                expanded = false,
                categoryIds = setOf(catB),
                projectIds = emptySet(),
                recurrence = BudgetRecurrence(
                    interval = BudgetRecurInterval.MONTHLY,
                    startDate = LocalDate(2026, 4, 1),
                    period = BudgetRecurPeriod.EXACTLY_TIMES,
                    stopsOnDate = LocalDate(2026, 5, 31),
                    times = 2,
                ),
            ),
            timeZone = TimeZone.UTC,
        )

        val updatedRows = db.budgetDao().getAll().sortedBy { it.recurNum }
        assertEquals(2, updatedRows.size)
        assertEquals(newRootId.value, updatedRows[0].id.value)
        assertEquals(newRootId.value, updatedRows[1].parentBudgetId?.value)
        updatedRows.forEach { row ->
            assertEquals("Updated Savings", row.title)
            assertEquals(Amount(-500_00L), row.amount)
            assertEquals(listOf(catB), db.budgetCategoryDao().getByBudgetId(row.id).map { it.categoryId })
            assertTrue(db.budgetProjectDao().getByBudgetId(row.id).isEmpty())
        }
    }
}
