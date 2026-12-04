package dev.jmakovicka.fintozzi.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dev.jmakovicka.fintozzi.data.notification.NotificationTransactionProcessor
import dev.jmakovicka.fintozzi.data.preferences.AppPreferencesStore
import dev.jmakovicka.fintozzi.data.repository.NotificationTemplateRepository
import dev.jmakovicka.fintozzi.data.repository.PayeeRepository
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.dao.TransactionTagDao
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.NotificationTemplate
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.di.AppModule
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import javax.inject.Inject
import kotlin.time.Instant

@HiltAndroidTest
@UninstallModules(AppModule::class)
@RunWith(AndroidJUnit4::class)
class NotificationTransactionProcessorTest {

    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject lateinit var db: MainDatabase
    @Inject lateinit var currencyDao: CurrencyDao
    @Inject lateinit var accountDao: AccountDao
    @Inject lateinit var categoryDao: CategoryDao
    @Inject lateinit var payeeRepository: PayeeRepository
    @Inject lateinit var transactionDao: TransactionDao
    @Inject lateinit var transactionTagDao: TransactionTagDao
    @Inject lateinit var templateRepository: NotificationTemplateRepository
    @Inject lateinit var preferencesStore: AppPreferencesStore
    @Inject lateinit var processor: NotificationTransactionProcessor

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
    fun matchesCardNumberSubstringPayeeAliasRememberedCategoryAndTag() = runBlocking {
        preferencesStore.setNotificationDefaultStatus(TransactionStatus.PENDING)
        preferencesStore.setNotificationSaveBodyToNote(true)

        val usdId = CurrencyId(currencyDao.insert(Currency(name = "USD", title = "US Dollar", symbol = "$", decimals = 2)))
        val cardAccountId = AccountId(
            accountDao.insert(
                Account(
                    title = "Visa Platinum",
                    number = "1234, 5678",
                    creationDatetime = t0,
                    currencyId = usdId,
                ),
            ),
        )
        val groceriesCatId = CategoryId(categoryDao.insert(Category(title = "Groceries")))
        val payeeId = payeeRepository.createPayee(
            title = "Albert",
            aliases = "AHOLD CR\nALBERT #42",
            now = t0,
        )
        // Seed prior transaction so Albert remembers Groceries
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = cardAccountId,
                payeeId = payeeId,
                categoryId = groceriesCatId,
                fromAmount = Amount(-500L),
                datetime = t0,
            ),
        )

        templateRepository.save(
            NotificationTemplate(
                title = "com.example.bank",
                description = "Card purchase",
                template = "Card *{{a}} paid {{p}} at {{e}} #{{r}}",
            ),
            now = t0,
        )

        val result = processor.processNotification(
            packageName = "com.example.bank",
            title = "Bank Alert",
            body = "Card *5678 paid 42.50 at ALBERT #42 #GroceriesRun",
            isGroupSummary = false,
            now = t1,
        )

        assertNotNull(result)
        val tx = result!!.transaction
        assertEquals(cardAccountId, tx.fromAccountId)
        assertEquals(Amount(-4_250L), tx.fromAmount)
        assertEquals(payeeId, tx.payeeId)
        assertEquals(groceriesCatId, tx.categoryId)
        assertEquals(TransactionStatus.PENDING, tx.status)
        assertEquals("Card *5678 paid 42.50 at ALBERT #42 #GroceriesRun", tx.note)

        val tags = transactionTagDao.getTagsForTransaction(tx.id)
        assertEquals(listOf("GroceriesRun"), tags.map { it.title })

        // Account balance updated: -500 + -4250 = -4750
        assertEquals(Amount(-4_750L), accountDao.getById(cardAccountId)!!.totalAmount)
    }

    @Test
    fun supportsForeignCurrencyTransferDisabledRuleAndGroupSummaryFlag() = runBlocking {
        preferencesStore.setNotificationDefaultStatus(TransactionStatus.UNRECONCILED)
        preferencesStore.setNotificationSaveBodyToNote(false)

        val eurId = CurrencyId(currencyDao.insert(Currency(name = "EUR", title = "Euro", symbol = "€", decimals = 2)))
        val jpyId = CurrencyId(currencyDao.insert(Currency(name = "JPY", title = "Japanese Yen", symbol = "¥", decimals = 0)))

        val checkingId = AccountId(
            accountDao.insert(Account(title = "Checking", creationDatetime = t0, currencyId = eurId)),
        )
        val savingsId = AccountId(
            accountDao.insert(Account(title = "Savings", creationDatetime = t0, currencyId = eurId)),
        )

        // Disabled template must be skipped
        templateRepository.save(
            NotificationTemplate(
                title = "com.example.bank",
                template = "Paid {{p}} {{f}}",
                accountId = checkingId,
                isActive = false,
            ),
            now = t0,
        )
        // Foreign currency template
        templateRepository.save(
            NotificationTemplate(
                title = "com.example.bank",
                template = "Paid {{p}} {{f}} at {{e}}",
                accountId = checkingId,
                note = "FX: {{t}}",
            ),
            now = t0,
        )
        // Transfer template matching group summary only
        templateRepository.save(
            NotificationTemplate(
                title = "Bank%",
                template = "Moved {{p}} to {{x}}",
                accountId = checkingId,
                matchGroupSummary = true,
            ),
            now = t0,
        )

        // Foreign currency JPY (0 decimals) -> originalCurrencyId = jpyId, originalFromAmount = -1500, fromAmount = 0
        val fxResult = processor.processNotification(
            packageName = "com.example.bank",
            title = "Card",
            body = "Paid 1,500 JPY at Ramen Shop",
            isGroupSummary = false,
            now = t1,
        )
        assertNotNull(fxResult)
        assertEquals(Amount.ZERO, fxResult!!.transaction.fromAmount)
        assertEquals(jpyId, fxResult.transaction.originalCurrencyId)
        assertEquals(Amount(-1_500L), fxResult.transaction.originalFromAmount)
        assertEquals(TransactionStatus.UNRECONCILED, fxResult.transaction.status)
        assertEquals("FX:", fxResult.transaction.note)

        // Group summary mismatch -> returns null
        assertNull(
            processor.processNotification(
                packageName = "com.other",
                title = "Bank Transfer",
                body = "Moved 100.00 to Savings",
                isGroupSummary = false,
                now = t1,
            ),
        )

        // Group summary match -> creates transfer from Checking to Savings
        val transferResult = processor.processNotification(
            packageName = "com.other",
            title = "Bank Transfer",
            body = "Moved 100.00 to Savings",
            isGroupSummary = true,
            now = t1,
        )
        assertNotNull(transferResult)
        assertEquals(checkingId, transferResult!!.transaction.fromAccountId)
        assertEquals(savingsId, transferResult.transaction.toAccountId)
        assertEquals(Amount(-10_000L), transferResult.transaction.fromAmount)
        assertEquals(Amount(10_000L), transferResult.transaction.toAmount)
        assertNull(transferResult.transaction.note)
    }
}
