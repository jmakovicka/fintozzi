package dev.jmakovicka.fintozzi.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dev.jmakovicka.fintozzi.data.repository.ProjectRepository
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.BudgetDao
import dev.jmakovicka.fintozzi.db.dao.BudgetProjectDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.ProjectDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Budget
import dev.jmakovicka.fintozzi.db.entities.BudgetId
import dev.jmakovicka.fintozzi.db.entities.BudgetProject
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Project
import dev.jmakovicka.fintozzi.db.entities.ProjectId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.di.AppModule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import javax.inject.Inject
import kotlin.time.Instant

@RunWith(AndroidJUnit4::class)
@HiltAndroidTest
@UninstallModules(AppModule::class)
class ProjectRepositoryTest {

    @get:Rule
    var hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var db: MainDatabase

    @Inject
    lateinit var projectRepository: ProjectRepository

    @Inject
    lateinit var projectDao: ProjectDao

    @Inject
    lateinit var categoryDao: CategoryDao

    @Inject
    lateinit var currencyDao: CurrencyDao

    @Inject
    lateinit var accountDao: AccountDao

    @Inject
    lateinit var transactionDao: TransactionDao

    @Inject
    lateinit var budgetDao: BudgetDao

    @Inject
    lateinit var budgetProjectDao: BudgetProjectDao

    private val t0 = Instant.fromEpochMilliseconds(1_700_000_000_000L)
    private val t1 = Instant.fromEpochMilliseconds(1_700_000_060_000L)

    @Before
    fun setup() {
        hiltRule.inject()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun createUpdateAndObserveOrderedPreservesSortOrder() = runBlocking {
        val homeId = ProjectId(
            projectDao.insert(
                Project(
                    title = "Home Renovation",
                    isActive = true,
                    sortOrder = 5,
                    updateDatetime = t0,
                ),
            ),
        )
        val tripId = projectRepository.createProject(title = "  Summer Trip  ", isActive = true, now = t0)
        val archivedId = projectRepository.createProject(title = "Archive 2024", isActive = false, now = t0)

        val initial = projectRepository.observeAllWithUsage().first()
        assertEquals(listOf(homeId, tripId, archivedId), initial.map { it.project.id })
        assertEquals("Summer Trip", initial[1].project.title)

        // Updating editable fields preserves sortOrder
        projectRepository.updateProject(
            projectId = homeId,
            title = "  Kitchen Remodel  ",
            isActive = false,
            now = t1,
        )

        val updated = projectRepository.getProject(homeId)
        assertNotNull(updated)
        assertEquals("Kitchen Remodel", updated!!.title)
        assertFalse(updated.isActive)
        assertEquals(5, updated.sortOrder)
        assertEquals(t1, updated.updateDatetime)

        // Toggle active back on
        projectRepository.setActive(projectId = homeId, isActive = true, now = t1)
        assertTrue(projectRepository.getProject(homeId)!!.isActive)
    }

    @Test
    fun observeUsageCountsAndDeleteAppliesForeignKeyConstraints() = runBlocking {
        val projectId = projectRepository.createProject(title = "Vacation", now = t0)

        val currencyId = CurrencyId(currencyDao.insert(Currency(name = "EUR", title = "Euro", symbol = "€")))
        val accountId = AccountId(
            accountDao.insert(
                Account(title = "Wallet", creationDatetime = t0, currencyId = currencyId),
            ),
        )
        val categoryId = CategoryId(
            categoryDao.insert(Category(title = "Travel", lastProjectId = projectId)),
        )
        val tx = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountId,
                categoryId = categoryId,
                projectId = projectId,
                fromAmount = Amount(-10_000L),
                datetime = t0,
            ),
        )
        val budgetId = BudgetId(
            budgetDao.insertAll(
                Budget(title = "Vacation Budget", currencyId = currencyId, amount = Amount(50_000L)),
            ).single(),
        )
        budgetProjectDao.insertAll(BudgetProject(budgetId = budgetId, projectId = projectId))

        val withUsage = projectRepository.observeAllWithUsage().first()
        assertEquals(1, withUsage.size)
        assertEquals(1, withUsage[0].transactionCount)
        assertEquals(1, withUsage[0].budgetCount)

        assertTrue(projectRepository.deleteProject(projectId))
        assertFalse(projectRepository.deleteProject(projectId))
        assertNull(projectRepository.getProject(projectId))

        // Foreign keys clear Transaction.projectId and Category.lastProjectId, and cascade BudgetProject
        val reloadedTx = transactionDao.getTransaction(tx.id)
        val reloadedCat = categoryDao.getById(categoryId)
        assertNotNull(reloadedTx)
        assertNotNull(reloadedCat)
        assertNull(reloadedTx!!.projectId)
        assertNull(reloadedCat!!.lastProjectId)
        assertTrue(budgetProjectDao.getByBudgetId(budgetId).isEmpty())
        assertEquals(1, budgetDao.getAll().size)
    }
}
