package dev.jmakovicka.fintozzi.data.repository

import androidx.room3.immediateTransaction
import androidx.room3.useWriterConnection
import androidx.room3.withReadTransaction
import dev.jmakovicka.fintozzi.data.budget.BudgetCalculator
import dev.jmakovicka.fintozzi.data.budget.BudgetComputedItem
import dev.jmakovicka.fintozzi.data.budget.BudgetRecurrence
import dev.jmakovicka.fintozzi.data.budget.BudgetWithRelations
import dev.jmakovicka.fintozzi.data.category.CategoryTreeHelper
import dev.jmakovicka.fintozzi.db.MainDatabase
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.BlotterDao
import dev.jmakovicka.fintozzi.db.dao.BudgetCategoryDao
import dev.jmakovicka.fintozzi.db.dao.BudgetDao
import dev.jmakovicka.fintozzi.db.dao.BudgetTagDao
import dev.jmakovicka.fintozzi.db.dao.BudgetTransactionSlice
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyExchangeRateDao
import dev.jmakovicka.fintozzi.db.dao.TagDao
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Budget
import dev.jmakovicka.fintozzi.db.entities.BudgetCategory
import dev.jmakovicka.fintozzi.db.entities.BudgetId
import dev.jmakovicka.fintozzi.db.entities.BudgetTag
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRate
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Tag
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.db.views.BlotterEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.datetime.TimeZone
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock
import kotlin.time.Instant

data class BudgetWorkspaceData(
    val budgets: List<BudgetWithRelations>,
    val transactions: List<BudgetTransactionSlice>,
    val accounts: List<Account>,
    val currencies: List<Currency>,
    val categories: List<Category>,
    val tags: List<Tag>,
    val exchangeRates: List<CurrencyExchangeRate>,
)

data class BudgetEditorReferenceData(
    val accounts: List<Account>,
    val currencies: List<Currency>,
    val categories: List<Category>,
    val tags: List<Tag>,
)

data class LoadedBudgetForEdit(
    val rootBudget: Budget,
    val categoryIds: Set<CategoryId>,
    val tagIds: Set<TagId>,
    val isRecurringSeries: Boolean,
)

data class BudgetDraftForSave(
    val existingRootId: BudgetId? = null,
    val title: String?,
    val budgetCurrencyId: CurrencyId?,
    val budgetAccountId: AccountId?,
    val effectiveCurrencyId: CurrencyId?,
    val amount: Amount,
    val includeSubcategories: Boolean,
    val includeCredit: Boolean,
    val expanded: Boolean,
    val categoryIds: Set<CategoryId>,
    val tagIds: Set<TagId>,
    val recurrence: BudgetRecurrence,
)

data class BudgetBlotterTransactionItem(
    val entry: BlotterEntry,
    val budgetSignedAmount: Amount,
    val isIncomingLeg: Boolean,
)

data class BudgetBlotterData(
    val computed: BudgetComputedItem,
    val transactions: List<BudgetBlotterTransactionItem>,
    val categoryDisplayNames: Map<CategoryId, String> = emptyMap(),
    val tagsById: Map<TagId, Tag> = emptyMap(),
)

@Singleton
class BudgetRepository @Inject constructor(
    private val database: MainDatabase,
    private val budgetDao: BudgetDao,
    private val budgetCategoryDao: BudgetCategoryDao,
    private val budgetTagDao: BudgetTagDao,
    private val accountDao: AccountDao,
    private val currencyDao: CurrencyDao,
    private val categoryDao: CategoryDao,
    private val tagDao: TagDao,
    private val exchangeRateDao: CurrencyExchangeRateDao,
    private val blotterDao: BlotterDao,
) {
    private data class BudgetRefData(
        val accounts: List<Account>,
        val currencies: List<Currency>,
        val categories: List<Category>,
        val tags: List<Tag>,
        val exchangeRates: List<CurrencyExchangeRate>,
    )

    fun observeWorkspace(): Flow<BudgetWorkspaceData> {
        val budgetsWithRelationsFlow = combine(
            budgetDao.observeAll(),
            budgetCategoryDao.observeAll(),
            budgetTagDao.observeAll(),
        ) { budgets, budgetCategories, budgetTags ->
            val categoriesByBudget = budgetCategories.groupBy({ it.budgetId }, { it.categoryId })
            val tagsByBudget = budgetTags.groupBy({ it.budgetId }, { it.tagId })
            budgets.map { budget ->
                BudgetWithRelations(
                    budget = budget,
                    categoryIds = categoriesByBudget[budget.id].orEmpty().toSet(),
                    tagIds = tagsByBudget[budget.id].orEmpty().toSet(),
                )
            }
        }

        val refsFlow = combine(
            accountDao.observeAll(),
            currencyDao.observeAll(),
            categoryDao.observeAll(),
            tagDao.observeAll(),
            exchangeRateDao.observeAll(),
        ) { accounts, currencies, categories, tags, exchangeRates ->
            BudgetRefData(
                accounts = accounts,
                currencies = currencies,
                categories = categories,
                tags = tags,
                exchangeRates = exchangeRates,
            )
        }

        return combine(
            budgetsWithRelationsFlow,
            budgetDao.observeRegularLeafTransactions(),
            refsFlow,
        ) { budgets, transactions, refs ->
            BudgetWorkspaceData(
                budgets = budgets,
                transactions = transactions,
                accounts = refs.accounts,
                currencies = refs.currencies,
                categories = refs.categories,
                tags = refs.tags,
                exchangeRates = refs.exchangeRates,
            )
        }
    }

    fun observeBudgetBlotter(budgetId: BudgetId): Flow<BudgetBlotterData?> =
        observeWorkspace().map { workspace ->
            val budgetWithRelations = workspace.budgets.firstOrNull { it.budget.id == budgetId }
                ?: return@map null

            val accountsById = workspace.accounts.associateBy { it.id }
            val currenciesById = workspace.currencies.associateBy { it.id }
            val categoriesById = workspace.categories.associateBy { it.id }
            val categoryDisplayNames = CategoryTreeHelper.buildDisambiguatedNames(workspace.categories)
            val tagsById = workspace.tags.associateBy { it.id }

            val computed = BudgetCalculator.computeBudget(
                item = budgetWithRelations,
                transactions = workspace.transactions,
                accountsById = accountsById,
                currenciesById = currenciesById,
                allCategories = workspace.categories,
                categoriesById = categoriesById,
                tagsById = tagsById,
                categoryDisplayNames = categoryDisplayNames,
            )

            val matches = BudgetCalculator.matchTransactions(
                item = budgetWithRelations,
                transactions = workspace.transactions,
                accountsById = accountsById,
                allCategories = workspace.categories,
            )
            val distinctIds = matches.map { it.transactionId }.distinct()
            val entriesById = if (distinctIds.isEmpty()) {
                emptyMap()
            } else {
                distinctIds.chunked(SQLITE_BIND_CHUNK_SIZE)
                    .flatMap { chunk -> blotterDao.getBlotterEntriesByIds(chunk) }
                    .associateBy { it.transaction.id }
            }

            // Preserve chronological DESC order matching BlotterScreen; if both legs of an internal
            // transfer matched a currency-scoped budget, show each matching leg cleanly.
            val items = matches
                .mapNotNull { match ->
                    val entry = entriesById[match.transactionId] ?: return@mapNotNull null
                    BudgetBlotterTransactionItem(
                        entry = entry,
                        budgetSignedAmount = match.signedAmount,
                        isIncomingLeg = match.isIncomingLeg,
                    )
                }
                .sortedWith(
                    compareByDescending<BudgetBlotterTransactionItem> { it.entry.transaction.datetime }
                        .thenByDescending { it.entry.transaction.id.value }
                        .thenBy { it.isIncomingLeg },
                )

            BudgetBlotterData(
                computed = computed,
                transactions = items,
                categoryDisplayNames = categoryDisplayNames,
                tagsById = tagsById,
            )
        }

    suspend fun loadEditorReferenceData(): BudgetEditorReferenceData =
        database.withReadTransaction {
            BudgetEditorReferenceData(
                accounts = accountDao.getAll(),
                currencies = currencyDao.getAll(),
                categories = categoryDao.getAll(),
                tags = tagDao.getAll(),
            )
        }

    suspend fun loadBudgetForEdit(budgetId: BudgetId): LoadedBudgetForEdit? =
        database.withReadTransaction {
            val clicked = budgetDao.getById(budgetId) ?: return@withReadTransaction null
            val root = clicked.parentBudgetId?.let { budgetDao.getById(it) } ?: clicked
            val categoryIds = budgetCategoryDao.getByBudgetId(root.id).map { it.categoryId }.toSet()
            val tagIds = budgetTagDao.getByBudgetId(root.id).map { it.tagId }.toSet()
            val recurrence = BudgetRecurrence.parse(
                raw = root.recur,
                fallbackStart = root.startDate,
                fallbackEnd = root.endDate,
            )
            LoadedBudgetForEdit(
                rootBudget = root,
                categoryIds = categoryIds,
                tagIds = tagIds,
                isRecurringSeries = clicked.parentBudgetId != null || recurrence.isRecurring,
            )
        }

    suspend fun saveBudget(
        draft: BudgetDraftForSave,
        now: Instant = Clock.System.now(),
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
    ): BudgetId = database.useWriterConnection { transactor ->
        transactor.immediateTransaction {
            if (draft.existingRootId != null) {
                val existing = budgetDao.getById(draft.existingRootId)
                val rootToDelete = existing?.parentBudgetId ?: draft.existingRootId
                budgetDao.deleteByIdOrParentId(rootToDelete)
            }

            val periods = draft.recurrence.generatePeriods(timeZone)
            val serializedRecur = draft.recurrence.serialize(timeZone)
            val normalizedTitle = draft.title?.trim()?.takeIf { it.isNotEmpty() }

            var rootBudgetId: BudgetId? = null
            periods.forEachIndexed { index, period ->
                val budget = Budget(
                    title = normalizedTitle,
                    currencyId = draft.effectiveCurrencyId,
                    amount = draft.amount,
                    includeSubcategories = draft.includeSubcategories,
                    startDate = period.startDate,
                    endDate = period.endDate,
                    recur = serializedRecur,
                    recurNum = index,
                    parentBudgetId = if (index == 0) null else rootBudgetId,
                    expanded = draft.expanded,
                    includeCredit = draft.includeCredit,
                    updateDatetime = now,
                    budgetAccountId = draft.budgetAccountId,
                    budgetCurrencyId = draft.budgetCurrencyId,
                )
                val insertedId = BudgetId(budgetDao.insert(budget))
                if (index == 0) {
                    rootBudgetId = insertedId
                }
                if (draft.categoryIds.isNotEmpty()) {
                    budgetCategoryDao.insertAll(
                        draft.categoryIds.map { categoryId ->
                            BudgetCategory(budgetId = insertedId, categoryId = categoryId)
                        },
                    )
                }
                if (draft.tagIds.isNotEmpty()) {
                    budgetTagDao.insertAll(
                        draft.tagIds.map { tagId ->
                            BudgetTag(budgetId = insertedId, tagId = tagId)
                        },
                    )
                }
            }

            requireNotNull(rootBudgetId) { "Budget recurrence generated zero periods" }
        }
    }

    suspend fun deleteBudgetOneEntry(budgetId: BudgetId) {
        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                budgetDao.deleteById(budgetId)
            }
        }
    }

    suspend fun deleteBudgetAllEntries(budgetId: BudgetId) {
        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val target = budgetDao.getById(budgetId) ?: return@immediateTransaction
                val rootId = target.parentBudgetId ?: target.id
                budgetDao.deleteByIdOrParentId(rootId)
            }
        }
    }

    companion object {
        private const val SQLITE_BIND_CHUNK_SIZE = 500
    }
}
