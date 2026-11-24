package dev.jmakovicka.fintozzi.ui.entities.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.repository.PayeeRepository
import dev.jmakovicka.fintozzi.db.dao.PayeeWithUsage
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.ui.common.FuzzySearchMatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

internal fun Payee.displayTitle(): String =
    title?.trim()?.takeIf(String::isNotEmpty) ?: "#${id.value}"

internal data class PayeeListUiState(
    val isLoading: Boolean = true,
    val payees: List<PayeeWithUsage> = emptyList(),
    val totalCount: Int = 0,
    val inactiveCount: Int = 0,
    val showInactive: Boolean = false,
    val searchQuery: String = "",
)

@HiltViewModel
internal class PayeeListViewModel @Inject constructor(
    private val payeeRepository: PayeeRepository,
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val showInactive = MutableStateFlow(false)

    val uiState: StateFlow<PayeeListUiState> = combine(
        payeeRepository.observeAllWithUsage(),
        searchQuery,
        showInactive,
    ) { allItems, query, includeInactive ->
        val inactiveCount = allItems.count { !it.payee.isActive }
        val visibleByStatus = if (includeInactive) {
            allItems
        } else {
            allItems.filter { it.payee.isActive }
        }
        val filtered = FuzzySearchMatcher.filterAndRank(
            items = visibleByStatus,
            query = query,
            primaryText = { it.payee.displayTitle() },
        )
        PayeeListUiState(
            isLoading = false,
            payees = filtered,
            totalCount = allItems.size,
            inactiveCount = inactiveCount,
            showInactive = includeInactive,
            searchQuery = query,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PayeeListUiState(),
    )

    fun onSearchQueryChanged(query: String) {
        searchQuery.value = query
    }

    fun onToggleShowInactive() {
        showInactive.value = !showInactive.value
    }

    fun setPayeeActive(payeeId: PayeeId, isActive: Boolean) {
        viewModelScope.launch {
            payeeRepository.setActive(payeeId = payeeId, isActive = isActive)
        }
    }

    fun deletePayee(payeeId: PayeeId) {
        viewModelScope.launch {
            payeeRepository.deletePayee(payeeId)
        }
    }
}
