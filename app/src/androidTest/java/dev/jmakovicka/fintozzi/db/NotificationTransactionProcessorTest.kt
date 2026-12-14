package dev.jmakovicka.fintozzi.db

import androidx.room3.useWriterConnection
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dev.jmakovicka.fintozzi.data.notification.CapturedNotification
import dev.jmakovicka.fintozzi.data.notification.NotificationTransactionProcessor
import dev.jmakovicka.fintozzi.data.notification.specialization.GoogleWalletSpecialization
import dev.jmakovicka.fintozzi.data.preferences.AppPreferencesStore
import dev.jmakovicka.fintozzi.data.repository.NotificationTemplateRepository
import dev.jmakovicka.fintozzi.data.repository.PayeeRepository
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.PayeeDao
import dev.jmakovicka.fintozzi.db.dao.TagDao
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
    @Inject lateinit var payeeDao: PayeeDao
    @Inject lateinit var tagDao: TagDao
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
    fun `matches card number substring payee alias remembered category and tag`() = runBlocking {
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
    fun `supports foreign currency transfer disabled rule and group summary flag`() = runBlocking {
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

    @Test
    fun `Google Wallet specialization matches accounts aliases and falls back to templates`() = runBlocking {
        preferencesStore.setNotificationSaveBodyToNote(false)
        preferencesStore.setNotificationSpecializationEnabled(GoogleWalletSpecialization.ID, false)

        val uahId = CurrencyId(currencyDao.insert(Currency(name = "UAH", title = "Hryvnia", symbol = "₴", decimals = 2)))
        val eurId = CurrencyId(currencyDao.insert(Currency(name = "EUR", title = "Euro", symbol = "€", decimals = 2)))
        val namedAccountId = AccountId(
            accountDao.insert(
                Account(
                    title = "Сільпо",
                    creationDatetime = t0,
                    currencyId = uahId,
                ),
            ),
        )
        val privatAccountId = AccountId(
            accountDao.insert(
                Account(
                    title = "PrivatBank",
                    number = "6810",
                    creationDatetime = t0,
                    currencyId = uahId,
                ),
            ),
        )
        val groceriesCatId = CategoryId(categoryDao.insert(Category(title = "Groceries")))
        val silpoPayeeId = payeeRepository.createPayee(
            title = "Silpo Market",
            aliases = "SILPO",
            now = t0,
        )
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = namedAccountId,
                payeeId = silpoPayeeId,
                categoryId = groceriesCatId,
                fromAmount = Amount(-100L),
                datetime = t0,
                updateDatetime = t0,
            ),
        )

        val walletNotification = CapturedNotification(
            key = "wallet-1",
            packageName = "com.google.android.apps.walletnfcrel",
            title = "SILPO",
            text = "UAH198.00 with Visa PrivatBank ••6810",
            body = "SILPO UAH198.00 with Visa PrivatBank ••6810",
            isGroupSummary = false,
            postTimeMillis = t1.toEpochMilliseconds(),
        )

        // Disabled by default -> ignored
        assertNull(processor.processNotification(walletNotification, now = t1))

        // Enable Google Wallet specialization with CLEARED default status
        preferencesStore.setNotificationSpecializationEnabled(GoogleWalletSpecialization.ID, true)
        preferencesStore.setNotificationSpecializationDefaultStatus(
            GoogleWalletSpecialization.ID,
            TransactionStatus.CLEARED,
        )

        // Matches card last-4, payee alias SILPO -> Silpo Market, remembered Groceries category, note=null when saveBodyToNote=false
        val created = processor.processNotification(walletNotification, now = t1)
        assertNotNull(created)
        assertEquals(GoogleWalletSpecialization.ID, created!!.specialization?.id)
        assertNull(created.template)
        assertEquals(privatAccountId, created.transaction.fromAccountId)
        assertEquals(Amount(-19_800L), created.transaction.fromAmount)
        assertEquals(silpoPayeeId, created.transaction.payeeId)
        assertEquals(groceriesCatId, created.transaction.categoryId)
        assertEquals(TransactionStatus.CLEARED, created.transaction.status)
        assertNull(created.transaction.note)

        // Group summary notification is ignored by Google Wallet specialization
        assertNull(
            processor.processNotification(
                walletNotification.copy(key = "wallet-group", isGroupSummary = true),
                now = t1,
            ),
        )

        // Foreign ISO currency (EUR on UAH account) matched by exact account title ("Сільпо")
        val fxWallet = CapturedNotification(
            key = "wallet-2",
            packageName = "com.google.android.apps.walletnfcrel",
            title = "Duty Free",
            text = "EUR15.50 with Сільпо",
            body = "Duty Free EUR15.50 with Сільпо",
            isGroupSummary = false,
            postTimeMillis = t1.toEpochMilliseconds(),
        )
        val fxCreated = processor.processNotification(fxWallet, now = t1)
        assertNotNull(fxCreated)
        assertEquals(namedAccountId, fxCreated!!.transaction.fromAccountId)
        assertEquals(Amount.ZERO, fxCreated.transaction.fromAmount)
        assertEquals(eurId, fxCreated.transaction.originalCurrencyId)
        assertEquals(Amount(-1_550L), fxCreated.transaction.originalFromAmount)

        // Unmatched account falls back to user-defined notification template
        templateRepository.save(
            NotificationTemplate(
                title = "com.google.android.apps.walletnfcrel",
                template = "{{*}} {{f}}{{p}} with UnknownCard",
                accountId = namedAccountId,
            ),
            now = t0,
        )
        val fallbackNotif = CapturedNotification(
            key = "wallet-3",
            packageName = "com.google.android.apps.walletnfcrel",
            title = "Cafe",
            text = "UAH45.00 with UnknownCard",
            body = "Cafe UAH45.00 with UnknownCard",
            isGroupSummary = false,
            postTimeMillis = t1.toEpochMilliseconds(),
        )
        val fallbackCreated = processor.processNotification(fallbackNotif, now = t1)
        assertNotNull(fallbackCreated)
        assertNull(fallbackCreated!!.specialization)
        assertNotNull(fallbackCreated.template)
        assertEquals(namedAccountId, fallbackCreated.transaction.fromAccountId)
        assertEquals(Amount(-4_500L), fallbackCreated.transaction.fromAmount)
    }

    @Test
    fun `rolls back auto-created payee and tag when transaction insert fails`() = runBlocking {
        preferencesStore.setNotificationSpecializationEnabled(GoogleWalletSpecialization.ID, true)
        preferencesStore.setNotificationSaveBodyToNote(false)

        val usdId = CurrencyId(currencyDao.insert(Currency(name = "USD", title = "US Dollar", symbol = "$", decimals = 2)))
        val cardAccountId = AccountId(
            accountDao.insert(
                Account(
                    title = "Visa Platinum",
                    number = "5678",
                    creationDatetime = t0,
                    currencyId = usdId,
                ),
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

        db.useWriterConnection { transactor ->
            transactor.usePrepared(
                "CREATE TRIGGER fail_tx_insert BEFORE INSERT ON `Transaction` " +
                    "BEGIN SELECT RAISE(ABORT, 'simulated failure'); END",
            ) { it.step() }
        }

        val templateFailure = runCatching {
            processor.processNotification(
                packageName = "com.example.bank",
                title = "Bank Alert",
                body = "Card *5678 paid 12.34 at BrandNewMerchant #BrandNewTag",
                isGroupSummary = false,
                now = t1,
            )
        }
        assertNotNull(templateFailure.exceptionOrNull())
        assertEquals(emptyList<Any>(), payeeDao.getAll())
        assertEquals(emptyList<Any>(), tagDao.getAll())
        assertEquals(Amount.ZERO, accountDao.getById(cardAccountId)!!.totalAmount)

        val specializationFailure = runCatching {
            processor.processNotification(
                CapturedNotification(
                    key = "wallet-fail",
                    packageName = "com.google.android.apps.walletnfcrel",
                    title = "AnotherNewMerchant",
                    text = "USD19.99 with Visa Platinum ••5678",
                    body = "AnotherNewMerchant USD19.99 with Visa Platinum ••5678",
                    isGroupSummary = false,
                    postTimeMillis = t1.toEpochMilliseconds(),
                ),
                now = t1,
            )
        }
        assertNotNull(specializationFailure.exceptionOrNull())
        assertEquals(emptyList<Any>(), payeeDao.getAll())
        assertEquals(emptyList<Any>(), tagDao.getAll())
        assertEquals(Amount.ZERO, accountDao.getById(cardAccountId)!!.totalAmount)
    }
}
