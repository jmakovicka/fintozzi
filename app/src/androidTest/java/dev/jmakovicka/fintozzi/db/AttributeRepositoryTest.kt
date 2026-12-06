package dev.jmakovicka.fintozzi.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dev.jmakovicka.fintozzi.data.attribute.AttributeEditableFields
import dev.jmakovicka.fintozzi.data.repository.AttributeRepository
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.AttributeDao
import dev.jmakovicka.fintozzi.db.dao.CategoryAttributeDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.TransactionAttributeDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Attribute
import dev.jmakovicka.fintozzi.db.entities.AttributeId
import dev.jmakovicka.fintozzi.db.entities.AttributeType
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryAttribute
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionAttribute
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
class AttributeRepositoryTest {

    @get:Rule
    var hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var db: MainDatabase

    @Inject
    lateinit var attributeRepository: AttributeRepository

    @Inject
    lateinit var attributeDao: AttributeDao

    @Inject
    lateinit var categoryDao: CategoryDao

    @Inject
    lateinit var categoryAttributeDao: CategoryAttributeDao

    @Inject
    lateinit var currencyDao: CurrencyDao

    @Inject
    lateinit var accountDao: AccountDao

    @Inject
    lateinit var transactionDao: TransactionDao

    @Inject
    lateinit var transactionAttributeDao: TransactionAttributeDao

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
    fun `create update and observe ordered excludes system attributes`() = runBlocking {
        // Legacy Financisto system attribute with negative ID should be excluded from user list
        attributeDao.insert(
            Attribute(
                id = AttributeId(-1L),
                type = AttributeType.CHECKBOX,
                title = "DELETE_AFTER_EXPIRED",
                defaultValue = "true",
            ),
        )

        val receiptId = attributeRepository.createAttribute(
            AttributeEditableFields(
                title = "  Receipt  ",
                type = AttributeType.CHECKBOX,
                listValues = " Attached ; Missing ",
                defaultValue = "true",
            ),
            now = t0,
        )
        val fuelId = attributeRepository.createAttribute(
            AttributeEditableFields(
                title = "fuel type",
                type = AttributeType.LIST,
                listValues = " Petrol ; Diesel ; EV ; ",
                defaultValue = "Petrol",
            ),
            now = t0,
        )

        val ordered = attributeRepository.observeAllOrdered().first()
        assertEquals(listOf(fuelId, receiptId), ordered.map { it.id })
        assertEquals("Petrol;Diesel;EV", ordered[0].listValues)
        assertEquals("Petrol", ordered[0].defaultValue)
        assertEquals("Receipt", ordered[1].title)
        assertEquals("Attached;Missing", ordered[1].listValues)
        assertEquals("true", ordered[1].defaultValue)

        // Update LIST -> TEXT clears stale listValues
        attributeRepository.updateAttribute(
            attributeId = fuelId,
            fields = AttributeEditableFields(
                title = "Fuel note",
                type = AttributeType.TEXT,
                listValues = "Petrol;Diesel;EV",
                defaultValue = "95 octane",
            ),
            now = t1,
        )

        val updated = attributeRepository.getAttribute(fuelId)
        assertNotNull(updated)
        assertEquals("Fuel note", updated!!.title)
        assertEquals(AttributeType.TEXT, updated.type)
        assertNull(updated.listValues)
        assertEquals("95 octane", updated.defaultValue)
        assertEquals(t1, updated.updateDatetime)
    }

    @Test
    fun `observe usage counts and cascade delete to categories and transactions`() = runBlocking {
        val attrId = attributeRepository.createAttribute(
            AttributeEditableFields(
                title = "Odometer",
                type = AttributeType.NUMBER,
                listValues = null,
                defaultValue = null,
            ),
            now = t0,
        )

        val cat1Id = CategoryId(categoryDao.insertAll(Category(title = "Car")).first())
        val cat2Id = CategoryId(categoryDao.insertAll(Category(title = "Fuel", parentId = cat1Id)).first())
        categoryAttributeDao.insertAll(
            CategoryAttribute(categoryId = cat1Id, attributeId = attrId),
            CategoryAttribute(categoryId = cat2Id, attributeId = attrId),
        )

        val currencyId = CurrencyId(currencyDao.insert(Currency(name = "EUR", title = "Euro", symbol = "€")))
        val accountId = AccountId(
            accountDao.insert(
                Account(title = "Wallet", creationDatetime = t0, currencyId = currencyId),
            ),
        )
        val tx = transactionDao.insertTransaction(
            Transaction(fromAccountId = accountId, categoryId = cat2Id, fromAmount = Amount(-5000L), datetime = t0),
        )
        transactionAttributeDao.insertAll(
            TransactionAttribute(transactionId = tx.id, attributeId = attrId, value = "123456"),
        )

        val withUsage = attributeRepository.observeAllWithUsage().first()
        assertEquals(1, withUsage.size)
        assertEquals(2, withUsage[0].categoryCount)
        assertEquals(1, withUsage[0].transactionCount)

        // Deleting attribute cascades to CategoryAttribute and TransactionAttribute
        assertTrue(attributeRepository.deleteAttribute(attrId))
        assertFalse(attributeRepository.deleteAttribute(attrId))
        assertNull(attributeRepository.getAttribute(attrId))
        assertTrue(categoryAttributeDao.getAll().isEmpty())
        assertTrue(transactionAttributeDao.getAll().isEmpty())
        // Categories and transactions themselves remain intact
        assertEquals(2, categoryDao.getAll().size)
        assertNotNull(transactionDao.getTransaction(tx.id))
    }
}
