package dev.jmakovicka.fintozzi.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dev.jmakovicka.fintozzi.data.category.CategoryEditableFields
import dev.jmakovicka.fintozzi.data.category.CategoryTreeHelper
import dev.jmakovicka.fintozzi.data.repository.CategoryRepository
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.AttributeDao
import dev.jmakovicka.fintozzi.db.dao.CategoryAttributeDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Attribute
import dev.jmakovicka.fintozzi.db.entities.AttributeId
import dev.jmakovicka.fintozzi.db.entities.AttributeType
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import dev.jmakovicka.fintozzi.di.AppModule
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
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

@RunWith(AndroidJUnit4::class)
@HiltAndroidTest
@UninstallModules(AppModule::class)
class CategoryRepositoryTest {

    @get:Rule
    var hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var db: MainDatabase

    @Inject
    lateinit var categoryRepository: CategoryRepository

    @Inject
    lateinit var attributeDao: AttributeDao

    @Inject
    lateinit var categoryAttributeDao: CategoryAttributeDao

    @Inject
    lateinit var categoryDao: CategoryDao

    @Inject
    lateinit var currencyDao: CurrencyDao

    @Inject
    lateinit var accountDao: AccountDao

    @Inject
    lateinit var transactionDao: TransactionDao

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
    fun createAndUpdateInheritsAndPropagatesTypeAndAttributes() = runBlocking {
        val attr1 = AttributeId(attributeDao.insert(Attribute(type = AttributeType.TEXT, title = "Note")))
        val attr2 = AttributeId(attributeDao.insert(Attribute(type = AttributeType.CHECKBOX, title = "Receipt")))

        val incomeRootId = categoryRepository.createCategory(
            CategoryEditableFields(
                title = "  Income  ",
                parentId = null,
                type = CategoryType.INCOME,
                attributeIds = listOf(attr1),
            ),
            now = t0,
        )
        // Requesting EXPENSE under an INCOME parent must inherit INCOME
        val childId = categoryRepository.createCategory(
            CategoryEditableFields(
                title = "Bonus",
                parentId = incomeRootId,
                type = CategoryType.EXPENSE,
                attributeIds = listOf(attr2, attr2),
            ),
            now = t0,
        )
        val grandChildId = categoryRepository.createCategory(
            CategoryEditableFields(
                title = "Annual",
                parentId = childId,
                type = CategoryType.EXPENSE,
                attributeIds = emptyList(),
            ),
            now = t0,
        )

        assertEquals(CategoryType.INCOME, categoryRepository.getCategory(childId)!!.type)
        assertEquals(CategoryType.INCOME, categoryRepository.getCategory(grandChildId)!!.type)
        assertEquals(listOf(attr1), categoryRepository.getDirectAttributeIds(incomeRootId))
        assertEquals(listOf(attr2), categoryRepository.getDirectAttributeIds(childId))

        // Flip root from INCOME -> EXPENSE: must propagate to child and grandchild,
        // and trying to reparent root under its own grandchild must be ignored.
        categoryRepository.updateCategory(
            categoryId = incomeRootId,
            fields = CategoryEditableFields(
                title = "Misc",
                parentId = grandChildId,
                type = CategoryType.EXPENSE,
                attributeIds = listOf(attr2),
            ),
            now = t1,
        )

        val updatedRoot = categoryRepository.getCategory(incomeRootId)!!
        assertEquals("Misc", updatedRoot.title)
        assertNull(updatedRoot.parentId)
        assertEquals(CategoryType.EXPENSE, updatedRoot.type)
        assertEquals(CategoryType.EXPENSE, categoryRepository.getCategory(childId)!!.type)
        assertEquals(CategoryType.EXPENSE, categoryRepository.getCategory(grandChildId)!!.type)
        assertEquals(listOf(attr2), categoryRepository.getDirectAttributeIds(incomeRootId))
    }

    @Test
    fun reorderAndSortOperationsUpdateSiblingSortOrders() = runBlocking {
        val cId = categoryRepository.createCategory(
            CategoryEditableFields("Charlie", null, CategoryType.EXPENSE, emptyList()),
            now = t0,
        )
        val aId = categoryRepository.createCategory(
            CategoryEditableFields("Alpha", null, CategoryType.EXPENSE, emptyList()),
            now = t0,
        )
        val bId = categoryRepository.createCategory(
            CategoryEditableFields("Bravo", null, CategoryType.EXPENSE, emptyList()),
            now = t0,
        )

        val child1Id = categoryRepository.createCategory(
            CategoryEditableFields("First", cId, CategoryType.EXPENSE, emptyList()),
            now = t0,
        )
        val child2Id = categoryRepository.createCategory(
            CategoryEditableFields("Second", cId, CategoryType.EXPENSE, emptyList()),
            now = t0,
        )

        assertTrue(categoryRepository.reorderSiblings(null, listOf(bId, cId, aId), now = t1))
        assertFalse(categoryRepository.reorderSiblings(null, listOf(bId, cId, aId), now = t1))

        val afterRootReorder = CategoryTreeHelper.groupChildrenByParent(categoryRepository.getAll())[null].orEmpty()
        assertEquals(listOf(bId, cId, aId), afterRootReorder.map { it.id })

        // Reordering subcategories ignores unrelated IDs and preserves parent grouping
        assertTrue(categoryRepository.reorderSiblings(cId, listOf(child2Id, aId, child1Id), now = t1))
        val afterChildReorder = CategoryTreeHelper.groupChildrenByParent(categoryRepository.getAll())[cId].orEmpty()
        assertEquals(listOf(child2Id, child1Id), afterChildReorder.map { it.id })

        categoryRepository.sortAllByTitle(now = t1)
        val afterSort = CategoryTreeHelper.groupChildrenByParent(categoryRepository.getAll())[null].orEmpty()
        assertEquals(listOf(aId, bId, cId), afterSort.map { it.id })
    }

    @Test
    fun deleteCategoryRemovesSubtreeAndReliesOnForeignKeys() = runBlocking {
        val attrId = AttributeId(attributeDao.insert(Attribute(type = AttributeType.TEXT, title = "Store")))
        val foodId = categoryRepository.createCategory(
            CategoryEditableFields("Food", null, CategoryType.EXPENSE, listOf(attrId)),
            now = t0,
        )
        val groceriesId = categoryRepository.createCategory(
            CategoryEditableFields("Groceries", foodId, CategoryType.EXPENSE, emptyList()),
            now = t0,
        )
        val salaryId = categoryRepository.createCategory(
            CategoryEditableFields("Salary", null, CategoryType.INCOME, emptyList()),
            now = t0,
        )

        val currencyId = CurrencyId(currencyDao.insert(Currency(name = "EUR", title = "Euro", symbol = "€")))
        val accountId = AccountId(
            accountDao.insert(Account(title = "Wallet", creationDatetime = t0, currencyId = currencyId)),
        )
        val tx = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountId,
                categoryId = groceriesId,
                fromAmount = Amount(-2500L),
                datetime = t0,
            ),
        )

        val deletedCount = categoryRepository.deleteCategory(foodId)
        assertEquals(2, deletedCount)
        assertNull(categoryRepository.getCategory(foodId))
        assertNull(categoryRepository.getCategory(groceriesId))
        assertNotNull(categoryRepository.getCategory(salaryId))

        // Foreign keys automatically cascaded CategoryAttribute and set Transaction.categoryId = NULL
        assertTrue(categoryAttributeDao.getAll().isEmpty())
        val updatedTx = transactionDao.getTransaction(tx.id)
        assertNotNull(updatedTx)
        assertNull(updatedTx!!.categoryId)
    }

    @Test
    fun recentlyUsedCategoriesRanksByFrequencyAndRecencyScopedByAccountAndGlobal() = runBlocking {
        val now = t0 + 100.days
        val currencyId = CurrencyId(currencyDao.insert(Currency(name = "EUR", title = "Euro", symbol = "€")))
        val walletId = AccountId(
            accountDao.insert(Account(title = "Wallet", creationDatetime = t0, currencyId = currencyId)),
        )
        val bankId = AccountId(
            accountDao.insert(Account(title = "Bank", creationDatetime = t0, currencyId = currencyId)),
        )

        val groceriesId = categoryRepository.createCategory(
            CategoryEditableFields("Groceries", null, CategoryType.EXPENSE, emptyList()),
            now = t0,
        )
        val coffeeId = categoryRepository.createCategory(
            CategoryEditableFields("Coffee", null, CategoryType.EXPENSE, emptyList()),
            now = t0,
        )
        val salaryId = categoryRepository.createCategory(
            CategoryEditableFields("Salary", null, CategoryType.INCOME, emptyList()),
            now = t0,
        )
        val inactiveId = CategoryId(
            categoryDao.insert(Category(title = "Archived", type = CategoryType.EXPENSE, isActive = false)),
        )

        // Wallet: Groceries x2 (older), Coffee x2 (more recent) -> tie broken by MAX(datetime) DESC => Coffee, Groceries
        transactionDao.insertTransaction(
            Transaction(fromAccountId = walletId, categoryId = groceriesId, fromAmount = Amount(-1000L), datetime = now - 5.days),
        )
        transactionDao.insertTransaction(
            Transaction(fromAccountId = walletId, categoryId = groceriesId, fromAmount = Amount(-1200L), datetime = now - 4.days),
        )
        transactionDao.insertTransaction(
            Transaction(fromAccountId = walletId, categoryId = coffeeId, fromAmount = Amount(-300L), datetime = now - 3.days),
        )
        transactionDao.insertTransaction(
            Transaction(fromAccountId = walletId, categoryId = coffeeId, fromAmount = Amount(-350L), datetime = now - 1.days),
        )
        // Ignored rows on Wallet: inactive category, uncategorized, template, scheduled
        transactionDao.insertTransaction(
            Transaction(fromAccountId = walletId, categoryId = inactiveId, fromAmount = Amount(-500L), datetime = now - 1.hours),
        )
        transactionDao.insertTransaction(
            Transaction(fromAccountId = walletId, categoryId = null, fromAmount = Amount(-500L), datetime = now - 1.hours),
        )
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = walletId,
                categoryId = salaryId,
                fromAmount = Amount(50000L),
                datetime = now - 1.hours,
                type = TransactionType.TEMPLATE,
                templateName = "Payday",
            ),
        )
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = walletId,
                categoryId = salaryId,
                fromAmount = Amount(50000L),
                datetime = now - 1.hours,
                type = TransactionType.SCHEDULED,
            ),
        )

        // Bank: Salary x3 (including via split child)
        transactionDao.insertTransaction(
            Transaction(fromAccountId = bankId, categoryId = salaryId, fromAmount = Amount(100000L), datetime = now - 10.days),
        )
        transactionDao.insertTransaction(
            Transaction(fromAccountId = bankId, categoryId = salaryId, fromAmount = Amount(100000L), datetime = now - 2.days),
        )
        transactionDao.insertTransaction(
            transaction = Transaction(fromAccountId = bankId, categoryId = null, fromAmount = Amount(50000L), datetime = now - 1.days),
            splits = listOf(
                Transaction(fromAccountId = bankId, categoryId = salaryId, fromAmount = Amount(50000L), datetime = now - 1.days),
            ),
        )

        assertEquals(
            listOf(coffeeId, groceriesId),
            categoryRepository.getRecentlyUsedCategoryIds(accountId = walletId, now = now),
        )
        assertEquals(
            listOf(salaryId),
            categoryRepository.getRecentlyUsedCategoryIds(accountId = bankId, now = now),
        )
        assertEquals(
            listOf(salaryId, coffeeId, groceriesId),
            categoryRepository.getRecentlyUsedCategoryIds(accountId = null, now = now),
        )
    }

    @Test
    fun recentlyUsedCategoriesUnionsSixtyDayWindowWithRecentTransactionLimitWithoutDoubleCounting() = runBlocking {
        val now = t0 + 200.days
        val currencyId = CurrencyId(currencyDao.insert(Currency(name = "EUR", title = "Euro", symbol = "€")))
        val accountId = AccountId(
            accountDao.insert(Account(title = "Checking", creationDatetime = t0, currencyId = currencyId)),
        )

        val recentCat = categoryRepository.createCategory(
            CategoryEditableFields("Recent", null, CategoryType.EXPENSE, emptyList()),
            now = t0,
        )
        val mediumOldCat = categoryRepository.createCategory(
            CategoryEditableFields("MediumOld", null, CategoryType.EXPENSE, emptyList()),
            now = t0,
        )
        val veryOldCat = categoryRepository.createCategory(
            CategoryEditableFields("VeryOld", null, CategoryType.EXPENSE, emptyList()),
            now = t0,
        )

        // 2 transactions within 60 days for recentCat
        transactionDao.insertTransaction(
            Transaction(fromAccountId = accountId, categoryId = recentCat, fromAmount = Amount(-100L), datetime = now - 2.days),
        )
        transactionDao.insertTransaction(
            Transaction(fromAccountId = accountId, categoryId = recentCat, fromAmount = Amount(-100L), datetime = now - 1.days),
        )
        // 3 transactions older than 60 days for mediumOldCat -> included by recentTransactionLimit = 5
        transactionDao.insertTransaction(
            Transaction(fromAccountId = accountId, categoryId = mediumOldCat, fromAmount = Amount(-100L), datetime = now - 90.days),
        )
        transactionDao.insertTransaction(
            Transaction(fromAccountId = accountId, categoryId = mediumOldCat, fromAmount = Amount(-100L), datetime = now - 85.days),
        )
        transactionDao.insertTransaction(
            Transaction(fromAccountId = accountId, categoryId = mediumOldCat, fromAmount = Amount(-100L), datetime = now - 80.days),
        )
        // 5 transactions even older for veryOldCat -> outside BOTH 60-day window and last-5 window
        repeat(5) { idx ->
            transactionDao.insertTransaction(
                Transaction(
                    fromAccountId = accountId,
                    categoryId = veryOldCat,
                    fromAmount = Amount(-100L),
                    datetime = now - (150 - idx).days,
                ),
            )
        }

        // mediumOldCat has 3 tx in window, recentCat has 2 tx in window (NOT double-counted to 4),
        // veryOldCat is excluded because it is outside both 60-day and last-5 windows.
        val result = categoryRepository.getRecentlyUsedCategoryIds(
            accountId = accountId,
            now = now,
            recentTransactionLimit = 5,
            limit = 10,
        )
        assertEquals(listOf(mediumOldCat, recentCat), result)
    }
}
