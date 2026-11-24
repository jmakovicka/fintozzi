package dev.jmakovicka.fintozzi.ui.entities.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.repository.AttributeRepository
import dev.jmakovicka.fintozzi.db.dao.AttributeWithUsage
import dev.jmakovicka.fintozzi.db.entities.AttributeId
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

internal data class AttributeListUiState(
    val isLoading: Boolean = true,
    val attributes: List<AttributeWithUsage> = emptyList(),
)

@HiltViewModel
internal class AttributeListViewModel @Inject constructor(
    private val attributeRepository: AttributeRepository,
) : ViewModel() {

    val uiState: StateFlow<AttributeListUiState> = attributeRepository
        .observeAllWithUsage()
        .map { items ->
            AttributeListUiState(
                isLoading = false,
                attributes = items,
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = AttributeListUiState(),
        )

    fun deleteAttribute(attributeId: AttributeId) {
        viewModelScope.launch {
            attributeRepository.deleteAttribute(attributeId)
        }
    }
}
