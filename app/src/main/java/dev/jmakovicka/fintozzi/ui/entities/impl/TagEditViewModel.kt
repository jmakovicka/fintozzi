package dev.jmakovicka.fintozzi.ui.entities.impl

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.repository.TagRepository
import dev.jmakovicka.fintozzi.db.entities.TagId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
internal data class TagEditUiState(
    val isLoading: Boolean = true,
    val isEditing: Boolean = false,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    val title: String = "",
    val color: Int? = null,
    val isActive: Boolean = true,
    val showTitleError: Boolean = false,
)

@HiltViewModel(assistedFactory = TagEditViewModel.Factory::class)
internal class TagEditViewModel @AssistedInject constructor(
    @Assisted private val tagId: Long?,
    private val tagRepository: TagRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(TagEditUiState(isEditing = tagId != null))
    val uiState: StateFlow<TagEditUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            if (tagId != null) {
                val existing = tagRepository.getTag(TagId(tagId))
                if (existing != null) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isEditing = true,
                            title = existing.title.orEmpty(),
                            color = existing.color,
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
        val limited = value.take(TagRepository.MAX_TITLE_LENGTH)
        _uiState.update { it.copy(title = limited, showTitleError = false) }
    }

    fun onColorChanged(color: Int?) {
        _uiState.update { it.copy(color = color) }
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
                if (tagId != null && current.isEditing) {
                    tagRepository.updateTag(
                        tagId = TagId(tagId),
                        title = trimmedTitle,
                        color = current.color,
                        isActive = current.isActive,
                    )
                } else {
                    tagRepository.createTag(
                        title = trimmedTitle,
                        color = current.color,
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

    @AssistedFactory
    interface Factory {
        fun create(tagId: Long?): TagEditViewModel
    }
}
