package dev.jmakovicka.fintozzi.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dev.jmakovicka.fintozzi.data.repository.TagRepository
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.BudgetDao
import dev.jmakovicka.fintozzi.db.dao.BudgetTagDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.TagDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.dao.TransactionTagDao
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Budget
import dev.jmakovicka.fintozzi.db.entities.BudgetId
import dev.jmakovicka.fintozzi.db.entities.BudgetTag
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Tag
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionTag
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
class TagRepositoryTest {

    @get:Rule
    var hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var db: MainDatabase

    @Inject
    lateinit var tagRepository: TagRepository

    @Inject
    lateinit var tagDao: TagDao

    @Inject
    lateinit var categoryDao: CategoryDao

    @Inject
    lateinit var currencyDao: CurrencyDao

    @Inject
    lateinit var accountDao: AccountDao

    @Inject
    lateinit var transactionDao: TransactionDao

    @Inject
    lateinit var transactionTagDao: TransactionTagDao

    @Inject
    lateinit var budgetDao: BudgetDao

    @Inject
    lateinit var budgetTagDao: BudgetTagDao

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
    fun createUpdateAndObserveOrderedPreservesSortOrderAndColor() = runBlocking {
        val homeId = TagId(
            tagDao.insert(
                Tag(
                    title = "Home Renovation",
                    color = 0xFF43A047.toInt(),
                    isActive = true,
                    sortOrder = 5,
                    updateDatetime = t0,
                ),
            ),
        )
        val tripId = tagRepository.createTag(
            title = "  Summer Trip  ",
            color = 0xFF039BE5.toInt(),
            isActive = true,
            now = t0,
        )
        val archivedId = tagRepository.createTag(
            title = "Archive 2024",
            color = null,
            isActive = false,
            now = t0,
        )

        val initial = tagRepository.observeAllWithUsage().first()
        assertEquals(listOf(homeId, tripId, archivedId), initial.map { it.tag.id })
        assertEquals("Summer Trip", initial[1].tag.title)
        assertEquals(0xFF039BE5.toInt(), initial[1].tag.color)

        // Updating editable fields preserves sortOrder and updates color
        tagRepository.updateTag(
            tagId = homeId,
            title = "  Kitchen Remodel  ",
            color = 0xFFE53935.toInt(),
            isActive = false,
            now = t1,
        )

        val updated = tagRepository.getTag(homeId)
        assertNotNull(updated)
        assertEquals("Kitchen Remodel", updated!!.title)
        assertEquals(0xFFE53935.toInt(), updated.color)
        assertFalse(updated.isActive)
        assertEquals(5, updated.sortOrder)
        assertEquals(t1, updated.updateDatetime)

        // Toggle active back on
        tagRepository.setActive(tagId = homeId, isActive = true, now = t1)
        assertTrue(tagRepository.getTag(homeId)!!.isActive)
    }

    @Test
    fun observeUsageCountsAndDeleteAppliesForeignKeyCascades() = runBlocking {
        val tagId = tagRepository.createTag(title = "Vacation", color = 0xFF039BE5.toInt(), now = t0)

        val currencyId = CurrencyId(currencyDao.insert(Currency(name = "EUR", title = "Euro", symbol = "€")))
        val accountId = AccountId(
            accountDao.insert(
                Account(title = "Wallet", creationDatetime = t0, currencyId = currencyId),
            ),
        )
        val categoryId = CategoryId(
            categoryDao.insert(Category(title = "Travel")),
        )
        val tx = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountId,
                categoryId = categoryId,
                fromAmount = Amount(-10_000L),
                datetime = t0,
            ),
        )
        transactionTagDao.insertAll(TransactionTag(transactionId = tx.id, tagId = tagId))

        val budgetId = BudgetId(
            budgetDao.insertAll(
                Budget(title = "Vacation Budget", currencyId = currencyId, amount = Amount(50_000L)),
            ).single(),
        )
        budgetTagDao.insertAll(BudgetTag(budgetId = budgetId, tagId = tagId))

        val withUsage = tagRepository.observeAllWithUsage().first()
        assertEquals(1, withUsage.size)
        assertEquals(1, withUsage[0].transactionCount)
        assertEquals(1, withUsage[0].budgetCount)

        assertTrue(tagRepository.deleteTag(tagId))
        assertFalse(tagRepository.deleteTag(tagId))
        assertNull(tagRepository.getTag(tagId))

        // Foreign keys cascade TransactionTag and BudgetTag while preserving Transaction and Budget
        assertNotNull(transactionDao.getTransaction(tx.id))
        assertTrue(transactionTagDao.getByTransactionId(tx.id).isEmpty())
        assertTrue(budgetTagDao.getByBudgetId(budgetId).isEmpty())
        assertEquals(1, budgetDao.getAll().size)
    }
}
