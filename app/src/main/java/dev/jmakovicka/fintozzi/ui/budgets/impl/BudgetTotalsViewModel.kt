package dev.jmakovicka.fintozzi.ui.budgets.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.blotter.BlotterPeriod
import dev.jmakovicka.fintozzi.data.budget.BudgetCalculator
import dev.jmakovicka.fintozzi.data.budget.BudgetSortOrder
import dev.jmakovicka.fintozzi.data.repository.BudgetRepository
import dev.jmakovicka.fintozzi.ui.budgets.api.BudgetTotalsNavKey
import dev.jmakovicka.fintozzi.ui.common.TotalsBreakdownUiState
import dev.jmakovicka.fintozzi.ui.common.toUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

@HiltViewModel(assistedFactory = BudgetTotalsViewModel.Factory::class)
internal class BudgetTotalsViewModel @AssistedInject constructor(
    @Assisted navKey: BudgetTotalsNavKey,
    budgetRepository: BudgetRepository,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(navKey: BudgetTotalsNavKey): BudgetTotalsViewModel
    }

    val period: BlotterPeriod? = navKey.toBlotterPeriod()

    val uiState: StateFlow<TotalsBreakdownUiState> = budgetRepository.observeWorkspace()
        .map { workspace ->
            val timeZone = TimeZone.currentSystemDefault()
            val today = Clock.System.now().toLocalDateTime(timeZone).date
            val computed = BudgetCalculator.computeBudgets(
                budgets = workspace.budgets,
                transactions = workspace.transactions,
                accounts = workspace.accounts,
                currencies = workspace.currencies,
                categories = workspace.categories,
                projects = workspace.projects,
                period = period,
                sortOrder = BudgetSortOrder.DATE,
                today = today,
                timeZone = timeZone,
            )
            BudgetCalculator.calculateTotalsBreakdown(
                computedBudgets = computed,
                currencies = workspace.currencies.associateBy { it.id },
                exchangeRates = workspace.exchangeRates,
            ).toUiState()
        }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = TotalsBreakdownUiState(),
        )
}
