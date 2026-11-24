package dev.jmakovicka.fintozzi.ui.entities.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.repository.ProjectRepository
import dev.jmakovicka.fintozzi.db.entities.ProjectId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class ProjectEditUiState(
    val isLoading: Boolean = true,
    val isEditing: Boolean = false,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    val title: String = "",
    val isActive: Boolean = true,
    val showTitleError: Boolean = false,
)

@HiltViewModel(assistedFactory = ProjectEditViewModel.Factory::class)
internal class ProjectEditViewModel @AssistedInject constructor(
    @Assisted private val projectId: Long?,
    private val projectRepository: ProjectRepository,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(projectId: Long?): ProjectEditViewModel
    }

    private val _uiState = MutableStateFlow(ProjectEditUiState(isEditing = projectId != null))
    val uiState: StateFlow<ProjectEditUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            if (projectId != null) {
                val existing = projectRepository.getProject(ProjectId(projectId))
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
        val limited = value.take(ProjectRepository.MAX_TITLE_LENGTH)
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
                if (projectId != null && current.isEditing) {
                    projectRepository.updateProject(
                        projectId = ProjectId(projectId),
                        title = trimmedTitle,
                        isActive = current.isActive,
                    )
                } else {
                    projectRepository.createProject(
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
