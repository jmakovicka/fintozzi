package dev.jmakovicka.fintozzi.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterCriteria
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterUtils
import dev.jmakovicka.fintozzi.data.blotter.BlotterSortOrder
import dev.jmakovicka.fintozzi.data.repository.BlotterRepository
import dev.jmakovicka.fintozzi.data.repository.BlotterTotalResult
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.BlotterDao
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
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Money
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.Tag
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.db.entities.TransactionTag
import dev.jmakovicka.fintozzi.di.AppModule
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import javax.inject.Inject
import kotlin.time.Instant

@RunWith(AndroidJUnit4::class)
@HiltAndroidTest
@UninstallModules(AppModule::class)
class BlotterQuickSearchTest {

    @get:Rule
    var hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var db: MainDatabase

    @Inject
    lateinit var blotterRepository: BlotterRepository

    @Inject
    lateinit var blotterDao: BlotterDao

    @Inject
    lateinit var currencyDao: CurrencyDao

    @Inject
    lateinit var accountDao: AccountDao

    @Inject
    lateinit var categoryDao: CategoryDao

    @Inject
    lateinit var payeeDao: PayeeDao

    @Inject
    lateinit var tagDao: TagDao

    @Inject
    lateinit var transactionTagDao: TransactionTagDao

    @Inject
    lateinit var transactionDao: TransactionDao

    private val t1 = Instant.fromEpochMilliseconds(1_700_000_000_000L)
    private val t2 = Instant.fromEpochMilliseconds(1_700_000_060_000L)
    private val t3 = Instant.fromEpochMilliseconds(1_700_000_120_000L)
    private val today = LocalDate(2023, 11, 14)

    @Before
    fun setup() {
        hiltRule.inject()
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun `quick search matches across fields splits filters and totals`() = runBlocking {
        val eur = Currency(name = "EUR", title = "Euro", symbol = "€", isDefault = true)
        val currencyId = CurrencyId(currencyDao.insert(eur))
        val storedEur = eur.copy(id = currencyId)

        val wallet = Account(title = "Wallet", creationDatetime = t1, currencyId = currencyId)
        val walletId = AccountId(accountDao.insert(wallet))
        val savings = Account(title = "Vacation Savings", creationDatetime = t1, currencyId = currencyId)
        val savingsId = AccountId(accountDao.insert(savings))
        val accountsMap = mapOf(
            walletId to wallet.copy(id = walletId),
            savingsId to savings.copy(id = savingsId),
        )
        val currenciesMap = mapOf(currencyId to storedEur)

        val catGroceries = CategoryId(categoryDao.insert(Category(title = "Groceries")))
        val catGarden = CategoryId(categoryDao.insert(Category(title = "Garden")))
        val payeeMarket = PayeeId(payeeDao.insert(Payee(title = "Fresh Market")))
        val payeeHardware = PayeeId(payeeDao.insert(Payee(title = "Superstore")))
        val tagHome = TagId(tagDao.insert(Tag(title = "Renovation")))
        val tagSpring = TagId(tagDao.insert(Tag(title = "Spring")))

        val txRegular = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = walletId,
                categoryId = catGroceries,
                payeeId = payeeMarket,
                note = "50% off organic apples",
                fromAmount = Amount(-2_500L),
                datetime = t1,
                status = TransactionStatus.CLEARED,
            ),
        )
        transactionTagDao.insertAll(TransactionTag(txRegular.id, tagHome))
        val txTransfer = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = walletId,
                toAccountId = savingsId,
                fromAmount = Amount(-10_000L),
                toAmount = Amount(10_000L),
                note = "Monthly reserve",
                datetime = t2,
                status = TransactionStatus.RECONCILED,
            ),
        )
        val txSplitParent = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = walletId,
                payeeId = payeeHardware,
                note = "Weekend errands",
                fromAmount = Amount(-4_000L),
                datetime = t3,
                status = TransactionStatus.UNRECONCILED,
            ),
            splits = listOf(
                Transaction(
                    fromAccountId = walletId,
                    categoryId = catGroceries,
                    note = "Snacks",
                    fromAmount = Amount(-1_200L),
                    datetime = t3,
                ),
                Transaction(
                    fromAccountId = walletId,
                    categoryId = catGarden,
                    note = "Potting soil",
                    fromAmount = Amount(-2_800L),
                    datetime = t3,
                ),
            ),
        )
        val grocerySplitChild = transactionDao.getSplitsForTransaction(txSplitParent.id)
            .first { it.categoryId == catGroceries }
        transactionTagDao.insertAll(TransactionTag(grocerySplitChild.id, tagSpring))

        suspend fun searchIds(
            query: String?,
            criteria: BlotterFilterCriteria = BlotterFilterCriteria.EMPTY,
            expandedCategories: Set<CategoryId> = criteria.categoryIds,
        ) = blotterRepository.getFilteredBlotterPage(
            criteria = criteria,
            expandedCategoryIds = expandedCategories,
            today = today,
            limit = 50,
            offset = 0,
            searchQuery = query,
        ).map { it.transaction.id }.also { pageIds ->
            val count = blotterRepository.getFilteredBlotterCount(
                criteria = criteria,
                expandedCategoryIds = expandedCategories,
                today = today,
                searchQuery = query,
            )
            assertEquals(pageIds.size, count)
        }

        // Matches payee (case-insensitive)
        assertEquals(listOf(txRegular.id), searchIds("fresh market"))

        // Matches category across both regular tx and split parent (via split child)
        assertEquals(listOf(txSplitParent.id, txRegular.id), searchIds("groceries"))

        // Matches split child note -> returns split parent in normal blotter
        assertEquals(listOf(txSplitParent.id), searchIds("potting soil"))

        // Matches tag title on regular transaction and split child
        assertEquals(listOf(txRegular.id), searchIds("renovation"))
        assertEquals(listOf(txSplitParent.id), searchIds("spring"))

        // Matches transfer destination account title
        assertEquals(listOf(txTransfer.id), searchIds("vacation savings"))

        // Matches multi-token query across fields in display order (category + payee)
        assertEquals(listOf(txRegular.id), searchIds("groceries market"))

        // Escapes SQLite LIKE wildcards ('50%')
        assertEquals(listOf(txRegular.id), searchIds("50%"))
        assertEquals(emptyList<Any>(), searchIds("50x"))

        // Combines with Account Blotter filter (locked to savingsId)
        val savingsCriteria = BlotterFilterCriteria(accountId = savingsId)
        assertEquals(listOf(txTransfer.id), searchIds("monthly", criteria = savingsCriteria))
        assertEquals(emptyList<Any>(), searchIds("fresh market", criteria = savingsCriteria))

        // Expanded split children inherit parent payee/note during quick search
        val categoryCriteria = BlotterFilterCriteria(categoryIds = setOf(catGroceries))
        assertEquals(
            listOf(grocerySplitChild.id),
            searchIds("superstore", criteria = categoryCriteria),
        )
        assertEquals(
            listOf(grocerySplitChild.id),
            searchIds("weekend errands", criteria = categoryCriteria),
        )

        // Totals match quick search results
        val groceriesTotal = blotterRepository.getFilteredBlotterTotal(
            criteria = BlotterFilterCriteria.EMPTY,
            expandedCategoryIds = emptySet(),
            accounts = accountsMap,
            currencies = currenciesMap,
            today = today,
            searchQuery = "groceries",
        )
        assertEquals(
            BlotterTotalResult.Value(Money(Amount(-3_700L), storedEur)),
            groceriesTotal,
        )
    }

    @Test
    fun `currency filter includes transactions matching original currency`() = runBlocking {
        val eur = Currency(name = "EUR", title = "Euro", symbol = "€", isDefault = true)
        val eurId = CurrencyId(currencyDao.insert(eur))
        val storedEur = eur.copy(id = eurId)

        val usd = Currency(name = "USD", title = "US Dollar", symbol = "$")
        val usdId = CurrencyId(currencyDao.insert(usd))
        val storedUsd = usd.copy(id = usdId)

        val eurCard = Account(title = "EUR Card", creationDatetime = t1, currencyId = eurId)
        val eurCardId = AccountId(accountDao.insert(eurCard))
        val usdWallet = Account(title = "USD Wallet", creationDatetime = t1, currencyId = usdId)
        val usdWalletId = AccountId(accountDao.insert(usdWallet))

        val accountsMap = mapOf(
            eurCardId to eurCard.copy(id = eurCardId),
            usdWalletId to usdWallet.copy(id = usdWalletId),
        )
        val currenciesMap = mapOf(
            eurId to storedEur,
            usdId to storedUsd,
        )

        val catTravel = CategoryId(categoryDao.insert(Category(title = "Travel")))

        // Pure EUR transaction on EUR card (excluded by USD filter)
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = eurCardId,
                categoryId = catTravel,
                fromAmount = Amount(-3_000L),
                datetime = t1,
            ),
        )
        // USD purchase charged to EUR card (should match USD filter via originalCurrencyId)
        val txUsdOnEurCard = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = eurCardId,
                categoryId = catTravel,
                fromAmount = Amount(-9_200L),
                originalCurrencyId = usdId,
                originalFromAmount = Amount(-10_000L),
                datetime = t2,
            ),
        )
        // Native USD transaction on USD wallet (should match USD filter via account currency)
        val txNativeUsd = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = usdWalletId,
                categoryId = catTravel,
                fromAmount = Amount(-2_500L),
                datetime = t3,
            ),
        )

        val usdFilter = BlotterFilterCriteria(currencyId = usdId)
        val pageIds = blotterRepository.getFilteredBlotterPage(
            criteria = usdFilter,
            expandedCategoryIds = emptySet(),
            today = today,
            limit = 50,
            offset = 0,
        ).map { it.transaction.id }
        val count = blotterRepository.getFilteredBlotterCount(
            criteria = usdFilter,
            expandedCategoryIds = emptySet(),
            today = today,
        )
        assertEquals(listOf(txNativeUsd.id, txUsdOnEurCard.id), pageIds)
        assertEquals(2, count)

        val total = blotterRepository.getFilteredBlotterTotal(
            criteria = usdFilter,
            expandedCategoryIds = emptySet(),
            accounts = accountsMap,
            currencies = currenciesMap,
            today = today,
        )
        assertEquals(
            BlotterTotalResult.Value(Money(Amount(-12_500L), storedUsd)),
            total,
        )

        val reportRowIds = blotterDao.getFilteredTransactionsForReport(
            periodStart = null,
            periodEndExclusive = null,
            accountId = null,
            currencyId = usdId,
            hasCategoryFilter = false,
            categoryIds = listOf(CategoryId(-1)),
            hasPayeeFilter = false,
            payeeIds = listOf(PayeeId(-1)),
            hasTagFilter = false,
            tagIds = listOf(TagId(-1)),
            notePattern = null,
            hasStatusFilter = false,
            statuses = BlotterRepository.SENTINEL_STATUSES,
        ).map { it.id }.toSet()
        assertEquals(setOf(txUsdOnEurCard.id, txNativeUsd.id), reportRowIds)
    }

    @Test
    fun `report and drill down exclude non-report accounts and count transfers into them`() = runBlocking {
        val usdId = CurrencyId(
            currencyDao.insert(
                Currency(
                    name = "USD",
                    title = "US Dollar",
                    symbol = "$",
                    isDefault = true,
                ),
            ),
        )
        val storedUsd = currencyDao.getById(usdId)!!
        val mainAccountId = AccountId(
            accountDao.insert(
                Account(
                    title = "Main Checking",
                    creationDatetime = Instant.fromEpochMilliseconds(1_000L),
                    currencyId = usdId,
                    isIncludeIntoTotals = true,
                    isIncludeIntoReports = true,
                ),
            ),
        )
        val savingsAccountId = AccountId(
            accountDao.insert(
                Account(
                    title = "Savings",
                    creationDatetime = Instant.fromEpochMilliseconds(1_000L),
                    currencyId = usdId,
                    isIncludeIntoTotals = true,
                    isIncludeIntoReports = true,
                ),
            ),
        )
        val envelopeAccountId = AccountId(
            accountDao.insert(
                Account(
                    title = "Vacation Envelope",
                    creationDatetime = Instant.fromEpochMilliseconds(1_000L),
                    currencyId = usdId,
                    isIncludeIntoTotals = true,
                    isIncludeIntoReports = false,
                ),
            ),
        )
        val reportsOnlyAccountId = AccountId(
            accountDao.insert(
                Account(
                    title = "Tracked Cashbox",
                    creationDatetime = Instant.fromEpochMilliseconds(1_000L),
                    currencyId = usdId,
                    isIncludeIntoTotals = false,
                    isIncludeIntoReports = true,
                ),
            ),
        )
        val catFood = CategoryId(
            categoryDao.insert(Category(title = "Food", type = CategoryType.EXPENSE)),
        )

        val t1 = Instant.fromEpochMilliseconds(1_740_000_000_000L)
        val t2 = Instant.fromEpochMilliseconds(1_740_000_010_000L)
        val t3 = Instant.fromEpochMilliseconds(1_740_000_020_000L)
        val t4 = Instant.fromEpochMilliseconds(1_740_000_030_000L)
        val t5 = Instant.fromEpochMilliseconds(1_740_000_040_000L)
        val t6 = Instant.fromEpochMilliseconds(1_740_000_050_000L)

        // Regular expense on main account -> included (-100)
        val txMainExpense = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = mainAccountId,
                categoryId = catFood,
                fromAmount = Amount(-10_000L),
                datetime = t1,
            ),
        )
        // Regular expense on envelope (excluded from reports) -> excluded
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = envelopeAccountId,
                categoryId = catFood,
                fromAmount = Amount(-4_000L),
                datetime = t2,
            ),
        )
        // Transfer from main account INTO envelope -> included as expense (-250)
        val txTransferIntoEnvelope = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = mainAccountId,
                toAccountId = envelopeAccountId,
                fromAmount = Amount(-25_000L),
                toAmount = Amount(25_000L),
                datetime = t3,
            ),
        )
        // Transfer FROM envelope back to main account -> excluded
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = envelopeAccountId,
                toAccountId = mainAccountId,
                fromAmount = Amount(-5_000L),
                toAmount = Amount(5_000L),
                datetime = t4,
            ),
        )
        // Normal transfer between two report-included accounts -> excluded
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = mainAccountId,
                toAccountId = savingsAccountId,
                fromAmount = Amount(-30_000L),
                toAmount = Amount(30_000L),
                datetime = t5,
            ),
        )
        // Regular expense on account excluded from totals but included in reports -> included (-60)
        val txReportsOnlyAccountExpense = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = reportsOnlyAccountId,
                categoryId = catFood,
                fromAmount = Amount(-6_000L),
                datetime = t6,
            ),
        )

        val reportRows = blotterDao.getFilteredTransactionsForReport(
            periodStart = null,
            periodEndExclusive = null,
            accountId = null,
            currencyId = null,
            hasCategoryFilter = false,
            categoryIds = listOf(CategoryId(-1)),
            hasPayeeFilter = false,
            payeeIds = listOf(PayeeId(-1)),
            hasTagFilter = false,
            tagIds = listOf(TagId(-1)),
            notePattern = null,
            hasStatusFilter = false,
            statuses = BlotterRepository.SENTINEL_STATUSES,
        )
        assertEquals(
            setOf(txMainExpense.id, txTransferIntoEnvelope.id, txReportsOnlyAccountExpense.id),
            reportRows.map { it.id }.toSet(),
        )

        val drillDownFilter = BlotterFilterCriteria(reportsOnly = true)
        val today = LocalDate(2025, 3, 1)
        val pageIds = blotterRepository.getFilteredBlotterPage(
            criteria = drillDownFilter,
            expandedCategoryIds = emptySet(),
            today = today,
            limit = 50,
            offset = 0,
        ).map { it.transaction.id }
        val count = blotterRepository.getFilteredBlotterCount(
            criteria = drillDownFilter,
            expandedCategoryIds = emptySet(),
            today = today,
        )
        assertEquals(
            listOf(txReportsOnlyAccountExpense.id, txTransferIntoEnvelope.id, txMainExpense.id),
            pageIds,
        )
        assertEquals(3, count)

        val accountsMap = accountDao.getAll().associateBy { it.id }
        val currenciesMap = mapOf(usdId to storedUsd)
        val total = blotterRepository.getFilteredBlotterTotal(
            criteria = drillDownFilter,
            expandedCategoryIds = emptySet(),
            accounts = accountsMap,
            currencies = currenciesMap,
            today = today,
        )
        assertEquals(
            BlotterTotalResult.Value(Money(Amount(-41_000L), storedUsd)),
            total,
        )
    }

    @Test
    fun `multi-select status filter matches selected statuses across blotter and reports`() = runBlocking {
        val usdId = CurrencyId(
            currencyDao.insert(
                Currency(name = "USD", title = "US Dollar", symbol = "$", isDefault = true),
            ),
        )
        val storedUsd = currencyDao.getAll().first { it.id == usdId }
        val ts1 = Instant.fromEpochMilliseconds(1_740_000_000_000L)
        val ts2 = Instant.fromEpochMilliseconds(1_740_000_010_000L)
        val ts3 = Instant.fromEpochMilliseconds(1_740_000_020_000L)
        val ts4 = Instant.fromEpochMilliseconds(1_740_000_030_000L)
        val accountId = AccountId(
            accountDao.insert(
                Account(title = "Checking", creationDatetime = ts1, currencyId = usdId),
            ),
        )

        val txUnreconciled = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountId,
                fromAmount = Amount(-1_000L),
                datetime = ts1,
                status = TransactionStatus.UNRECONCILED,
            ),
        )
        val txPending = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountId,
                fromAmount = Amount(-2_000L),
                datetime = ts2,
                status = TransactionStatus.PENDING,
            ),
        )
        val txCleared = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountId,
                fromAmount = Amount(-4_000L),
                datetime = ts3,
                status = TransactionStatus.CLEARED,
            ),
        )
        val txReconciled = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountId,
                fromAmount = Amount(-8_000L),
                datetime = ts4,
                status = TransactionStatus.RECONCILED,
            ),
        )

        val today = LocalDate(2025, 3, 1)
        val multiStatusCriteria = BlotterFilterCriteria(
            statuses = setOf(TransactionStatus.PENDING, TransactionStatus.CLEARED),
        )
        val pageIds = blotterRepository.getFilteredBlotterPage(
            criteria = multiStatusCriteria,
            expandedCategoryIds = emptySet(),
            today = today,
            limit = 50,
            offset = 0,
        ).map { it.transaction.id }
        val count = blotterRepository.getFilteredBlotterCount(
            criteria = multiStatusCriteria,
            expandedCategoryIds = emptySet(),
            today = today,
        )
        assertEquals(listOf(txCleared.id, txPending.id), pageIds)
        assertEquals(2, count)

        val accountsMap = accountDao.getAll().associateBy { it.id }
        val currenciesMap = mapOf(usdId to storedUsd)
        val total = blotterRepository.getFilteredBlotterTotal(
            criteria = multiStatusCriteria,
            expandedCategoryIds = emptySet(),
            accounts = accountsMap,
            currencies = currenciesMap,
            today = today,
        )
        assertEquals(
            BlotterTotalResult.Value(Money(Amount(-6_000L), storedUsd)),
            total,
        )

        val reportRowIds = blotterDao.getFilteredTransactionsForReport(
            periodStart = null,
            periodEndExclusive = null,
            accountId = null,
            currencyId = null,
            hasCategoryFilter = false,
            categoryIds = BlotterRepository.SENTINEL_CATEGORY_IDS,
            hasPayeeFilter = false,
            payeeIds = BlotterRepository.SENTINEL_PAYEE_IDS,
            hasTagFilter = false,
            tagIds = BlotterRepository.SENTINEL_TAG_IDS,
            notePattern = null,
            hasStatusFilter = true,
            statuses = listOf(TransactionStatus.UNRECONCILED, TransactionStatus.RECONCILED),
        ).map { it.id }.toSet()
        assertEquals(setOf(txUnreconciled.id, txReconciled.id), reportRowIds)
    }

    @Test
    fun `category filter supports include subcategories toggle and no category`() = runBlocking {
        val usdId = CurrencyId(
            currencyDao.insert(
                Currency(name = "USD", title = "US Dollar", symbol = "$", isDefault = true),
            ),
        )
        val storedUsd = currencyDao.getAll().first { it.id == usdId }
        val ts1 = Instant.fromEpochMilliseconds(1_740_000_000_000L)
        val ts2 = Instant.fromEpochMilliseconds(1_740_000_010_000L)
        val ts3 = Instant.fromEpochMilliseconds(1_740_000_020_000L)
        val ts4 = Instant.fromEpochMilliseconds(1_740_000_030_000L)
        val accountId = AccountId(
            accountDao.insert(
                Account(title = "Checking", creationDatetime = ts1, currencyId = usdId),
            ),
        )

        val foodId = CategoryId(
            categoryDao.insert(Category(title = "Food", type = CategoryType.EXPENSE)),
        )
        val groceriesId = CategoryId(
            categoryDao.insert(
                Category(title = "Groceries", parentId = foodId, type = CategoryType.EXPENSE),
            ),
        )
        val allCategories = categoryDao.getAll()

        val txFood = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountId,
                categoryId = foodId,
                fromAmount = Amount(-1_000L),
                datetime = ts1,
            ),
        )
        val txGroceries = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountId,
                categoryId = groceriesId,
                fromAmount = Amount(-2_000L),
                datetime = ts2,
            ),
        )
        val txUncategorized = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountId,
                categoryId = null,
                fromAmount = Amount(-4_000L),
                datetime = ts3,
            ),
        )
        val splitParent = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountId,
                categoryId = null,
                fromAmount = Amount(-9_000L),
                datetime = ts4,
            ),
            splits = listOf(
                Transaction(
                    fromAccountId = accountId,
                    categoryId = groceriesId,
                    fromAmount = Amount(-3_000L),
                    datetime = ts4,
                ),
                Transaction(
                    fromAccountId = accountId,
                    categoryId = null,
                    fromAmount = Amount(-6_000L),
                    datetime = ts4,
                ),
            ),
        )
        val splits = transactionDao.getSplitsForTransaction(splitParent.id)
        val splitCategorized = splits.first { it.categoryId == groceriesId }
        val splitUncategorized = splits.first { it.categoryId == null }

        val today = LocalDate(2025, 3, 1)
        val accountsMap = accountDao.getAll().associateBy { it.id }
        val currenciesMap = mapOf(usdId to storedUsd)

        // 1) Parent category with includeSubCategories = false -> direct Food only
        val exactFoodCriteria = BlotterFilterCriteria(
            categoryIds = setOf(foodId),
            includeSubCategories = false,
        )
        val exactFoodIds = BlotterFilterUtils.expandCategoryIds(
            selectedIds = exactFoodCriteria.categoryIds,
            allCategories = allCategories,
            includeSubCategories = exactFoodCriteria.includeSubCategories,
        )
        assertEquals(
            listOf(txFood.id),
            blotterRepository.getFilteredBlotterPage(
                criteria = exactFoodCriteria,
                expandedCategoryIds = exactFoodIds,
                today = today,
                limit = 50,
                offset = 0,
            ).map { it.transaction.id },
        )
        assertEquals(
            BlotterTotalResult.Value(Money(Amount(-1_000L), storedUsd)),
            blotterRepository.getFilteredBlotterTotal(
                criteria = exactFoodCriteria,
                expandedCategoryIds = exactFoodIds,
                accounts = accountsMap,
                currencies = currenciesMap,
                today = today,
            ),
        )

        // 2) Parent category with includeSubCategories = true -> Food + Groceries + Groceries split child
        val subtreeFoodCriteria = BlotterFilterCriteria(
            categoryIds = setOf(foodId),
            includeSubCategories = true,
        )
        val subtreeFoodIds = BlotterFilterUtils.expandCategoryIds(
            selectedIds = subtreeFoodCriteria.categoryIds,
            allCategories = allCategories,
            includeSubCategories = subtreeFoodCriteria.includeSubCategories,
        )
        assertEquals(
            setOf(txFood.id, txGroceries.id, splitCategorized.id),
            blotterRepository.getFilteredBlotterPage(
                criteria = subtreeFoodCriteria,
                expandedCategoryIds = subtreeFoodIds,
                today = today,
                limit = 50,
                offset = 0,
            ).map { it.transaction.id }.toSet(),
        )

        // 3) No category only -> uncategorized regular tx + uncategorized split child (never split parent)
        val noCategoryCriteria = BlotterFilterCriteria(includeNoCategory = true)
        assertEquals(
            setOf(txUncategorized.id, splitUncategorized.id),
            blotterRepository.getFilteredBlotterPage(
                criteria = noCategoryCriteria,
                expandedCategoryIds = emptySet(),
                today = today,
                limit = 50,
                offset = 0,
            ).map { it.transaction.id }.toSet(),
        )
        assertEquals(
            2,
            blotterRepository.getFilteredBlotterCount(
                criteria = noCategoryCriteria,
                expandedCategoryIds = emptySet(),
                today = today,
            ),
        )
        assertEquals(
            BlotterTotalResult.Value(Money(Amount(-10_000L), storedUsd)),
            blotterRepository.getFilteredBlotterTotal(
                criteria = noCategoryCriteria,
                expandedCategoryIds = emptySet(),
                accounts = accountsMap,
                currencies = currenciesMap,
                today = today,
            ),
        )

        // 4) Food (exact, no subcategories) + No category -> Food + uncategorized regular + uncategorized split child
        val unionCriteria = BlotterFilterCriteria(
            categoryIds = setOf(foodId),
            includeSubCategories = false,
            includeNoCategory = true,
        )
        val unionIds = BlotterFilterUtils.expandCategoryIds(
            selectedIds = unionCriteria.categoryIds,
            allCategories = allCategories,
            includeSubCategories = unionCriteria.includeSubCategories,
        )
        assertEquals(
            setOf(txFood.id, txUncategorized.id, splitUncategorized.id),
            blotterRepository.getFilteredBlotterPage(
                criteria = unionCriteria,
                expandedCategoryIds = unionIds,
                today = today,
                limit = 50,
                offset = 0,
            ).map { it.transaction.id }.toSet(),
        )
        assertEquals(
            BlotterTotalResult.Value(Money(Amount(-11_000L), storedUsd)),
            blotterRepository.getFilteredBlotterTotal(
                criteria = unionCriteria,
                expandedCategoryIds = unionIds,
                accounts = accountsMap,
                currencies = currenciesMap,
                today = today,
            ),
        )

        val reportRowIds = blotterDao.getFilteredTransactionsForReport(
            periodStart = null,
            periodEndExclusive = null,
            accountId = null,
            currencyId = null,
            hasCategoryFilter = true,
            categoryIds = unionIds.toList(),
            hasPayeeFilter = false,
            payeeIds = BlotterRepository.SENTINEL_PAYEE_IDS,
            hasTagFilter = false,
            tagIds = BlotterRepository.SENTINEL_TAG_IDS,
            notePattern = null,
            hasStatusFilter = false,
            statuses = BlotterRepository.SENTINEL_STATUSES,
            includeNoCategory = true,
        ).map { it.id }.toSet()
        assertEquals(setOf(txFood.id, txUncategorized.id, splitUncategorized.id), reportRowIds)
    }

    @Test
    fun `payee filter supports no payee and union with selected payees`() = runBlocking {
        val usdId = CurrencyId(
            currencyDao.insert(
                Currency(name = "USD", title = "US Dollar", symbol = "$", isDefault = true),
            ),
        )
        val storedUsd = currencyDao.getAll().first { it.id == usdId }
        val ts1 = Instant.fromEpochMilliseconds(1_740_100_000_000L)
        val ts2 = Instant.fromEpochMilliseconds(1_740_100_010_000L)
        val ts3 = Instant.fromEpochMilliseconds(1_740_100_020_000L)
        val ts4 = Instant.fromEpochMilliseconds(1_740_100_030_000L)
        val ts5 = Instant.fromEpochMilliseconds(1_740_100_040_000L)
        val accountId = AccountId(
            accountDao.insert(
                Account(title = "Checking", creationDatetime = ts1, currencyId = usdId),
            ),
        )
        val foodId = CategoryId(
            categoryDao.insert(Category(title = "Food", type = CategoryType.EXPENSE)),
        )
        val marketId = PayeeId(payeeDao.insert(Payee(title = "Market")))
        val cafeId = PayeeId(payeeDao.insert(Payee(title = "Cafe")))

        val txMarket = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountId,
                categoryId = foodId,
                payeeId = marketId,
                fromAmount = Amount(-1_000L),
                datetime = ts1,
            ),
        )
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountId,
                categoryId = foodId,
                payeeId = cafeId,
                fromAmount = Amount(-2_000L),
                datetime = ts2,
            ),
        )
        val txNoPayee = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountId,
                categoryId = foodId,
                payeeId = null,
                fromAmount = Amount(-4_000L),
                datetime = ts3,
            ),
        )
        val splitWithPayee = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountId,
                payeeId = marketId,
                fromAmount = Amount(-5_000L),
                datetime = ts4,
            ),
            splits = listOf(
                Transaction(
                    fromAccountId = accountId,
                    categoryId = foodId,
                    fromAmount = Amount(-5_000L),
                    datetime = ts4,
                ),
            ),
        )
        val splitNoPayee = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountId,
                payeeId = null,
                fromAmount = Amount(-8_000L),
                datetime = ts5,
            ),
            splits = listOf(
                Transaction(
                    fromAccountId = accountId,
                    categoryId = foodId,
                    fromAmount = Amount(-8_000L),
                    datetime = ts5,
                ),
            ),
        )
        val splitNoPayeeChild = transactionDao.getSplitsForTransaction(splitNoPayee.id).single()

        val today = LocalDate(2025, 3, 1)
        val accountsMap = accountDao.getAll().associateBy { it.id }
        val currenciesMap = mapOf(usdId to storedUsd)

        // 1) No payee only -> regular tx without payee + split parent without payee
        val noPayeeCriteria = BlotterFilterCriteria(includeNoPayee = true)
        assertEquals(
            setOf(txNoPayee.id, splitNoPayee.id),
            blotterRepository.getFilteredBlotterPage(
                criteria = noPayeeCriteria,
                expandedCategoryIds = emptySet(),
                today = today,
                limit = 50,
                offset = 0,
            ).map { it.transaction.id }.toSet(),
        )
        assertEquals(
            2,
            blotterRepository.getFilteredBlotterCount(
                criteria = noPayeeCriteria,
                expandedCategoryIds = emptySet(),
                today = today,
            ),
        )
        assertEquals(
            BlotterTotalResult.Value(Money(Amount(-12_000L), storedUsd)),
            blotterRepository.getFilteredBlotterTotal(
                criteria = noPayeeCriteria,
                expandedCategoryIds = emptySet(),
                accounts = accountsMap,
                currencies = currenciesMap,
                today = today,
            ),
        )

        // 2) No payee combined with category filter (expands splits) -> excludes split child whose parent has a payee
        val noPayeeWithCategory = BlotterFilterCriteria(
            categoryIds = setOf(foodId),
            includeNoPayee = true,
        )
        assertEquals(
            setOf(txNoPayee.id, splitNoPayeeChild.id),
            blotterRepository.getFilteredBlotterPage(
                criteria = noPayeeWithCategory,
                expandedCategoryIds = setOf(foodId),
                today = today,
                limit = 50,
                offset = 0,
            ).map { it.transaction.id }.toSet(),
        )

        // 3) Union of selected payee (Market) + No payee -> excludes Cafe
        val unionCriteria = BlotterFilterCriteria(
            payeeIds = setOf(marketId),
            includeNoPayee = true,
        )
        assertEquals(
            setOf(txMarket.id, txNoPayee.id, splitWithPayee.id, splitNoPayee.id),
            blotterRepository.getFilteredBlotterPage(
                criteria = unionCriteria,
                expandedCategoryIds = emptySet(),
                today = today,
                limit = 50,
                offset = 0,
            ).map { it.transaction.id }.toSet(),
        )
        assertEquals(
            BlotterTotalResult.Value(Money(Amount(-18_000L), storedUsd)),
            blotterRepository.getFilteredBlotterTotal(
                criteria = unionCriteria,
                expandedCategoryIds = emptySet(),
                accounts = accountsMap,
                currencies = currenciesMap,
                today = today,
            ),
        )

        // 4) Report query with No payee only -> regular tx without payee + split child without parent payee
        val reportRowIds = blotterDao.getFilteredTransactionsForReport(
            periodStart = null,
            periodEndExclusive = null,
            accountId = null,
            currencyId = null,
            hasCategoryFilter = false,
            categoryIds = BlotterRepository.SENTINEL_CATEGORY_IDS,
            hasPayeeFilter = false,
            payeeIds = BlotterRepository.SENTINEL_PAYEE_IDS,
            hasTagFilter = false,
            tagIds = BlotterRepository.SENTINEL_TAG_IDS,
            notePattern = null,
            hasStatusFilter = false,
            statuses = BlotterRepository.SENTINEL_STATUSES,
            includeNoPayee = true,
        ).map { it.id }.toSet()
        assertEquals(setOf(txNoPayee.id, splitNoPayeeChild.id), reportRowIds)
    }

    @Test
    fun `quick search matches amounts ranges currencies splits and text together`() = runBlocking {
        val eurId = CurrencyId(
            currencyDao.insert(
                Currency(name = "EUR", title = "Euro", symbol = "€", decimals = 2, isDefault = true),
            ),
        )
        val usdId = CurrencyId(
            currencyDao.insert(
                Currency(name = "USD", title = "US Dollar", symbol = "$", decimals = 2),
            ),
        )
        val jpyId = CurrencyId(
            currencyDao.insert(
                Currency(name = "JPY", title = "Japanese Yen", symbol = "¥", decimals = 0),
            ),
        )
        val kwdId = CurrencyId(
            currencyDao.insert(
                Currency(name = "KWD", title = "Kuwaiti Dinar", symbol = "KD", decimals = 3),
            ),
        )
        val storedEur = currencyDao.getAll().first { it.id == eurId }
        val storedJpy = currencyDao.getAll().first { it.id == jpyId }
        val storedKwd = currencyDao.getAll().first { it.id == kwdId }
        val currenciesMap = currencyDao.getAll().associateBy { it.id }

        val ts1 = Instant.fromEpochMilliseconds(1_740_200_000_000L)
        val ts2 = Instant.fromEpochMilliseconds(1_740_200_010_000L)
        val ts3 = Instant.fromEpochMilliseconds(1_740_200_020_000L)
        val ts4 = Instant.fromEpochMilliseconds(1_740_200_030_000L)
        val ts5 = Instant.fromEpochMilliseconds(1_740_200_040_000L)
        val ts6 = Instant.fromEpochMilliseconds(1_740_200_050_000L)
        val ts7 = Instant.fromEpochMilliseconds(1_740_200_060_000L)
        val ts8 = Instant.fromEpochMilliseconds(1_740_200_070_000L)
        val ts9 = Instant.fromEpochMilliseconds(1_740_200_080_000L)

        val eurAccountId = AccountId(
            accountDao.insert(Account(title = "EUR Checking", creationDatetime = ts1, currencyId = eurId)),
        )
        val usdAccountId = AccountId(
            accountDao.insert(Account(title = "USD Wallet", creationDatetime = ts1, currencyId = usdId)),
        )
        val jpyAccountId = AccountId(
            accountDao.insert(Account(title = "JPY Cash", creationDatetime = ts1, currencyId = jpyId)),
        )
        val kwdAccountId = AccountId(
            accountDao.insert(Account(title = "KWD Cash", creationDatetime = ts1, currencyId = kwdId)),
        )
        val accountsMap = accountDao.getAll().associateBy { it.id }

        val catGroceries = CategoryId(categoryDao.insert(Category(title = "Groceries")))
        val catGarden = CategoryId(categoryDao.insert(Category(title = "Garden")))

        // -50.00 EUR expense
        val txExpense50 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = eurAccountId,
                categoryId = catGroceries,
                fromAmount = Amount(-5_000L),
                note = "Weekly groceries",
                datetime = ts1,
            ),
        )
        // +50.00 EUR income
        val txIncome50 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = eurAccountId,
                fromAmount = Amount(5_000L),
                note = "Refund",
                datetime = ts2,
            ),
        )
        // -12.50 EUR with "50" in note (verifies OR with text search!)
        val txNote50 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = eurAccountId,
                fromAmount = Amount(-1_250L),
                note = "Room 50 coffee",
                datetime = ts3,
            ),
        )
        // 0.00 EUR placeholder transaction (excluded by <20, matched by 0)
        val txZero = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = eurAccountId,
                fromAmount = Amount.ZERO,
                note = "Zero check",
                datetime = ts4,
            ),
        )
        // Foreign original currency: -80.00 EUR, original -88.50 USD
        val txOriginalUsd = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = eurAccountId,
                fromAmount = Amount(-8_000L),
                originalCurrencyId = usdId,
                originalFromAmount = Amount(-8_850L),
                note = "Online order",
                datetime = ts5,
            ),
        )
        // Cross-currency transfer: -100.00 EUR -> +115.25 USD
        val txCrossTransfer = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = eurAccountId,
                toAccountId = usdAccountId,
                fromAmount = Amount(-10_000L),
                toAmount = Amount(11_525L),
                note = "FX transfer",
                datetime = ts6,
            ),
        )
        // Split parent: -40.00 EUR (-12.00 Groceries + -28.00 Garden)
        val txSplitParent = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = eurAccountId,
                fromAmount = Amount(-4_000L),
                note = "Weekend shopping",
                datetime = ts7,
            ),
            splits = listOf(
                Transaction(
                    fromAccountId = eurAccountId,
                    categoryId = catGroceries,
                    fromAmount = Amount(-1_200L),
                    datetime = ts7,
                ),
                Transaction(
                    fromAccountId = eurAccountId,
                    categoryId = catGarden,
                    fromAmount = Amount(-2_800L),
                    datetime = ts7,
                ),
            ),
        )
        val grocerySplitChild = transactionDao.getSplitsForTransaction(txSplitParent.id)
            .first { it.categoryId == catGroceries }

        // 0-decimal JPY transaction: -1,500 JPY (stored as -1500)
        val txJpy1500 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = jpyAccountId,
                fromAmount = Amount(-1_500L),
                note = "Ramen",
                datetime = ts8,
            ),
        )
        // 3-decimal KWD transaction: -1.235 KD (stored as -1235)
        val txKwd = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = kwdAccountId,
                fromAmount = Amount(-1_235L),
                note = "Tea",
                datetime = ts9,
            ),
        )

        val today = LocalDate(2025, 3, 1)
        val eurOnly = BlotterFilterCriteria(accountId = eurAccountId)

        suspend fun searchIds(
            query: String,
            criteria: BlotterFilterCriteria = BlotterFilterCriteria.EMPTY,
        ): Set<dev.jmakovicka.fintozzi.db.entities.TransactionId> {
            val pageIds = blotterRepository.getFilteredBlotterPage(
                criteria = criteria,
                expandedCategoryIds = criteria.categoryIds,
                today = today,
                limit = 50,
                offset = 0,
                searchQuery = query,
            ).map { it.transaction.id }
            val count = blotterRepository.getFilteredBlotterCount(
                criteria = criteria,
                expandedCategoryIds = criteria.categoryIds,
                today = today,
                searchQuery = query,
            )
            assertEquals(pageIds.size, count)
            return pageIds.toSet()
        }

        // Exact amount OR text: "50" matches -50.00, +50.00, and note "Room 50 coffee"
        assertEquals(setOf(txExpense50.id, txIncome50.id, txNote50.id), searchIds("50", eurOnly))
        // "50.00" / "50,00" matches exact ±50.00 without matching "Room 50"
        assertEquals(setOf(txExpense50.id, txIncome50.id), searchIds("50.00", eurOnly))
        assertEquals(setOf(txExpense50.id, txIncome50.id), searchIds("50,00", eurOnly))

        // Exact zero matches 0.00 (and not unused toAmount/originalFromAmount columns);
        // "0" also matches "Room 50 coffee" via text search, while <15 excludes 0.00.
        assertEquals(setOf(txZero.id), searchIds("0.00", eurOnly))
        assertEquals(setOf(txZero.id, txNote50.id), searchIds("0", eurOnly))
        assertEquals(setOf(txNote50.id, txSplitParent.id), searchIds("<15", eurOnly))
        assertEquals(setOf(txNote50.id, txSplitParent.id, txKwd.id), searchIds("<15"))

        // Greater than / range
        assertEquals(setOf(txOriginalUsd.id, txCrossTransfer.id), searchIds(">75", eurOnly))
        assertEquals(
            setOf(txExpense50.id, txIncome50.id, txSplitParent.id),
            searchIds("30~60", eurOnly),
        )
        assertEquals(
            setOf(txExpense50.id, txIncome50.id, txSplitParent.id),
            searchIds("60~30", eurOnly),
        )

        // Original currency amount & cross-currency transfer toAmount
        assertEquals(setOf(txOriginalUsd.id), searchIds("88.50"))
        assertEquals(setOf(txCrossTransfer.id), searchIds("115.25"))

        // Multi-decimal currency scaling: JPY 1500 matches "1500" and NOT "15"; KWD matches "1.235"
        assertEquals(setOf(txJpy1500.id), searchIds("1500"))
        assertEquals(emptySet<Any>(), searchIds("15", BlotterFilterCriteria(accountId = jpyAccountId)))
        assertEquals(
            BlotterTotalResult.Value(Money(Amount(-1_500L), storedJpy)),
            blotterRepository.getFilteredBlotterTotal(
                criteria = BlotterFilterCriteria(accountId = jpyAccountId),
                expandedCategoryIds = emptySet(),
                accounts = accountsMap,
                currencies = currenciesMap,
                today = today,
                searchQuery = "1500",
            ),
        )
        assertEquals(setOf(txKwd.id), searchIds("1.235"))
        assertEquals(
            BlotterTotalResult.Value(Money(Amount(-1_235L), storedKwd)),
            blotterRepository.getFilteredBlotterTotal(
                criteria = BlotterFilterCriteria(accountId = kwdAccountId),
                expandedCategoryIds = emptySet(),
                accounts = accountsMap,
                currencies = currenciesMap,
                today = today,
                searchQuery = "1.235",
            ),
        )

        // Split parent total ("40") matches split parent AND sums both split children (-40.00)
        assertEquals(setOf(txSplitParent.id), searchIds("40", eurOnly))
        assertEquals(
            BlotterTotalResult.Value(Money(Amount(-4_000L), storedEur)),
            blotterRepository.getFilteredBlotterTotal(
                criteria = eurOnly,
                expandedCategoryIds = emptySet(),
                accounts = accountsMap,
                currencies = currenciesMap,
                today = today,
                searchQuery = "40",
            ),
        )

        // Split child amount ("12") finds split parent in normal blotter and sums matching child (-12.00)
        assertEquals(setOf(txSplitParent.id), searchIds("12", eurOnly))
        assertEquals(
            BlotterTotalResult.Value(Money(Amount(-1_200L), storedEur)),
            blotterRepository.getFilteredBlotterTotal(
                criteria = eurOnly,
                expandedCategoryIds = emptySet(),
                accounts = accountsMap,
                currencies = currenciesMap,
                today = today,
                searchQuery = "12",
            ),
        )

        // Expanded split children (category filter) match only their own amount, not parent total
        val groceriesFilter = BlotterFilterCriteria(
            accountId = eurAccountId,
            categoryIds = setOf(catGroceries),
        )
        assertEquals(setOf(grocerySplitChild.id), searchIds("12", groceriesFilter))
        assertEquals(setOf(txExpense50.id), searchIds(">30", groceriesFilter))
    }

    @Test
    fun `quick search matches payee aliases`() = runBlocking {
        val usdId = CurrencyId(
            currencyDao.insert(
                Currency(name = "USD", title = "US Dollar", symbol = "$", isDefault = true),
            ),
        )
        val ts = Instant.fromEpochMilliseconds(1_740_200_000_000L)
        val accountId = AccountId(
            accountDao.insert(Account(title = "Checking", creationDatetime = ts, currencyId = usdId)),
        )
        val payeeId = PayeeId(
            payeeDao.insert(Payee(title = "Supermarket", aliases = "AHOLD CR\nALBERT HYPERMARKET")),
        )
        val tx = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountId,
                payeeId = payeeId,
                fromAmount = Amount(-2_500L),
                datetime = ts,
            ),
        )

        val today = LocalDate(2025, 3, 1)
        val byAlias = blotterRepository.getFilteredBlotterPage(
            criteria = BlotterFilterCriteria.EMPTY,
            expandedCategoryIds = emptySet(),
            today = today,
            limit = 50,
            offset = 0,
            searchQuery = "ahold",
        )
        assertEquals(listOf(tx.id), byAlias.map { it.transaction.id })
    }

    @Test
    fun `future transaction count matches index of first on or before today row`() = runBlocking {
        val tz = TimeZone.UTC
        val refToday = LocalDate(2025, 6, 15)
        val endOfTodayExclusive = refToday.plus(1, DateTimeUnit.DAY).atStartOfDayIn(tz)
        val dayMillis = 86_400_000L

        val eurId = CurrencyId(
            currencyDao.insert(
                Currency(name = "EUR", title = "Euro", symbol = "€", isDefault = true),
            ),
        )
        val checkingId = AccountId(
            accountDao.insert(
                Account(title = "Checking", creationDatetime = t1, currencyId = eurId),
            ),
        )
        val savingsId = AccountId(
            accountDao.insert(
                Account(title = "Savings", creationDatetime = t1, currencyId = eurId),
            ),
        )
        val billsId = CategoryId(
            categoryDao.insert(Category(title = "Bills", type = CategoryType.EXPENSE)),
        )
        val foodId = CategoryId(
            categoryDao.insert(Category(title = "Food", type = CategoryType.EXPENSE)),
        )

        val futureNextWeek = Instant.fromEpochMilliseconds(endOfTodayExclusive.toEpochMilliseconds() + 5 * dayMillis)
        val futureTomorrowMidnight = endOfTodayExclusive // exactly start of tomorrow -> future
        val todayLate = Instant.fromEpochMilliseconds(endOfTodayExclusive.toEpochMilliseconds() - 60_000L)
        val todayMorning = Instant.fromEpochMilliseconds(endOfTodayExclusive.toEpochMilliseconds() - 12 * 3_600_000L)
        val pastYesterday = Instant.fromEpochMilliseconds(endOfTodayExclusive.toEpochMilliseconds() - 2 * dayMillis)

        val txFuture1 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = checkingId,
                categoryId = billsId,
                fromAmount = Amount(-5_000L),
                note = "Upcoming electric bill",
                datetime = futureNextWeek,
            ),
        )
        val txFutureSplit = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = checkingId,
                fromAmount = Amount(-3_000L),
                note = "Planned split order",
                datetime = futureTomorrowMidnight,
            ),
            splits = listOf(
                Transaction(
                    fromAccountId = checkingId,
                    categoryId = billsId,
                    fromAmount = Amount(-2_000L),
                    datetime = futureTomorrowMidnight,
                ),
                Transaction(
                    fromAccountId = checkingId,
                    categoryId = foodId,
                    fromAmount = Amount(-1_000L),
                    datetime = futureTomorrowMidnight,
                ),
            ),
        )
        val txTodayLate = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = checkingId,
                categoryId = foodId,
                fromAmount = Amount(-1_200L),
                note = "Dinner today",
                datetime = todayLate,
            ),
        )
        val txTodaySavings = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = savingsId,
                categoryId = billsId,
                fromAmount = Amount(-900L),
                note = "Savings transfer fee",
                datetime = todayMorning,
            ),
        )
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = checkingId,
                categoryId = foodId,
                fromAmount = Amount(-800L),
                note = "Yesterday lunch",
                datetime = pastYesterday,
            ),
        )

        // 1) Unfiltered blotter: 2 future rows (txFuture1, txFutureSplit parent), index 2 is txTodayLate
        val allPage = blotterRepository.getFilteredBlotterPage(
            criteria = BlotterFilterCriteria.EMPTY,
            expandedCategoryIds = emptySet(),
            today = refToday,
            limit = 50,
            offset = 0,
        )
        val allFutureCount = blotterRepository.getFilteredBlotterCount(
            criteria = BlotterFilterCriteria.EMPTY,
            expandedCategoryIds = emptySet(),
            today = refToday,
            minDatetimeInclusive = endOfTodayExclusive,
        )
        assertEquals(2, allFutureCount)
        assertEquals(txFuture1.id, allPage[0].transaction.id)
        assertEquals(txFutureSplit.id, allPage[1].transaction.id)
        assertEquals(txTodayLate.id, allPage[allFutureCount].transaction.id)

        // 2) Account with no future transactions (Savings) -> 0
        assertEquals(
            0,
            blotterRepository.getFilteredBlotterCount(
                criteria = BlotterFilterCriteria(accountId = savingsId),
                expandedCategoryIds = emptySet(),
                today = refToday,
                minDatetimeInclusive = endOfTodayExclusive,
            ),
        )

        // 3) Category filter expands splits: Bills has 2 future rows (txFuture1 + Bills split child) and 1 today row (txTodaySavings)
        val billsCriteria = BlotterFilterCriteria(categoryIds = setOf(billsId))
        val billsPage = blotterRepository.getFilteredBlotterPage(
            criteria = billsCriteria,
            expandedCategoryIds = setOf(billsId),
            today = refToday,
            limit = 50,
            offset = 0,
        )
        val billsFutureCount = blotterRepository.getFilteredBlotterCount(
            criteria = billsCriteria,
            expandedCategoryIds = setOf(billsId),
            today = refToday,
            minDatetimeInclusive = endOfTodayExclusive,
        )
        assertEquals(2, billsFutureCount)
        assertEquals(txTodaySavings.id, billsPage[billsFutureCount].transaction.id)

        // 4) Quick search matching only a future transaction -> futureCount equals total matching count
        val searchCount = blotterRepository.getFilteredBlotterCount(
            criteria = BlotterFilterCriteria.EMPTY,
            expandedCategoryIds = emptySet(),
            today = refToday,
            searchQuery = "electric",
            minDatetimeInclusive = endOfTodayExclusive,
        )
        val searchTotal = blotterRepository.getFilteredBlotterCount(
            criteria = BlotterFilterCriteria.EMPTY,
            expandedCategoryIds = emptySet(),
            today = refToday,
            searchQuery = "electric",
        )
        assertEquals(1, searchTotal)
        assertEquals(1, searchCount)

        // 5) Ascending sort order (Older-to-Newer) reverses chronological order and uses startOfToday anchor
        val startOfToday = refToday.atStartOfDayIn(tz)
        val ascCriteria = BlotterFilterCriteria(sortOrder = BlotterSortOrder.OLDER_TO_NEWER)
        val ascPage = blotterRepository.getFilteredBlotterPage(
            criteria = ascCriteria,
            expandedCategoryIds = emptySet(),
            today = refToday,
            limit = 50,
            offset = 0,
        )
        assertEquals(allPage.map { it.transaction.id }.reversed(), ascPage.map { it.transaction.id })

        val pastCount = blotterRepository.getFilteredBlotterCount(
            criteria = ascCriteria,
            expandedCategoryIds = emptySet(),
            today = refToday,
            maxDatetimeExclusive = startOfToday,
        )
        assertEquals(1, pastCount)
        assertEquals(txTodaySavings.id, ascPage[pastCount].transaction.id)
    }

    @Test
    fun `report blotter calculates running balance from filtered transactions per currency`() = runBlocking {
        val usdId = CurrencyId(
            currencyDao.insert(Currency(name = "USD", title = "US Dollar", symbol = "$", isDefault = true)),
        )
        val eurId = CurrencyId(
            currencyDao.insert(Currency(name = "EUR", title = "Euro", symbol = "€", isDefault = false)),
        )

        val usdChecking = AccountId(
            accountDao.insert(
                Account(
                    title = "USD Checking",
                    creationDatetime = Instant.fromEpochMilliseconds(1_000L),
                    currencyId = usdId,
                    isIncludeIntoReports = true,
                ),
            ),
        )
        val usdCard = AccountId(
            accountDao.insert(
                Account(
                    title = "USD Card",
                    creationDatetime = Instant.fromEpochMilliseconds(1_000L),
                    currencyId = usdId,
                    isIncludeIntoReports = true,
                ),
            ),
        )
        val eurChecking = AccountId(
            accountDao.insert(
                Account(
                    title = "EUR Checking",
                    creationDatetime = Instant.fromEpochMilliseconds(1_000L),
                    currencyId = eurId,
                    isIncludeIntoReports = true,
                ),
            ),
        )
        val usdEnvelope = AccountId(
            accountDao.insert(
                Account(
                    title = "USD Envelope",
                    creationDatetime = Instant.fromEpochMilliseconds(1_000L),
                    currencyId = usdId,
                    isIncludeIntoReports = false,
                ),
            ),
        )

        val catFood = CategoryId(categoryDao.insert(Category(title = "Food", type = CategoryType.EXPENSE)))
        val catRent = CategoryId(categoryDao.insert(Category(title = "Rent", type = CategoryType.EXPENSE)))
        val catSalary = CategoryId(categoryDao.insert(Category(title = "Salary", type = CategoryType.INCOME)))

        val t0 = Instant.fromEpochMilliseconds(1_740_000_000_000L)
        val t1 = Instant.fromEpochMilliseconds(1_740_000_010_000L)
        val t2 = Instant.fromEpochMilliseconds(1_740_000_020_000L)
        val t3 = Instant.fromEpochMilliseconds(1_740_000_030_000L)
        val t4 = Instant.fromEpochMilliseconds(1_740_000_040_000L)
        val t5 = Instant.fromEpochMilliseconds(1_740_000_050_000L)
        val t6 = Instant.fromEpochMilliseconds(1_740_000_060_000L)

        // Unrelated opening/salary balances that appear in real account RunningBalance but NOT in Food report
        transactionDao.insertTransaction(
            Transaction(fromAccountId = usdChecking, categoryId = catSalary, fromAmount = Amount(100_000L), datetime = t0),
        )
        transactionDao.insertTransaction(
            Transaction(fromAccountId = usdCard, categoryId = catSalary, fromAmount = Amount(50_000L), datetime = t0),
        )
        transactionDao.insertTransaction(
            Transaction(fromAccountId = eurChecking, categoryId = catSalary, fromAmount = Amount(20_000L), datetime = t0),
        )

        // Food transactions across two USD accounts and one EUR account
        val txFoodUsd1 = transactionDao.insertTransaction(
            Transaction(fromAccountId = usdChecking, categoryId = catFood, fromAmount = Amount(-1_000L), datetime = t1),
        )
        val txFoodEur1 = transactionDao.insertTransaction(
            Transaction(fromAccountId = eurChecking, categoryId = catFood, fromAmount = Amount(-2_500L), datetime = t2),
        )
        val txFoodUsd2 = transactionDao.insertTransaction(
            Transaction(fromAccountId = usdCard, categoryId = catFood, fromAmount = Amount(-1_500L), datetime = t3),
        )
        val txFoodEurRefund = transactionDao.insertTransaction(
            Transaction(fromAccountId = eurChecking, categoryId = catFood, fromAmount = Amount(500L), datetime = t4),
        )
        // Split transaction on USD Checking: only the Food child (-750) matches the Food category filter
        val splitParent = transactionDao.insertTransaction(
            transaction = Transaction(
                fromAccountId = usdChecking,
                fromAmount = Amount(-3_750L),
                datetime = t5,
                isSplitParent = true,
            ),
            splits = listOf(
                Transaction(fromAccountId = usdChecking, categoryId = catFood, fromAmount = Amount(-750L), datetime = t5),
                Transaction(fromAccountId = usdChecking, categoryId = catRent, fromAmount = Amount(-3_000L), datetime = t5),
            ),
        )
        val foodSplitChild = transactionDao.getSplitsForTransaction(splitParent.id)
            .single { it.categoryId == catFood }

        // Transfer into report-excluded envelope (included in unfiltered report blotter as USD expense)
        val txTransferToEnvelope = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = usdChecking,
                toAccountId = usdEnvelope,
                fromAmount = Amount(-4_000L),
                toAmount = Amount(4_000L),
                datetime = t6,
            ),
        )

        val today = LocalDate(2025, 3, 1)

        // 1) Category report drill-down (reportsOnly = true, DESC) accumulates per currency from filtered rows only
        val foodReportDesc = BlotterFilterCriteria(
            categoryIds = setOf(catFood),
            reportsOnly = true,
            sortOrder = BlotterSortOrder.NEWER_TO_OLDER,
        )
        val descPage = blotterRepository.getFilteredBlotterPage(
            criteria = foodReportDesc,
            expandedCategoryIds = setOf(catFood),
            today = today,
            limit = 50,
            offset = 0,
        )
        assertEquals(
            listOf(
                foodSplitChild.id to Amount(-3_250L),  // USD: -1000 - 1500 - 750
                txFoodEurRefund.id to Amount(-2_000L), // EUR: -2500 + 500
                txFoodUsd2.id to Amount(-2_500L),      // USD: -1000 - 1500
                txFoodEur1.id to Amount(-2_500L),      // EUR: -2500
                txFoodUsd1.id to Amount(-1_000L),      // USD: -1000
            ),
            descPage.map { it.transaction.id to it.fromAccountBalance },
        )
        descPage.forEach { assertNull(it.toAccountBalance) }

        // 2) Pagination (offset > 0) preserves the exact cumulative running balance from older rows
        val secondPage = blotterRepository.getFilteredBlotterPage(
            criteria = foodReportDesc,
            expandedCategoryIds = setOf(catFood),
            today = today,
            limit = 2,
            offset = 2,
        )
        assertEquals(
            listOf(
                txFoodUsd2.id to Amount(-2_500L),
                txFoodEur1.id to Amount(-2_500L),
            ),
            secondPage.map { it.transaction.id to it.fromAccountBalance },
        )

        // 3) Ascending sort order (OLDER_TO_NEWER) shows the exact same per-row cumulative balances
        val ascPage = blotterRepository.getFilteredBlotterPage(
            criteria = foodReportDesc.copy(sortOrder = BlotterSortOrder.OLDER_TO_NEWER),
            expandedCategoryIds = setOf(catFood),
            today = today,
            limit = 50,
            offset = 0,
        )
        assertEquals(
            descPage.reversed().map { it.transaction.id to it.fromAccountBalance },
            ascPage.map { it.transaction.id to it.fromAccountBalance },
        )

        // 4) Transfer into report-excluded envelope accumulates fromAmount and clears toAccountBalance
        val allReportPage = blotterRepository.getFilteredBlotterPage(
            criteria = BlotterFilterCriteria(reportsOnly = true),
            expandedCategoryIds = emptySet(),
            today = today,
            limit = 50,
            offset = 0,
        )
        val transferEntry = allReportPage.single { it.transaction.id == txTransferToEnvelope.id }
        // USD total across all report-included top-level rows:
        // +100000 (checking sal) + 50000 (card sal) - 1000 - 1500 - 3750 (split parent) - 4000 (transfer) = 139750
        assertEquals(Amount(139_750L), transferEntry.fromAccountBalance)
        assertNull(transferEntry.toAccountBalance)

        // 5) Non-report blotter (reportsOnly = false) keeps each account's actual RunningBalance
        val regularFoodPage = blotterRepository.getFilteredBlotterPage(
            criteria = BlotterFilterCriteria(categoryIds = setOf(catFood), reportsOnly = false),
            expandedCategoryIds = setOf(catFood),
            today = today,
            limit = 50,
            offset = 0,
        )
        val regularById = regularFoodPage.associate { it.transaction.id to it.fromAccountBalance }
        assertEquals(Amount(99_000L), regularById[txFoodUsd1.id])  // USD Checking: 100000 - 1000
        assertEquals(Amount(48_500L), regularById[txFoodUsd2.id])  // USD Card: 50000 - 1500
        assertEquals(Amount(17_500L), regularById[txFoodEur1.id])  // EUR Checking: 20000 - 2500
    }
}
