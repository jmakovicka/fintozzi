package dev.jmakovicka.fintozzi.data.repository

import androidx.room3.immediateTransaction
import androidx.room3.useWriterConnection
import dev.jmakovicka.fintozzi.data.budget.BudgetCalculator
import dev.jmakovicka.fintozzi.data.budget.BudgetComputedItem
import dev.jmakovicka.fintozzi.data.budget.BudgetWithRelations
import dev.jmakovicka.fintozzi.db.MainDatabase
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.BlotterDao
import dev.jmakovicka.fintozzi.db.dao.BudgetCategoryDao
import dev.jmakovicka.fintozzi.db.dao.BudgetDao
import dev.jmakovicka.fintozzi.db.dao.BudgetProjectDao
import dev.jmakovicka.fintozzi.db.dao.BudgetTransactionSlice
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyExchangeRateDao
import dev.jmakovicka.fintozzi.db.dao.ProjectDao
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.BudgetId
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRate
import dev.jmakovicka.fintozzi.db.entities.Project
import dev.jmakovicka.fintozzi.db.views.BlotterEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

data class BudgetWorkspaceData(
    val budgets: List<BudgetWithRelations>,
    val transactions: List<BudgetTransactionSlice>,
    val accounts: List<Account>,
    val currencies: List<Currency>,
    val categories: List<Category>,
    val projects: List<Project>,
    val exchangeRates: List<CurrencyExchangeRate>,
)

data class BudgetBlotterTransactionItem(
    val entry: BlotterEntry,
    val budgetSignedAmount: Long,
    val isIncomingLeg: Boolean,
)

data class BudgetBlotterData(
    val computed: BudgetComputedItem,
    val transactions: List<BudgetBlotterTransactionItem>,
)

@Singleton
class BudgetRepository @Inject constructor(
    private val database: MainDatabase,
    private val budgetDao: BudgetDao,
    private val budgetCategoryDao: BudgetCategoryDao,
    private val budgetProjectDao: BudgetProjectDao,
    private val accountDao: AccountDao,
    private val currencyDao: CurrencyDao,
    private val categoryDao: CategoryDao,
    private val projectDao: ProjectDao,
    private val exchangeRateDao: CurrencyExchangeRateDao,
    private val blotterDao: BlotterDao,
) {
    private data class BudgetRefData(
        val accounts: List<Account>,
        val currencies: List<Currency>,
        val categories: List<Category>,
        val projects: List<Project>,
        val exchangeRates: List<CurrencyExchangeRate>,
    )

    fun observeWorkspace(): Flow<BudgetWorkspaceData> {
        val budgetsWithRelationsFlow = combine(
            budgetDao.observeAll(),
            budgetCategoryDao.observeAll(),
            budgetProjectDao.observeAll(),
        ) { budgets, budgetCategories, budgetProjects ->
            val categoriesByBudget = budgetCategories.groupBy({ it.budgetId }, { it.categoryId })
            val projectsByBudget = budgetProjects.groupBy({ it.budgetId }, { it.projectId })
            budgets.map { budget ->
                BudgetWithRelations(
                    budget = budget,
                    categoryIds = categoriesByBudget[budget.id].orEmpty().toSet(),
                    projectIds = projectsByBudget[budget.id].orEmpty().toSet(),
                )
            }
        }

        val refsFlow = combine(
            accountDao.observeAll(),
            currencyDao.observeAll(),
            categoryDao.observeAll(),
            projectDao.observeAll(),
            exchangeRateDao.observeAll(),
        ) { accounts, currencies, categories, projects, exchangeRates ->
            BudgetRefData(
                accounts = accounts,
                currencies = currencies,
                categories = categories,
                projects = projects,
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
                projects = refs.projects,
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
            val projectsById = workspace.projects.associateBy { it.id }

            val computed = BudgetCalculator.computeBudget(
                item = budgetWithRelations,
                transactions = workspace.transactions,
                accountsById = accountsById,
                currenciesById = currenciesById,
                allCategories = workspace.categories,
                categoriesById = categoriesById,
                projectsById = projectsById,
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
            )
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
