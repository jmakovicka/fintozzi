package dev.jmakovicka.fintozzi.ui.entities.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.repository.PayeeRepository
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class PayeeEditUiState(
    val isLoading: Boolean = true,
    val isEditing: Boolean = false,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    val title: String = "",
    val isActive: Boolean = true,
    val showTitleError: Boolean = false,
)

@HiltViewModel(assistedFactory = PayeeEditViewModel.Factory::class)
internal class PayeeEditViewModel @AssistedInject constructor(
    @Assisted private val payeeId: Long?,
    private val payeeRepository: PayeeRepository,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(payeeId: Long?): PayeeEditViewModel
    }

    private val _uiState = MutableStateFlow(PayeeEditUiState(isEditing = payeeId != null))
    val uiState: StateFlow<PayeeEditUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            if (payeeId != null) {
                val existing = payeeRepository.getPayee(PayeeId(payeeId))
                if (existing != null) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isEditing = true,
                            title = existing.title.orEmpty(),
                            isActive = existing.isActive,
                        )
                    }
                } else {
                    _uiState.update { it.copy(isLoading = false, isEditing = false) }
                }
            } else {
                _uiState.update { it.copy(isLoading = false, isEditing = false) }
            }
        }
    }

    fun onTitleChanged(value: String) {
        val limited = value.take(PayeeRepository.MAX_TITLE_LENGTH)
        _uiState.update { it.copy(title = limited, showTitleError = false) }
    }

    fun onActiveChanged(active: Boolean) {
        _uiState.update { it.copy(isActive = active) }
    }

    fun save() {
        val current = _uiState.value
        if (current.isSaving || current.isLoading) return

        val trimmedTitle = current.title.trim()
        if (trimmedTitle.isEmpty()) {
            _uiState.update { it.copy(showTitleError = true) }
            return
        }

        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            try {
                if (payeeId != null && current.isEditing) {
                    payeeRepository.updatePayee(
                        payeeId = PayeeId(payeeId),
                        title = trimmedTitle,
                        isActive = current.isActive,
                    )
                } else {
                    payeeRepository.createPayee(
                        title = trimmedTitle,
                        isActive = current.isActive,
                    )
                }
                _uiState.update { it.copy(isSaving = false, isSaved = true) }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                _uiState.update { it.copy(isSaving = false) }
            }
        }
    }
}
