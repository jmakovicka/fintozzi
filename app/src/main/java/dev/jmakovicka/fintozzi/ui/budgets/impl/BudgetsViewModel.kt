package dev.jmakovicka.fintozzi.ui.budgets.impl

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.blotter.BlotterPeriod
import dev.jmakovicka.fintozzi.data.blotter.PeriodPreset
import dev.jmakovicka.fintozzi.data.budget.BudgetCalculator
import dev.jmakovicka.fintozzi.data.budget.BudgetComputedItem
import dev.jmakovicka.fintozzi.data.budget.BudgetSortOrder
import dev.jmakovicka.fintozzi.data.format.MoneyFormatter
import dev.jmakovicka.fintozzi.data.preferences.AppPreferencesStore
import dev.jmakovicka.fintozzi.data.repository.BudgetRepository
import dev.jmakovicka.fintozzi.data.totals.HomeTotalSummary
import dev.jmakovicka.fintozzi.db.entities.BudgetId
import dev.jmakovicka.fintozzi.ui.common.AmountSign
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import javax.inject.Inject
import kotlin.time.Clock
import kotlin.time.Instant

@Immutable
internal sealed interface BudgetsTotalUiModel {
    @Immutable
    data class Value(
        val formattedAmount: String,
        val sign: AmountSign,
    ) : BudgetsTotalUiModel

    @Immutable
    data object MissingRate : BudgetsTotalUiModel
}

@Immutable
internal data class BudgetListItemUiModel(
    val id: BudgetId,
    val parentBudgetId: BudgetId?,
    val title: String?,
    val isSaving: Boolean,
    val isRecurring: Boolean,
    val recurNum: Int,
    val startDate: Instant?,
    val endDate: Instant?,
    val scopeAccountTitle: String?,
    val scopeCurrencyCode: String?,
    val isCurrencyScope: Boolean,
    val categoryTitles: List<String>,
    val tagTitles: List<String>,
    val includeSubcategories: Boolean,
    val includeCredit: Boolean,
    val easeConditions: Boolean,
    val formattedTargetAmount: String,
    val formattedSpentAmount: String,
    val spentSign: AmountSign,
    val formattedBalanceAmount: String,
    val balanceSign: AmountSign,
    val progress: Float,
    val isOverBudget: Boolean,
    val isGoalReached: Boolean,
) {
    val editTargetId: BudgetId
        get() = parentBudgetId ?: id
}

@Immutable
internal data class BudgetsListUiState(
    val isLoading: Boolean = true,
    val budgets: List<BudgetListItemUiModel> = emptyList(),
    val hasAnyBudgetsInDatabase: Boolean = false,
    val period: BlotterPeriod? = BlotterPeriod.Preset(PeriodPreset.THIS_MONTH),
    val sortOrder: BudgetSortOrder = BudgetSortOrder.DATE,
    val total: BudgetsTotalUiModel? = null,
)

@HiltViewModel
internal class BudgetsViewModel @Inject constructor(
    private val budgetRepository: BudgetRepository,
    private val appPreferencesStore: AppPreferencesStore,
) : ViewModel() {

    private val _period = MutableStateFlow<BlotterPeriod?>(
        BlotterPeriod.Preset(PeriodPreset.THIS_MONTH),
    )
    private val _sortOrder = MutableStateFlow(BudgetSortOrder.DATE)

    init {
        viewModelScope.launch {
            appPreferencesStore.loadFirstDayOfWeek()
        }
        viewModelScope.launch {
            appPreferencesStore.loadFiscalYearStart()
        }
    }

    val uiState: StateFlow<BudgetsListUiState> = combine(
        budgetRepository.observeWorkspace(),
        _period,
        _sortOrder,
        appPreferencesStore.firstDayOfWeek,
        appPreferencesStore.fiscalYearStart,
    ) { workspace, period, sortOrder, firstDayOfWeek, fiscalYearStart ->
        val timeZone = TimeZone.currentSystemDefault()
        val today = Clock.System.now().toLocalDateTime(timeZone).date

        val computedBudgets = BudgetCalculator.computeBudgets(
            budgets = workspace.budgets,
            transactions = workspace.transactions,
            accounts = workspace.accounts,
            currencies = workspace.currencies,
            categories = workspace.categories,
            tags = workspace.tags,
            period = period,
            sortOrder = sortOrder,
            today = today,
            timeZone = timeZone,
            firstDayOfWeek = firstDayOfWeek.resolveDayOfWeek(),
            fiscalYearStart = fiscalYearStart,
        )

        val currenciesById = workspace.currencies.associateBy { it.id }
        val totalBreakdown = BudgetCalculator.calculateTotalsBreakdown(
            computedBudgets = computedBudgets,
            currencies = currenciesById,
            exchangeRates = workspace.exchangeRates,
        )

        val totalUi = if (computedBudgets.isEmpty()) {
            null
        } else {
            when (val summary = totalBreakdown.homeTotal) {
                HomeTotalSummary.Unavailable -> null
                is HomeTotalSummary.Value -> BudgetsTotalUiModel.Value(
                    formattedAmount = MoneyFormatter.formatAmount(summary.amount, summary.currency),
                    sign = AmountSign.of(summary.amount),
                )
                is HomeTotalSummary.MissingExchangeRates -> BudgetsTotalUiModel.MissingRate
            }
        }

        BudgetsListUiState(
            isLoading = false,
            budgets = computedBudgets.map { it.toUiModel() },
            hasAnyBudgetsInDatabase = workspace.budgets.isNotEmpty(),
            period = period,
            sortOrder = sortOrder,
            total = totalUi,
        )
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = BudgetsListUiState(),
    )

    fun setPeriod(period: BlotterPeriod?) {
        _period.value = period
    }

    fun setSortOrder(sortOrder: BudgetSortOrder) {
        _sortOrder.value = sortOrder
    }

    fun deleteBudgetOneEntry(budgetId: BudgetId) {
        viewModelScope.launch {
            budgetRepository.deleteBudgetOneEntry(budgetId)
        }
    }

    fun deleteBudgetAllEntries(budgetId: BudgetId) {
        viewModelScope.launch {
            budgetRepository.deleteBudgetAllEntries(budgetId)
        }
    }
}

internal fun BudgetComputedItem.toUiModel(): BudgetListItemUiModel {
    val currency = effectiveCurrency
    return BudgetListItemUiModel(
        id = budget.id,
        parentBudgetId = budget.parentBudgetId,
        title = budget.title?.trim()?.takeIf(String::isNotEmpty),
        isSaving = isSaving,
        isRecurring = isRecurring,
        recurNum = budget.recurNum,
        startDate = budget.startDate,
        endDate = budget.endDate,
        scopeAccountTitle = targetAccount?.title?.trim()?.takeIf(String::isNotEmpty),
        scopeCurrencyCode = currency?.name?.trim()?.takeIf(String::isNotEmpty),
        isCurrencyScope = isCurrencyScope,
        categoryTitles = categoryTitles,
        tagTitles = tagTitles,
        includeSubcategories = budget.includeSubcategories,
        includeCredit = budget.includeCredit,
        easeConditions = budget.expanded,
        formattedTargetAmount = MoneyFormatter.formatAmount(budget.amount.abs(), currency),
        formattedSpentAmount = MoneyFormatter.formatAmount(spent, currency, addPlus = true),
        spentSign = AmountSign.of(spent),
        formattedBalanceAmount = MoneyFormatter.formatAmount(balance, currency, addPlus = true),
        balanceSign = AmountSign.of(balance),
        progress = progress,
        isOverBudget = isOverBudget,
        isGoalReached = isGoalReached,
    )
}
