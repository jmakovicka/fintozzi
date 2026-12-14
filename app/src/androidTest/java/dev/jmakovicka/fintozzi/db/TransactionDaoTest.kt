package dev.jmakovicka.fintozzi.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dev.jmakovicka.fintozzi.data.preferences.ExchangeRateSource
import dev.jmakovicka.fintozzi.data.repository.TransactionRepository
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.AttributeDao
import dev.jmakovicka.fintozzi.db.dao.BlotterDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyExchangeRateDao
import dev.jmakovicka.fintozzi.db.dao.PayeeDao
import dev.jmakovicka.fintozzi.db.dao.TagDao
import dev.jmakovicka.fintozzi.db.dao.TransactionAttributeDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.dao.TransactionTagDao
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Attribute
import dev.jmakovicka.fintozzi.db.entities.AttributeId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRate
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.Tag
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionAttribute
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.db.entities.TransactionTag
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import dev.jmakovicka.fintozzi.di.AppModule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
class TransactionDaoTest {

    @get:Rule
    var hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var db: MainDatabase

    @Inject
    lateinit var currencyDao: CurrencyDao

    @Inject
    lateinit var exchangeRateDao: CurrencyExchangeRateDao

    @Inject
    lateinit var accountDao: AccountDao

    @Inject
    lateinit var categoryDao: CategoryDao

    @Inject
    lateinit var attributeDao: AttributeDao

    @Inject
    lateinit var payeeDao: PayeeDao

    @Inject
    lateinit var tagDao: TagDao

    @Inject
    lateinit var transactionDao: TransactionDao

    @Inject
    lateinit var transactionAttributeDao: TransactionAttributeDao

    @Inject
    lateinit var transactionTagDao: TransactionTagDao

    @Inject
    lateinit var blotterDao: BlotterDao

    @Inject
    lateinit var transactionRepository: TransactionRepository

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `can insert transaction`() = runBlocking {
        val transactions = transactionDao.getAll()
        assertEquals(0, transactions.size)
    }

    @Test
    fun `blotter entry loads root category with null parentId`() = runBlocking {
        val currencyIds = createCurrencies(
            currencyDao,
            listOf(Currency(title = "Euro", name = "EUR", symbol = "€"))
        )
        val accountIds = createAccounts(accountDao, mapOf("Cash" to "EUR"), currencyIds)
        val categoryIds = createDefaultCategories(categoryDao)

        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash"]!!,
                categoryId = categoryIds["A"],
                fromAmount = Amount(-1000)
            )
        )

        val entries = blotterDao.getTransactionsForAccount(accountIds["Cash"]!!)
        assertEquals(1, entries.size)
        assertNotNull(entries.single().category)
        assertEquals("A", entries.single().category!!.title)
        assertNull(entries.single().category!!.parentId)
    }

    @Test
    fun `update transaction status clears and reconciles regular and split transactions`() = runBlocking {
        val currencyIds = createCurrencies(
            currencyDao,
            listOf(Currency(title = "Euro", name = "EUR", symbol = "€")),
        )
        val accountIds = createAccounts(accountDao, mapOf("Cash" to "EUR"), currencyIds)
        val cash = accountIds["Cash"]!!
        val categoryIds = createDefaultCategories(categoryDao)

        val regular = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = cash,
                categoryId = categoryIds["A"],
                fromAmount = Amount(-500L),
                status = TransactionStatus.UNRECONCILED,
                datetime = Instant.fromEpochMilliseconds(1_000L),
            ),
        )

        assertTrue(transactionRepository.updateTransactionStatus(regular.id, TransactionStatus.CLEARED))
        assertEquals(TransactionStatus.CLEARED, transactionDao.getTransaction(regular.id)!!.status)
        assertEquals(Amount(-500L), accountDao.getTotalAmountForAccount(cash))

        assertTrue(transactionRepository.updateTransactionStatus(regular.id, TransactionStatus.RECONCILED))
        assertEquals(TransactionStatus.RECONCILED, transactionDao.getTransaction(regular.id)!!.status)

        val splitParent = transactionDao.insertTransaction(
            transaction = Transaction(
                fromAccountId = cash,
                fromAmount = Amount(-1_000L),
                status = TransactionStatus.UNRECONCILED,
                datetime = Instant.fromEpochMilliseconds(2_000L),
            ),
            splits = listOf(
                Transaction(
                    fromAccountId = cash,
                    categoryId = categoryIds["A"],
                    fromAmount = Amount(-400L),
                    status = TransactionStatus.UNRECONCILED,
                    datetime = Instant.fromEpochMilliseconds(2_000L),
                ),
                Transaction(
                    fromAccountId = cash,
                    categoryId = categoryIds["A"],
                    fromAmount = Amount(-600L),
                    status = TransactionStatus.UNRECONCILED,
                    datetime = Instant.fromEpochMilliseconds(2_000L),
                ),
            ),
        )
        val firstChild = transactionDao.getSplitsForTransaction(splitParent.id).first()

        // Updating via split child redirects to parent and updates parent + all splits
        assertTrue(transactionRepository.updateTransactionStatus(firstChild.id, TransactionStatus.CLEARED))
        assertEquals(TransactionStatus.CLEARED, transactionDao.getTransaction(splitParent.id)!!.status)
        assertTrue(
            transactionDao.getSplitsForTransaction(splitParent.id)
                .all { it.status == TransactionStatus.CLEARED },
        )

        assertTrue(transactionRepository.updateTransactionStatus(splitParent.id, TransactionStatus.RECONCILED))
        assertEquals(TransactionStatus.RECONCILED, transactionDao.getTransaction(splitParent.id)!!.status)
        assertTrue(
            transactionDao.getSplitsForTransaction(splitParent.id)
                .all { it.status == TransactionStatus.RECONCILED },
        )

        // Missing transaction returns false
        assertFalse(transactionRepository.updateTransactionStatus(TransactionId(999_999L), TransactionStatus.CLEARED))
    }

    @Test
    fun `duplicate transaction duplicates regular transfer and split transactions with attributes and balances`() = runBlocking {
        val currencyIds = createCurrencies(
            currencyDao,
            listOf(
                Currency(title = "Euro", name = "EUR", symbol = "€"),
                Currency(title = "US Dollar", name = "USD", symbol = "$"),
            ),
        )
        val eurId = currencyIds["EUR"]!!
        val usdId = currencyIds["USD"]!!
        val accountIds = createAccounts(
            accountDao,
            mapOf("Cash" to "EUR", "Savings" to "USD"),
            currencyIds,
        )
        val cash = accountIds["Cash"]!!
        val savings = accountIds["Savings"]!!
        val categoryIds = createDefaultCategories(categoryDao)
        val payeeId = PayeeId(payeeDao.insertAll(Payee(title = "Supermarket")).single())
        val tagId = TagId(tagDao.insertAll(Tag(title = "Trip")).single())
        val attrId = AttributeId(attributeDao.insertAll(Attribute(title = "Receipt")).single())

        // 1. Regular foreign-currency expense with attributes, tags, and RECONCILED status
        val originalRegular = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = cash,
                categoryId = categoryIds["A"],
                payeeId = payeeId,
                note = "Groceries",
                fromAmount = Amount(-920L),
                originalCurrencyId = usdId,
                originalFromAmount = Amount(-1_000L),
                datetime = Instant.fromEpochMilliseconds(1_000L),
                status = TransactionStatus.RECONCILED,
            ),
        )
        transactionAttributeDao.insertAll(
            TransactionAttribute(transactionId = originalRegular.id, attributeId = attrId, value = "R-42"),
        )
        transactionTagDao.insertAll(
            TransactionTag(transactionId = originalRegular.id, tagId = tagId),
        )

        val dupRegularNow = Instant.fromEpochMilliseconds(5_000L)
        val dupRegularId = transactionRepository.duplicateTransaction(originalRegular.id, now = dupRegularNow)
        assertNotNull(dupRegularId)
        assertNotEquals(originalRegular.id.value, dupRegularId!!.value)

        val dupRegular = transactionDao.getTransaction(dupRegularId)!!
        assertEquals(cash.value, dupRegular.fromAccountId.value)
        assertNull(dupRegular.toAccountId)
        assertEquals(categoryIds["A"]!!.value, dupRegular.categoryId!!.value)
        assertEquals(payeeId.value, dupRegular.payeeId!!.value)
        assertEquals(listOf(tagId), transactionTagDao.getByTransactionId(dupRegularId).map { it.tagId })
        assertEquals("Groceries", dupRegular.note)
        assertEquals(Amount(-920L), dupRegular.fromAmount)
        assertEquals(usdId.value, dupRegular.originalCurrencyId!!.value)
        assertEquals(Amount(-1_000L), dupRegular.originalFromAmount)
        assertEquals(dupRegularNow, dupRegular.datetime)
        assertEquals(dupRegularNow, dupRegular.updateDatetime)
        assertEquals(TransactionType.REGULAR, dupRegular.type)
        assertEquals(TransactionStatus.UNRECONCILED, dupRegular.status)

        val dupRegularAttrs = transactionAttributeDao.getForTransactions(listOf(dupRegularId))
        assertEquals(1, dupRegularAttrs.size)
        assertEquals(attrId.value, dupRegularAttrs.single().attributeId.value)
        assertEquals("R-42", dupRegularAttrs.single().value)

        // Original remains untouched
        assertEquals(TransactionStatus.RECONCILED, transactionDao.getTransaction(originalRegular.id)!!.status)
        assertEquals(Amount(-1_840L), accountDao.getTotalAmountForAccount(cash))
        assertEquals(Amount(-1_840L), transactionDao.getAccountRunningBalance(cash, dupRegularNow, dupRegularId))

        // 2. Multi-currency transfer
        val originalTransfer = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = cash,
                toAccountId = savings,
                fromAmount = Amount(-500L),
                toAmount = Amount(550L),
                note = "FX transfer",
                datetime = Instant.fromEpochMilliseconds(2_000L),
                status = TransactionStatus.CLEARED,
            ),
        )
        val dupTransferNow = Instant.fromEpochMilliseconds(6_000L)
        val dupTransferId = transactionRepository.duplicateTransaction(originalTransfer.id, now = dupTransferNow)!!
        val dupTransfer = transactionDao.getTransaction(dupTransferId)!!
        assertEquals(cash.value, dupTransfer.fromAccountId.value)
        assertEquals(savings.value, dupTransfer.toAccountId!!.value)
        assertEquals(Amount(-500L), dupTransfer.fromAmount)
        assertEquals(Amount(550L), dupTransfer.toAmount)
        assertEquals("FX transfer", dupTransfer.note)
        assertEquals(dupTransferNow, dupTransfer.datetime)
        assertEquals(TransactionStatus.UNRECONCILED, dupTransfer.status)
        assertEquals(Amount(-2_840L), accountDao.getTotalAmountForAccount(cash))
        assertEquals(Amount(1_100L), accountDao.getTotalAmountForAccount(savings))

        // 3. Split transaction (including a split transfer + per-split attribute), duplicated via split child
        val originalSplitParent = transactionDao.insertTransaction(
            transaction = Transaction(
                fromAccountId = cash,
                payeeId = payeeId,
                note = "Mixed split",
                fromAmount = Amount(-1_000L),
                datetime = Instant.fromEpochMilliseconds(3_000L),
                status = TransactionStatus.RECONCILED,
            ),
            splits = listOf(
                Transaction(
                    fromAccountId = cash,
                    categoryId = categoryIds["A"],
                    note = "Food part",
                    fromAmount = Amount(-600L),
                    datetime = Instant.fromEpochMilliseconds(3_000L),
                    status = TransactionStatus.RECONCILED,
                ),
                Transaction(
                    fromAccountId = cash,
                    toAccountId = savings,
                    note = "Savings part",
                    fromAmount = Amount(-400L),
                    toAmount = Amount(440L),
                    datetime = Instant.fromEpochMilliseconds(3_000L),
                    status = TransactionStatus.RECONCILED,
                ),
            ),
        )
        val originalSplits = transactionDao.getSplitsForTransaction(originalSplitParent.id)
        val originalCategorySplit = originalSplits.first { it.toAccountId == null }
        val originalTransferSplit = originalSplits.first { it.toAccountId != null }
        transactionAttributeDao.insertAll(
            TransactionAttribute(transactionId = originalCategorySplit.id, attributeId = attrId, value = "Split-Attr"),
        )
        transactionTagDao.insertAll(
            TransactionTag(transactionId = originalCategorySplit.id, tagId = tagId),
        )

        val dupSplitNow = Instant.fromEpochMilliseconds(7_000L)
        // Duplicate using the split transfer child ID -> redirects to parent
        val dupSplitParentId = transactionRepository.duplicateTransaction(originalTransferSplit.id, now = dupSplitNow)!!
        assertNotEquals(originalSplitParent.id.value, dupSplitParentId.value)

        val dupSplitParent = transactionDao.getTransaction(dupSplitParentId)!!
        assertTrue(dupSplitParent.isSplitParent)
        assertNull(dupSplitParent.parentId)
        assertNull(dupSplitParent.toAccountId)
        assertEquals(Amount(-1_000L), dupSplitParent.fromAmount)
        assertEquals("Mixed split", dupSplitParent.note)
        assertEquals(dupSplitNow, dupSplitParent.datetime)
        assertEquals(TransactionStatus.UNRECONCILED, dupSplitParent.status)

        val dupSplits = transactionDao.getSplitsForTransaction(dupSplitParentId)
        assertEquals(2, dupSplits.size)
        assertTrue(dupSplits.all { it.parentId == dupSplitParentId })
        assertTrue(dupSplits.all { it.datetime == dupSplitNow })
        assertTrue(dupSplits.all { it.status == TransactionStatus.UNRECONCILED })

        val dupCategorySplit = dupSplits.first { it.toAccountId == null }
        assertEquals(categoryIds["A"]!!.value, dupCategorySplit.categoryId!!.value)
        assertEquals(listOf(tagId), transactionTagDao.getByTransactionId(dupCategorySplit.id).map { it.tagId })
        assertEquals("Food part", dupCategorySplit.note)
        assertEquals(Amount(-600L), dupCategorySplit.fromAmount)
        val dupSplitAttrs = transactionAttributeDao.getForTransactions(listOf(dupCategorySplit.id))
        assertEquals(1, dupSplitAttrs.size)
        assertEquals("Split-Attr", dupSplitAttrs.single().value)

        val dupTransferSplit = dupSplits.first { it.toAccountId != null }
        assertEquals(savings.value, dupTransferSplit.toAccountId!!.value)
        assertEquals("Savings part", dupTransferSplit.note)
        assertEquals(Amount(-400L), dupTransferSplit.fromAmount)
        assertEquals(Amount(440L), dupTransferSplit.toAmount)

        // Final balances:
        // Cash: -920*2 (-1840) + -500*2 (-1000) + -1000*2 (-2000) = -4840
        // Savings: 550*2 (1100) + 440*2 (880) = 1980
        assertEquals(Amount(-4_840L), accountDao.getTotalAmountForAccount(cash))
        assertEquals(Amount(1_980L), accountDao.getTotalAmountForAccount(savings))
        assertEquals(Amount(-4_840L), transactionDao.getAccountRunningBalance(cash, dupSplitNow, dupSplitParentId))
        assertEquals(Amount(1_980L), transactionDao.getAccountRunningBalance(savings, dupSplitNow, dupTransferSplit.id))

        // 4. Non-existent transaction returns null
        assertNull(transactionRepository.duplicateTransaction(TransactionId(999_999L), now = dupSplitNow))
        assertNotNull(eurId)
    }

    @Test
    fun `save as template copies regular transfer and split as templates without changing balances or blotter`() = runBlocking {
        val currencyIds = createCurrencies(
            currencyDao,
            listOf(
                Currency(title = "Euro", name = "EUR", symbol = "€"),
                Currency(title = "US Dollar", name = "USD", symbol = "$"),
            ),
        )
        val usdId = currencyIds["USD"]!!
        val accountIds = createAccounts(
            accountDao,
            mapOf("Cash" to "EUR", "Savings" to "USD"),
            currencyIds,
        )
        val cash = accountIds["Cash"]!!
        val savings = accountIds["Savings"]!!
        val categoryIds = createDefaultCategories(categoryDao)
        val payeeId = PayeeId(payeeDao.insertAll(Payee(title = "Landlord")).single())
        val tagId = TagId(tagDao.insertAll(Tag(title = "Home")).single())
        val attrId = AttributeId(attributeDao.insertAll(Attribute(title = "Ref")).single())

        // 1. Regular foreign-currency transaction with attributes and tags
        val regular = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = cash,
                categoryId = categoryIds["A"],
                payeeId = payeeId,
                note = "Monthly rent",
                fromAmount = Amount(-100_00L),
                originalCurrencyId = usdId,
                originalFromAmount = Amount(-110_00L),
                datetime = Instant.fromEpochMilliseconds(1_000L),
                status = TransactionStatus.RECONCILED,
            ),
        )
        transactionAttributeDao.insertAll(
            TransactionAttribute(transactionId = regular.id, attributeId = attrId, value = "INV-1"),
        )
        transactionTagDao.insertAll(
            TransactionTag(transactionId = regular.id, tagId = tagId),
        )

        val cashBalanceBefore = accountDao.getTotalAmountForAccount(cash)
        val savingsBalanceBefore = accountDao.getTotalAmountForAccount(savings)
        assertEquals(1, blotterDao.getTransactionsForAccount(cash).size)

        val tplNow = Instant.fromEpochMilliseconds(10_000L)
        val regularTemplateId = transactionRepository.saveAsTemplate(
            transactionId = regular.id,
            templateName = "  Rent Template  ",
            now = tplNow,
        )!!
        assertNotEquals(regular.id.value, regularTemplateId.value)

        val regularTemplate = transactionDao.getTransaction(regularTemplateId)!!
        assertEquals(TransactionType.TEMPLATE, regularTemplate.type)
        assertEquals("Rent Template", regularTemplate.templateName)
        assertEquals(TransactionStatus.UNRECONCILED, regularTemplate.status)
        assertEquals(tplNow, regularTemplate.datetime)
        assertEquals(Amount(-100_00L), regularTemplate.fromAmount)
        assertEquals(usdId.value, regularTemplate.originalCurrencyId!!.value)
        assertEquals(Amount(-110_00L), regularTemplate.originalFromAmount)
        assertEquals(payeeId.value, regularTemplate.payeeId!!.value)
        assertEquals(listOf(tagId), transactionTagDao.getByTransactionId(regularTemplateId).map { it.tagId })
        assertEquals("Monthly rent", regularTemplate.note)

        val regularTemplateAttrs = transactionAttributeDao.getForTransactions(listOf(regularTemplateId))
        assertEquals(1, regularTemplateAttrs.size)
        assertEquals("INV-1", regularTemplateAttrs.single().value)

        // Balances and regular blotter are untouched
        assertEquals(cashBalanceBefore, accountDao.getTotalAmountForAccount(cash))
        assertEquals(savingsBalanceBefore, accountDao.getTotalAmountForAccount(savings))
        assertEquals(1, blotterDao.getTransactionsForAccount(cash).size)

        // 2. Split transaction (with split transfer & split attribute) saved via split child ID
        val splitParent = transactionDao.insertTransaction(
            transaction = Transaction(
                fromAccountId = cash,
                payeeId = payeeId,
                note = "Split bill",
                fromAmount = Amount(-1_000L),
                datetime = Instant.fromEpochMilliseconds(2_000L),
                status = TransactionStatus.CLEARED,
            ),
            splits = listOf(
                Transaction(
                    fromAccountId = cash,
                    categoryId = categoryIds["A"],
                    fromAmount = Amount(-700L),
                    note = "Utilities",
                    datetime = Instant.fromEpochMilliseconds(2_000L),
                    status = TransactionStatus.CLEARED,
                ),
                Transaction(
                    fromAccountId = cash,
                    toAccountId = savings,
                    fromAmount = Amount(-300L),
                    toAmount = Amount(330L),
                    note = "Reserve",
                    datetime = Instant.fromEpochMilliseconds(2_000L),
                    status = TransactionStatus.CLEARED,
                ),
            ),
        )
        val originalSplits = transactionDao.getSplitsForTransaction(splitParent.id)
        val originalCatSplit = originalSplits.first { it.toAccountId == null }
        val originalTransferSplit = originalSplits.first { it.toAccountId != null }
        transactionAttributeDao.insertAll(
            TransactionAttribute(transactionId = originalCatSplit.id, attributeId = attrId, value = "UTIL-9"),
        )

        val cashAfterSplit = accountDao.getTotalAmountForAccount(cash)
        val savingsAfterSplit = accountDao.getTotalAmountForAccount(savings)

        val splitTemplateId = transactionRepository.saveAsTemplate(
            transactionId = originalTransferSplit.id,
            templateName = "Monthly Split",
            now = Instant.fromEpochMilliseconds(11_000L),
        )!!
        val splitTemplate = transactionDao.getTransaction(splitTemplateId)!!
        assertEquals(TransactionType.TEMPLATE, splitTemplate.type)
        assertEquals("Monthly Split", splitTemplate.templateName)
        assertTrue(splitTemplate.isSplitParent)
        assertEquals(TransactionStatus.UNRECONCILED, splitTemplate.status)

        val templateSplits = transactionDao.getSplitsForTransaction(splitTemplateId)
        assertEquals(2, templateSplits.size)
        assertTrue(templateSplits.all { it.type == TransactionType.TEMPLATE })
        assertTrue(templateSplits.all { it.parentId == splitTemplateId })
        assertTrue(templateSplits.all { it.status == TransactionStatus.UNRECONCILED })

        val templateCatSplit = templateSplits.first { it.toAccountId == null }
        val templateCatAttrs = transactionAttributeDao.getForTransactions(listOf(templateCatSplit.id))
        assertEquals(1, templateCatAttrs.size)
        assertEquals("UTIL-9", templateCatAttrs.single().value)

        val templateTransferSplit = templateSplits.first { it.toAccountId != null }
        assertEquals(savings.value, templateTransferSplit.toAccountId!!.value)
        assertEquals(Amount(330L), templateTransferSplit.toAmount)

        // Account balances & regular blotter remain completely unchanged after saving split template
        assertEquals(cashAfterSplit, accountDao.getTotalAmountForAccount(cash))
        assertEquals(savingsAfterSplit, accountDao.getTotalAmountForAccount(savings))
        assertEquals(2, blotterDao.getTransactionsForAccount(cash).size)

        // 3. Missing transaction returns null
        assertNull(transactionRepository.saveAsTemplate(TransactionId(999_999L), "Missing"))
    }

    @Test
    fun `create transaction from template observes templates and creates regular transactions with balances`() = runBlocking {
        val currencyIds = createCurrencies(
            currencyDao,
            listOf(Currency(title = "Euro", name = "EUR", symbol = "€")),
        )
        val accountIds = createAccounts(
            accountDao,
            mapOf("Cash" to "EUR", "Savings" to "EUR"),
            currencyIds,
        )
        val cash = accountIds["Cash"]!!
        val savings = accountIds["Savings"]!!
        val categoryIds = createDefaultCategories(categoryDao)
        val attrId = AttributeId(attributeDao.insertAll(Attribute(title = "Tag")).single())

        // 1. Non-zero split template (with split transfer & attribute)
        val splitTemplate = transactionDao.insertTransaction(
            transaction = Transaction(
                fromAccountId = cash,
                note = "Monthly bills",
                fromAmount = Amount(-1_000L),
                datetime = Instant.fromEpochMilliseconds(2_000L),
                type = TransactionType.TEMPLATE,
                templateName = "Bills",
            ),
            splits = listOf(
                Transaction(
                    fromAccountId = cash,
                    categoryId = categoryIds["A"],
                    fromAmount = Amount(-600L),
                    note = "Power",
                    datetime = Instant.fromEpochMilliseconds(2_000L),
                    type = TransactionType.TEMPLATE,
                ),
                Transaction(
                    fromAccountId = cash,
                    toAccountId = savings,
                    fromAmount = Amount(-400L),
                    toAmount = Amount(400L),
                    note = "Rainy day",
                    datetime = Instant.fromEpochMilliseconds(2_000L),
                    type = TransactionType.TEMPLATE,
                ),
            ),
        )
        val templateCatSplit = transactionDao.getSplitsForTransaction(splitTemplate.id)
            .first { it.toAccountId == null }
        transactionAttributeDao.insertAll(
            TransactionAttribute(transactionId = templateCatSplit.id, attributeId = attrId, value = "AUTO"),
        )

        // 2. Zero-amount template (should flag isZeroAmount = true)
        val zeroTemplate = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = cash,
                categoryId = categoryIds["A"],
                fromAmount = Amount.ZERO,
                datetime = Instant.fromEpochMilliseconds(3_000L),
                type = TransactionType.TEMPLATE,
                templateName = "Coffee",
            ),
        )

        // Templates do not affect balances and observeTemplates lists only parent templates newest-first
        assertEquals(Amount.ZERO, accountDao.getTotalAmountForAccount(cash))
        assertEquals(Amount.ZERO, accountDao.getTotalAmountForAccount(savings))
        val observedTemplates = blotterDao.observeTemplates().first()
        assertEquals(2, observedTemplates.size)
        assertEquals("Coffee", observedTemplates[0].transaction.templateName)
        assertEquals("Bills", observedTemplates[1].transaction.templateName)

        // Create regular transaction from split template
        val now1 = Instant.fromEpochMilliseconds(10_000L)
        val createdFromSplit = transactionRepository.createTransactionFromTemplate(splitTemplate.id, now = now1)!!
        assertFalse(createdFromSplit.isZeroAmount)
        val createdParent = transactionDao.getTransaction(createdFromSplit.transactionId)!!
        assertEquals(TransactionType.REGULAR, createdParent.type)
        assertNull(createdParent.templateName)
        assertTrue(createdParent.isSplitParent)
        assertEquals(Amount(-1_000L), createdParent.fromAmount)
        assertEquals(now1, createdParent.datetime)
        assertEquals(TransactionStatus.UNRECONCILED, createdParent.status)

        val createdSplits = transactionDao.getSplitsForTransaction(createdParent.id)
        assertEquals(2, createdSplits.size)
        assertTrue(createdSplits.all { it.type == TransactionType.REGULAR })
        val createdCatSplit = createdSplits.first { it.toAccountId == null }
        assertEquals("AUTO", transactionAttributeDao.getForTransactions(listOf(createdCatSplit.id)).single().value)

        // Balances updated for both accounts
        assertEquals(Amount(-1_000L), accountDao.getTotalAmountForAccount(cash))
        assertEquals(Amount(400L), accountDao.getTotalAmountForAccount(savings))

        // Create regular transaction from zero-amount template -> flagged isZeroAmount = true
        val now2 = Instant.fromEpochMilliseconds(11_000L)
        val createdFromZero = transactionRepository.createTransactionFromTemplate(zeroTemplate.id, now = now2)!!
        assertTrue(createdFromZero.isZeroAmount)
        val createdZeroTx = transactionDao.getTransaction(createdFromZero.transactionId)!!
        assertEquals(TransactionType.REGULAR, createdZeroTx.type)
        assertNull(createdZeroTx.templateName)
        assertEquals(Amount.ZERO, createdZeroTx.fromAmount)
        assertEquals(now2, createdZeroTx.datetime)

        // Original templates remain untouched
        assertEquals(2, blotterDao.observeTemplates().first().size)
        assertNull(transactionRepository.createTransactionFromTemplate(TransactionId(999_999L)))

        // Deleting a split template removes it and its splits without changing account balances or created transactions
        assertTrue(transactionRepository.deleteTransaction(splitTemplate.id))
        assertNull(transactionDao.getTransaction(splitTemplate.id))
        assertTrue(transactionDao.getSplitsForTransaction(splitTemplate.id).isEmpty())
        assertEquals(1, blotterDao.observeTemplates().first().size)
        assertEquals(Amount(-1_000L), accountDao.getTotalAmountForAccount(cash))
        assertEquals(Amount(400L), accountDao.getTotalAmountForAccount(savings))
        assertEquals(2, transactionDao.getSplitsForTransaction(createdParent.id).size)
    }

    @Test
    fun `save and duplicate preserves transfer-in split direction and balances`() = runBlocking {
        val currencyIds = createCurrencies(
            currencyDao,
            listOf(
                Currency(title = "Euro", name = "EUR", symbol = "€"),
                Currency(title = "US Dollar", name = "USD", symbol = "$"),
            ),
        )
        val accountIds = createAccounts(
            accountDao,
            mapOf("Cash" to "EUR", "Savings" to "USD"),
            currencyIds,
        )
        val cash = accountIds["Cash"]!!
        val savings = accountIds["Savings"]!!
        val categoryIds = createDefaultCategories(categoryDao)

        val t1 = Instant.fromEpochMilliseconds(2_000L)
        val parentId = transactionRepository.saveTransaction(
            dev.jmakovicka.fintozzi.data.repository.TransactionDraftForSave(
                fromAccountId = cash,
                fromAmount = Amount(1_500L),
                datetime = t1,
                splits = listOf(
                    dev.jmakovicka.fintozzi.data.repository.SplitDraftForSave(
                        categoryId = categoryIds["A"],
                        fromAmount = Amount(1_000L),
                        note = "Bonus",
                    ),
                    dev.jmakovicka.fintozzi.data.repository.SplitDraftForSave(
                        fromAccountId = savings,
                        toAccountId = cash,
                        fromAmount = Amount(-550L),
                        toAmount = Amount(500L),
                        note = "Transfer in from Savings",
                    ),
                ),
            ),
            now = t1,
        )

        assertEquals(Amount(1_500L), accountDao.getTotalAmountForAccount(cash))
        assertEquals(Amount(-550L), accountDao.getTotalAmountForAccount(savings))

        val originalSplits = transactionDao.getSplitsForTransaction(parentId)
        val originalTransferIn = originalSplits.single { it.toAccountId == cash }
        assertEquals(savings, originalTransferIn.fromAccountId)
        assertEquals(Amount(-550L), originalTransferIn.fromAmount)
        assertEquals(Amount(500L), originalTransferIn.toAmount)

        // Duplicate via the transfer-in child ID -> redirects to parent and preserves direction
        val t2 = Instant.fromEpochMilliseconds(5_000L)
        val dupParentId = transactionRepository.duplicateTransaction(originalTransferIn.id, now = t2)!!
        val dupSplits = transactionDao.getSplitsForTransaction(dupParentId)
        val dupTransferIn = dupSplits.single { it.toAccountId == cash }
        assertEquals(savings, dupTransferIn.fromAccountId)
        assertEquals(Amount(-550L), dupTransferIn.fromAmount)
        assertEquals(Amount(500L), dupTransferIn.toAmount)

        assertEquals(Amount(3_000L), accountDao.getTotalAmountForAccount(cash))
        assertEquals(Amount(-1_100L), accountDao.getTotalAmountForAccount(savings))
        assertEquals(Amount(3_000L), transactionDao.getAccountRunningBalance(cash, t2, dupParentId))
        assertEquals(Amount(-1_100L), transactionDao.getAccountRunningBalance(savings, t2, dupTransferIn.id))
    }

    @Test
    fun `find latest historical rate supports transfers foreign expenses decimals and ignores templates and zero`() = runBlocking {
        val currencyIds = createCurrencies(
            currencyDao,
            listOf(
                Currency(title = "US Dollar", name = "USD", symbol = "$", decimals = 2),
                Currency(title = "Euro", name = "EUR", symbol = "€", decimals = 2),
                Currency(title = "Japanese Yen", name = "JPY", symbol = "¥", decimals = 0),
            ),
        )
        val usd = currencyIds["USD"]!!
        val eur = currencyIds["EUR"]!!
        val jpy = currencyIds["JPY"]!!
        val accountIds = createAccounts(
            accountDao,
            mapOf("USD Acc" to "USD", "EUR Acc" to "EUR", "JPY Acc" to "JPY"),
            currencyIds,
        )
        val usdAcc = accountIds["USD Acc"]!!
        val eurAcc = accountIds["EUR Acc"]!!
        val jpyAcc = accountIds["JPY Acc"]!!
        val categoryIds = createDefaultCategories(categoryDao)

        // Initially no historical rate exists
        assertNull(transactionRepository.findLatestTransactionExchangeRate(usd, eur))

        // 1. Direct transfer USD -> EUR at t=1000: -100.00 USD -> +90.00 EUR (rate 0.90)
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = usdAcc,
                toAccountId = eurAcc,
                fromAmount = Amount(-10_000L),
                toAmount = Amount(9_000L),
                datetime = Instant.fromEpochMilliseconds(1_000L),
            ),
        )
        assertEquals(0.90, transactionRepository.findLatestTransactionExchangeRate(usd, eur)!!, 1e-6)
        // Reverse query EUR -> USD uses the same transfer inverted: 100 / 90
        assertEquals(100.0 / 90.0, transactionRepository.findLatestTransactionExchangeRate(eur, usd)!!, 1e-6)

        // 2. Newer foreign-currency expense on USD account in EUR at t=2000: -110.00 USD for -100.00 EUR (rate 100/110)
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = usdAcc,
                categoryId = categoryIds["A"],
                fromAmount = Amount(-11_000L),
                originalCurrencyId = eur,
                originalFromAmount = Amount(-10_000L),
                datetime = Instant.fromEpochMilliseconds(2_000L),
            ),
        )
        assertEquals(100.0 / 110.0, transactionRepository.findLatestTransactionExchangeRate(usd, eur)!!, 1e-6)
        assertEquals(1.10, transactionRepository.findLatestTransactionExchangeRate(eur, usd)!!, 1e-6)

        // 3. Even newer template and zero-amount regular tx must be ignored
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = usdAcc,
                toAccountId = eurAcc,
                fromAmount = Amount(-10_000L),
                toAmount = Amount(5_000L),
                datetime = Instant.fromEpochMilliseconds(5_000L),
                type = TransactionType.TEMPLATE,
                templateName = "Template Transfer",
            ),
        )
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = usdAcc,
                toAccountId = eurAcc,
                fromAmount = Amount.ZERO,
                toAmount = Amount(5_000L),
                datetime = Instant.fromEpochMilliseconds(6_000L),
            ),
        )
        assertEquals(100.0 / 110.0, transactionRepository.findLatestTransactionExchangeRate(usd, eur)!!, 1e-6)

        // 4. Different storage decimals (USD=2 decimals, JPY=0 decimals):
        // -100.00 USD (-10_000 minor) -> +15_000 JPY (15_000 minor) => 150.0 JPY per USD
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = usdAcc,
                toAccountId = jpyAcc,
                fromAmount = Amount(-10_000L),
                toAmount = Amount(15_000L),
                datetime = Instant.fromEpochMilliseconds(3_000L),
            ),
        )
        assertEquals(150.0, transactionRepository.findLatestTransactionExchangeRate(usd, jpy)!!, 1e-6)
        assertEquals(1.0 / 150.0, transactionRepository.findLatestTransactionExchangeRate(jpy, usd)!!, 1e-9)
    }

    @Test
    fun `find latest exchange rate respects preferred source and falls back when missing`() = runBlocking {
        val currencyIds = createCurrencies(
            currencyDao,
            listOf(
                Currency(title = "US Dollar", name = "USD", symbol = "$", decimals = 2, isDefault = true),
                Currency(title = "Euro", name = "EUR", symbol = "€", decimals = 2),
                Currency(title = "British Pound", name = "GBP", symbol = "£", decimals = 2),
            ),
        )
        val usd = currencyIds["USD"]!!
        val eur = currencyIds["EUR"]!!
        val gbp = currencyIds["GBP"]!!
        val accountIds = createAccounts(
            accountDao,
            mapOf("USD Acc" to "USD", "EUR Acc" to "EUR"),
            currencyIds,
        )
        val usdAcc = accountIds["USD Acc"]!!
        val eurAcc = accountIds["EUR Acc"]!!

        // Only a historical transaction exists for USD -> EUR (rate 0.92)
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = usdAcc,
                toAccountId = eurAcc,
                fromAmount = Amount(-10_000L),
                toAmount = Amount(9_200L),
                datetime = Instant.fromEpochMilliseconds(1_000L),
            ),
        )
        // Both sources return 0.92 (EXCHANGE_RATES falls back to historical transaction)
        assertEquals(
            0.92,
            transactionRepository.findLatestExchangeRate(usd, eur, ExchangeRateSource.HISTORICAL_TRANSACTIONS)!!,
            1e-6,
        )
        assertEquals(
            0.92,
            transactionRepository.findLatestExchangeRate(usd, eur, ExchangeRateSource.EXCHANGE_RATES)!!,
            1e-6,
        )

        // Add stored exchange rate USD -> EUR = 0.85 and USD -> GBP = 0.78 (no historical tx for GBP)
        exchangeRateDao.insertAll(
            CurrencyExchangeRate(
                fromCurrencyId = usd,
                toCurrencyId = eur,
                rateDate = LocalDate(2026, 4, 1),
                rate = 0.85,
            ),
            CurrencyExchangeRate(
                fromCurrencyId = usd,
                toCurrencyId = gbp,
                rateDate = LocalDate(2026, 4, 1),
                rate = 0.78,
            ),
        )

        // When both exist, each preference returns its own source
        assertEquals(
            0.85,
            transactionRepository.findLatestExchangeRate(usd, eur, ExchangeRateSource.EXCHANGE_RATES)!!,
            1e-6,
        )
        assertEquals(
            0.92,
            transactionRepository.findLatestExchangeRate(usd, eur, ExchangeRateSource.HISTORICAL_TRANSACTIONS)!!,
            1e-6,
        )

        // When only stored exchange rate exists, HISTORICAL_TRANSACTIONS falls back to stored rate
        assertEquals(
            0.78,
            transactionRepository.findLatestExchangeRate(usd, gbp, ExchangeRateSource.HISTORICAL_TRANSACTIONS)!!,
            1e-6,
        )
    }

    @Test
    fun `save transaction converts existing transaction to transfer and back with accurate balances`() = runBlocking {
        val currencyIds = createCurrencies(
            currencyDao,
            listOf(
                Currency(title = "US Dollar", name = "USD", symbol = "$", decimals = 2),
                Currency(title = "Euro", name = "EUR", symbol = "€", decimals = 2),
            ),
        )
        val usd = currencyIds["USD"]!!
        val eur = currencyIds["EUR"]!!
        val accountIds = createAccounts(
            accountDao,
            mapOf("Checking" to "USD", "Euro Card" to "EUR"),
            currencyIds,
        )
        val checking = accountIds["Checking"]!!
        val euroCard = accountIds["Euro Card"]!!
        val categoryIds = createDefaultCategories(categoryDao)
        val attrId = AttributeId(attributeDao.insertAll(Attribute(title = "Ref")).single())
        val tagId = TagId(tagDao.insert(Tag(title = "Travel")))

        val t1 = Instant.fromEpochMilliseconds(1_000L)
        val t2 = Instant.fromEpochMilliseconds(2_000L)

        // 1. Save a multi-currency expense transaction on Checking (-100 USD, original -90 EUR)
        val txId = transactionRepository.saveTransaction(
            dev.jmakovicka.fintozzi.data.repository.TransactionDraftForSave(
                fromAccountId = checking,
                categoryId = categoryIds["A"],
                tagIds = setOf(tagId),
                note = "ATM",
                fromAmount = Amount(-10_000L),
                originalCurrencyId = eur,
                originalFromAmount = Amount(-9_000L),
                datetime = t1,
                attributes = mapOf(attrId to "REF-1"),
            ),
            now = t1,
        )
        // Add a later transaction on Euro Card to verify running balances propagate on conversion
        val laterEurId = transactionRepository.saveTransaction(
            dev.jmakovicka.fintozzi.data.repository.TransactionDraftForSave(
                fromAccountId = euroCard,
                categoryId = categoryIds["A"],
                fromAmount = Amount(-1_000L),
                datetime = t2,
            ),
            now = t2,
        )
        assertEquals(Amount(-10_000L), accountDao.getTotalAmountForAccount(checking))
        assertEquals(Amount(-1_000L), accountDao.getTotalAmountForAccount(euroCard))
        assertEquals(Amount(-1_000L), transactionDao.getAccountRunningBalance(euroCard, t2, laterEurId))

        // 2. Convert the existing transaction in-place into a Transfer Checking (-100 USD) -> Euro Card (+90 EUR)
        val savedTransferId = transactionRepository.saveTransaction(
            dev.jmakovicka.fintozzi.data.repository.TransactionDraftForSave(
                existingId = txId,
                fromAccountId = checking,
                toAccountId = euroCard,
                categoryId = categoryIds["A"],
                tagIds = setOf(tagId),
                note = "ATM",
                fromAmount = Amount(-10_000L),
                toAmount = Amount(9_000L),
                datetime = t1,
                attributes = mapOf(attrId to "REF-1"),
            ),
            now = t2,
        )
        assertEquals(txId, savedTransferId)
        assertEquals(Amount(-10_000L), accountDao.getTotalAmountForAccount(checking))
        assertEquals(Amount(8_000L), accountDao.getTotalAmountForAccount(euroCard))
        assertEquals(Amount(8_000L), transactionDao.getAccountRunningBalance(euroCard, t2, laterEurId))

        val loadedTransfer = transactionRepository.loadTransactionForEdit(txId)!!
        assertEquals(euroCard.value, loadedTransfer.transaction.toAccountId?.value)
        assertEquals(Amount(9_000L), loadedTransfer.transaction.toAmount)
        assertNull(loadedTransfer.transaction.originalCurrencyId)
        assertEquals(setOf(tagId), loadedTransfer.tagIds)
        assertEquals(mapOf(attrId to "REF-1"), loadedTransfer.attributes)

        // 3. Convert the transfer back in-place into a destination-side income Transaction on Euro Card (+90 EUR, original +100 USD)
        transactionRepository.saveTransaction(
            dev.jmakovicka.fintozzi.data.repository.TransactionDraftForSave(
                existingId = txId,
                fromAccountId = euroCard,
                toAccountId = null,
                categoryId = categoryIds["A"],
                tagIds = setOf(tagId),
                note = "ATM",
                fromAmount = Amount(9_000L),
                toAmount = Amount.ZERO,
                originalCurrencyId = usd,
                originalFromAmount = Amount(10_000L),
                datetime = t1,
                attributes = mapOf(attrId to "REF-1"),
            ),
            now = t2,
        )
        assertEquals(Amount.ZERO, accountDao.getTotalAmountForAccount(checking))
        assertEquals(Amount(8_000L), accountDao.getTotalAmountForAccount(euroCard))
        assertEquals(Amount(8_000L), transactionDao.getAccountRunningBalance(euroCard, t2, laterEurId))
        assertEquals(Amount.ZERO, transactionDao.getAccountRunningBalance(checking, t2, laterEurId))
    }

    @Test
    fun `deleteTransaction insertTransaction and upsertTransactionWithSplits reject split children`() = runBlocking {
        val currencyIds = createCurrencies(
            currencyDao,
            listOf(Currency(name = "USD", title = "US Dollar", symbol = "$", isDefault = true)),
        )
        val accountIds = createAccounts(
            accountDao,
            mapOf("Checking" to "USD", "Savings" to "USD"),
            currencyIds,
        )
        val categoryIds = createDefaultCategories(categoryDao)
        val checking = accountIds["Checking"]!!
        val savings = accountIds["Savings"]!!
        val t1 = Instant.parse("2025-05-01T10:00:00Z")

        val splitParent = transactionDao.insertTransaction(
            Transaction(fromAccountId = checking, fromAmount = Amount(2_000L), datetime = t1),
            splits = listOf(
                Transaction(
                    fromAccountId = savings,
                    toAccountId = checking,
                    fromAmount = Amount(-3_000L),
                    toAmount = Amount(3_000L),
                    datetime = t1,
                ),
                Transaction(
                    fromAccountId = checking,
                    categoryId = categoryIds["A"],
                    fromAmount = Amount(-1_000L),
                    datetime = t1,
                ),
            ),
        )
        val transferInChild = transactionDao.getSplitsForTransaction(splitParent.id)
            .first { it.toAccountId == checking }

        assertTrue(runCatching { transactionDao.deleteTransaction(transferInChild) }.exceptionOrNull() is IllegalArgumentException)
        assertTrue(runCatching { transactionDao.insertTransaction(transferInChild.copy(id = TransactionId(0))) }.exceptionOrNull() is IllegalArgumentException)
        assertTrue(runCatching { transactionDao.upsertTransactionWithSplits(transferInChild) }.exceptionOrNull() is IllegalArgumentException)
        assertTrue(
            runCatching {
                transactionDao.upsertTransactionWithSplits(transferInChild.copy(parentId = null))
            }.exceptionOrNull() is IllegalArgumentException,
        )

        // Balances and split rows remain completely intact
        assertEquals(Amount(2_000L), accountDao.getTotalAmountForAccount(checking))
        assertEquals(Amount(-3_000L), accountDao.getTotalAmountForAccount(savings))
        assertEquals(2, transactionDao.getSplitsForTransaction(splitParent.id).size)
    }
}
