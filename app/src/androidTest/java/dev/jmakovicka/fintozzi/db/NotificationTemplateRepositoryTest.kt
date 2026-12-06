package dev.jmakovicka.fintozzi.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dev.jmakovicka.fintozzi.data.repository.NotificationTemplateRepository
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.PayeeDao
import dev.jmakovicka.fintozzi.db.dao.TagDao
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.NotificationTemplate
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.Tag
import dev.jmakovicka.fintozzi.db.entities.TagId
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

@HiltAndroidTest
@UninstallModules(AppModule::class)
@RunWith(AndroidJUnit4::class)
class NotificationTemplateRepositoryTest {

    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject lateinit var db: MainDatabase
    @Inject lateinit var currencyDao: CurrencyDao
    @Inject lateinit var accountDao: AccountDao
    @Inject lateinit var categoryDao: CategoryDao
    @Inject lateinit var payeeDao: PayeeDao
    @Inject lateinit var tagDao: TagDao
    @Inject lateinit var repository: NotificationTemplateRepository

    private val t0 = Instant.fromEpochMilliseconds(1_740_000_000_000L)
    private val t1 = Instant.fromEpochMilliseconds(1_740_000_060_000L)

    @Before
    fun setup() {
        hiltRule.inject()
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun `find active matching supports LIKE wildcard package name priority and active toggle`() = runBlocking {
        val idPackage = repository.save(
            NotificationTemplate(
                title = "com.example.bank",
                description = "Package rule",
                template = "Paid {{p}}",
            ),
            now = t0,
        )
        val idWildcardLong = repository.save(
            NotificationTemplate(
                title = "Bank%",
                description = "Specific wildcard",
                template = "Card {{a}} spent {{p}} at {{e}}",
            ),
            now = t0,
        )
        val idWildcardShort = repository.save(
            NotificationTemplate(
                title = "Bank%",
                description = "Generic wildcard",
                template = "Spent {{p}}",
            ),
            now = t0,
        )
        val idDisabled = repository.save(
            NotificationTemplate(
                title = "com.example.bank",
                description = "Disabled rule",
                template = "Disabled {{p}}",
                isActive = false,
            ),
            now = t0,
        )

        val matched = repository.findActiveMatching(
            packageName = "com.example.bank",
            title = "Bank Alert",
        )
        assertEquals(listOf(idPackage, idWildcardLong, idWildcardShort), matched.map { it.id })
        assertFalse(matched.any { it.id == idDisabled })

        // Reorder puts generic wildcard first
        repository.reorder(listOf(idWildcardShort, idWildcardLong, idPackage, idDisabled))
        val reordered = repository.findActiveMatching(
            packageName = "com.example.bank",
            title = "Bank Alert",
        )
        assertEquals(listOf(idWildcardShort, idWildcardLong, idPackage), reordered.map { it.id })

        // Disabling a template immediately excludes it from matching
        repository.setActive(idWildcardShort, isActive = false, now = t1)
        val afterDisable = repository.findActiveMatching(
            packageName = "com.example.bank",
            title = "Bank Alert",
        )
        assertEquals(listOf(idWildcardLong, idPackage), afterDisable.map { it.id })
    }

    @Test
    fun `deleting referenced entities sets template foreign keys to null`() = runBlocking {
        val usdId = CurrencyId(currencyDao.insert(Currency(name = "USD", title = "US Dollar", symbol = "$")))
        val accountId = AccountId(accountDao.insert(Account(title = "Card", creationDatetime = t0, currencyId = usdId)))
        val categoryId = CategoryId(categoryDao.insert(Category(title = "Food")))
        val payeeId = PayeeId(payeeDao.insert(Payee(title = "Cafe")))
        val tagId = TagId(tagDao.insert(Tag(title = "Work")))

        val templateId = repository.save(
            NotificationTemplate(
                title = "com.example.bank",
                template = "Spent {{p}}",
                accountId = accountId,
                categoryId = categoryId,
                payeeId = payeeId,
                tagId = tagId,
            ),
            now = t0,
        )

        payeeDao.deleteById(payeeId)
        tagDao.deleteById(tagId)

        val reloaded = repository.getById(templateId)
        assertNotNull(reloaded)
        assertNull(reloaded!!.payeeId)
        assertNull(reloaded.tagId)
        assertEquals(accountId, reloaded.accountId)
        assertEquals(categoryId, reloaded.categoryId)

        val copyId = repository.duplicate(templateId, now = t1)
        assertNotNull(copyId)
        assertTrue(repository.delete(copyId!!))
        assertNull(repository.getById(copyId))
    }
}
