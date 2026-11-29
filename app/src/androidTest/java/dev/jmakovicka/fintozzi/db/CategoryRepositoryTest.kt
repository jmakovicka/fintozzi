package dev.jmakovicka.fintozzi.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dev.jmakovicka.fintozzi.data.category.CategoryEditableFields
import dev.jmakovicka.fintozzi.data.category.CategoryMoveDirection
import dev.jmakovicka.fintozzi.data.category.CategoryTreeHelper
import dev.jmakovicka.fintozzi.data.repository.CategoryRepository
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.AttributeDao
import dev.jmakovicka.fintozzi.db.dao.CategoryAttributeDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Attribute
import dev.jmakovicka.fintozzi.db.entities.AttributeId
import dev.jmakovicka.fintozzi.db.entities.AttributeType
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Transaction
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

        assertTrue(categoryRepository.moveCategory(bId, CategoryMoveDirection.TOP, now = t1))
        assertFalse(categoryRepository.moveCategory(bId, CategoryMoveDirection.TOP, now = t1))

        val afterTop = CategoryTreeHelper.groupChildrenByParent(categoryRepository.getAll())[null].orEmpty()
        assertEquals(listOf(bId, cId, aId), afterTop.map { it.id })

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
}
