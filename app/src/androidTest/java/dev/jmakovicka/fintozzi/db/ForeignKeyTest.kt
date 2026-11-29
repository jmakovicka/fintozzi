package dev.jmakovicka.fintozzi.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.AttributeDao
import dev.jmakovicka.fintozzi.db.dao.BudgetCategoryDao
import dev.jmakovicka.fintozzi.db.dao.BudgetDao
import dev.jmakovicka.fintozzi.db.dao.BudgetProjectDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.PayeeDao
import dev.jmakovicka.fintozzi.db.dao.ProjectDao
import dev.jmakovicka.fintozzi.db.dao.TransactionAttributeDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Attribute
import dev.jmakovicka.fintozzi.db.entities.AttributeId
import dev.jmakovicka.fintozzi.db.entities.Budget
import dev.jmakovicka.fintozzi.db.entities.BudgetCategory
import dev.jmakovicka.fintozzi.db.entities.BudgetId
import dev.jmakovicka.fintozzi.db.entities.BudgetProject
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.Project
import dev.jmakovicka.fintozzi.db.entities.ProjectId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionAttribute
import dev.jmakovicka.fintozzi.di.AppModule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import javax.inject.Inject

@RunWith(AndroidJUnit4::class)
@HiltAndroidTest
@UninstallModules(AppModule::class)
class ForeignKeyTest {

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
    lateinit var payeeDao: PayeeDao

    @Inject
    lateinit var attributeDao: AttributeDao

    @Inject
    lateinit var transactionDao: TransactionDao

    @Inject
    lateinit var transactionAttributeDao: TransactionAttributeDao

    @Inject
    lateinit var budgetDao: BudgetDao

    @Inject
    lateinit var budgetCategoryDao: BudgetCategoryDao

    @Inject
    lateinit var budgetProjectDao: BudgetProjectDao

    @Inject
    lateinit var projectDao: ProjectDao

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `payee lastCategoryId references Category and sets null on delete`() = runBlocking {
        val categoryId = CategoryId(categoryDao.insert(Category(title = "Groceries")))
        payeeDao.insertAll(Payee(title = "Supermarket", lastCategoryId = categoryId))

        val payeesBefore = payeeDao.getAll()
        assertThat(payeesBefore).hasSize(1)
        assertThat(payeesBefore.single().lastCategoryId).isEqualTo(categoryId)

        categoryDao.delete(Category(id = categoryId, title = "Groceries"))

        val payeesAfter = payeeDao.getAll()
        assertThat(payeesAfter).hasSize(1)
        assertThat(payeesAfter.single().lastCategoryId).isNull()
    }

    @Test
    fun `transactionAttribute transactionId references Transaction and cascades on delete`() = runBlocking {
        val currencyIds = createCurrencies(
            currencyDao,
            listOf(Currency(title = "Euro", name = "EUR", symbol = "€"))
        )
        val accountIds = createAccounts(accountDao, mapOf("Cash" to "EUR"), currencyIds)
        val attributeId = AttributeId(attributeDao.insertAll(Attribute(title = "Note")).single())
        val transaction = transactionDao.insertTransaction(
            Transaction(fromAccountId = accountIds["Cash"]!!, fromAmount = Amount(-500))
        )

        transactionAttributeDao.insertAll(
            TransactionAttribute(
                transactionId = transaction.id,
                attributeId = attributeId,
                value = "Receipt #42"
            )
        )
        assertThat(transactionAttributeDao.getAll()).hasSize(1)

        transactionDao.deleteTransaction(transaction)
        assertThat(transactionAttributeDao.getAll()).isEmpty()
    }

    @Test
    fun `transaction originalCurrencyId references Currency and sets null on delete`() = runBlocking {
        val currencyIds = createCurrencies(
            currencyDao,
            listOf(
                Currency(title = "Euro", name = "EUR", symbol = "€"),
                Currency(title = "US Dollar", name = "USD", symbol = "$")
            )
        )
        val accountIds = createAccounts(accountDao, mapOf("Cash" to "EUR"), currencyIds)
        val usdId = currencyIds["USD"]!!
        val transaction = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash"]!!,
                fromAmount = Amount(-900),
                originalCurrencyId = usdId,
                originalFromAmount = Amount(-1000)
            )
        )

        assertThat(transactionDao.getTransaction(transaction.id)?.originalCurrencyId).isEqualTo(usdId)

        currencyDao.delete(Currency(id = usdId, title = "US Dollar", name = "USD", symbol = "$"))

        assertThat(transactionDao.getTransaction(transaction.id)?.originalCurrencyId).isNull()
    }

    @Test
    fun `budget allows null currencyId and sets null on currency delete`() = runBlocking {
        val currencyIds = createCurrencies(
            currencyDao,
            listOf(
                Currency(title = "Euro", name = "EUR", symbol = "€"),
                Currency(title = "US Dollar", name = "USD", symbol = "$")
            )
        )
        val accountIds = createAccounts(accountDao, mapOf("Cash" to "EUR"), currencyIds)
        val usdId = currencyIds["USD"]!!

        budgetDao.insertAll(
            Budget(title = "Account Budget", currencyId = null, budgetAccountId = accountIds["Cash"], amount = Amount(50000)),
            Budget(title = "Currency Budget", currencyId = usdId, amount = Amount(100000))
        )

        val budgetsBefore = budgetDao.getAll().associateBy { it.title }
        assertThat(budgetsBefore["Account Budget"]?.currencyId).isNull()
        assertThat(budgetsBefore["Currency Budget"]?.currencyId).isEqualTo(usdId)

        currencyDao.delete(Currency(id = usdId, title = "US Dollar", name = "USD", symbol = "$"))

        val budgetsAfter = budgetDao.getAll().associateBy { it.title }
        assertThat(budgetsAfter["Currency Budget"]?.currencyId).isNull()
    }

    @Test
    fun `budget supports multiple categories and cascades deletes`() = runBlocking {
        val foodId = CategoryId(categoryDao.insert(Category(title = "Food")))
        val diningId = CategoryId(categoryDao.insert(Category(title = "Dining")))
        val budgetId = BudgetId(budgetDao.insertAll(Budget(title = "Living", amount = Amount(80000))).single())

        budgetCategoryDao.insertAll(
            BudgetCategory(budgetId = budgetId, categoryId = foodId),
            BudgetCategory(budgetId = budgetId, categoryId = diningId),
        )
        assertThat(budgetCategoryDao.getByBudgetId(budgetId).map { it.categoryId })
            .containsExactly(foodId, diningId)

        categoryDao.delete(Category(id = diningId, title = "Dining"))
        assertThat(budgetCategoryDao.getByBudgetId(budgetId).map { it.categoryId })
            .containsExactly(foodId)

        budgetDao.delete(Budget(id = budgetId, title = "Living", amount = Amount(80000)))
        assertThat(budgetCategoryDao.getAll()).isEmpty()
    }

    @Test
    fun `budget supports multiple projects and cascades deletes`() = runBlocking {
        val projectIds = projectDao.insertAll(
            Project(title = "Home"),
            Project(title = "Vacation"),
        ).map { ProjectId(it) }
        val budgetId = BudgetId(budgetDao.insertAll(Budget(title = "Projects", amount = Amount(120000))).single())

        budgetProjectDao.insertAll(
            BudgetProject(budgetId = budgetId, projectId = projectIds[0]),
            BudgetProject(budgetId = budgetId, projectId = projectIds[1]),
        )
        assertThat(budgetProjectDao.getByBudgetId(budgetId).map { it.projectId })
            .containsExactlyElementsIn(projectIds)

        projectDao.delete(Project(id = projectIds[1], title = "Vacation"))
        assertThat(budgetProjectDao.getByBudgetId(budgetId).map { it.projectId })
            .containsExactly(projectIds[0])

        budgetDao.delete(Budget(id = budgetId, title = "Projects", amount = Amount(120000)))
        assertThat(budgetProjectDao.getAll()).isEmpty()
    }
}
