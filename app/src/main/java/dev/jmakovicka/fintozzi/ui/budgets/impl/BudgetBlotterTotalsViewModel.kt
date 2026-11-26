package dev.jmakovicka.fintozzi.ui.budgets.impl

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.budget.BudgetCalculator
import dev.jmakovicka.fintozzi.data.repository.BudgetRepository
import dev.jmakovicka.fintozzi.data.totals.CurrencyTotalsBreakdown
import dev.jmakovicka.fintozzi.db.entities.BudgetId
import dev.jmakovicka.fintozzi.ui.budgets.api.BudgetBlotterTotalsNavKey
import dev.jmakovicka.fintozzi.ui.common.TotalsBreakdownUiState
import dev.jmakovicka.fintozzi.ui.common.toUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlin.time.Instant

@Immutable
internal data class BudgetBlotterTotalsUiState(
    val budgetTitle: String? = null,
    val startDate: Instant? = null,
    val endDate: Instant? = null,
    val breakdown: TotalsBreakdownUiState = TotalsBreakdownUiState(),
)

@HiltViewModel(assistedFactory = BudgetBlotterTotalsViewModel.Factory::class)
internal class BudgetBlotterTotalsViewModel @AssistedInject constructor(
    @Assisted private val navKey: BudgetBlotterTotalsNavKey,
    budgetRepository: BudgetRepository,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(navKey: BudgetBlotterTotalsNavKey): BudgetBlotterTotalsViewModel
    }

    val uiState: StateFlow<BudgetBlotterTotalsUiState> = budgetRepository.observeWorkspace()
        .map { workspace ->
            val targetId = BudgetId(navKey.budgetId)
            val budgetItem = workspace.budgets.firstOrNull { it.budget.id == targetId }
            if (budgetItem == null) {
                BudgetBlotterTotalsUiState(
                    budgetTitle = navKey.budgetTitle,
                    breakdown = CurrencyTotalsBreakdown.EMPTY.toUiState(),
                )
            } else {
                val breakdown = BudgetCalculator.calculateBlotterTotalsBreakdown(
                    item = budgetItem,
                    transactions = workspace.transactions,
                    accountsById = workspace.accounts.associateBy { it.id },
                    currencies = workspace.currencies.associateBy { it.id },
                    allCategories = workspace.categories,
                    exchangeRates = workspace.exchangeRates,
                )
                BudgetBlotterTotalsUiState(
                    budgetTitle = budgetItem.budget.title?.trim()?.takeIf(String::isNotEmpty)
                        ?: navKey.budgetTitle,
                    startDate = budgetItem.budget.startDate,
                    endDate = budgetItem.budget.endDate,
                    breakdown = breakdown.toUiState(),
                )
            }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = BudgetBlotterTotalsUiState(budgetTitle = navKey.budgetTitle),
        )
}
