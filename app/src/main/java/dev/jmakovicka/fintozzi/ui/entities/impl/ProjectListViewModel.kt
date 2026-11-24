package dev.jmakovicka.fintozzi.ui.entities.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.repository.ProjectRepository
import dev.jmakovicka.fintozzi.db.dao.ProjectWithUsage
import dev.jmakovicka.fintozzi.db.entities.Project
import dev.jmakovicka.fintozzi.db.entities.ProjectId
import dev.jmakovicka.fintozzi.ui.common.FuzzySearchMatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

internal fun Project.displayTitle(): String =
    title?.trim()?.takeIf(String::isNotEmpty) ?: "#${id.value}"

internal data class ProjectListUiState(
    val isLoading: Boolean = true,
    val projects: List<ProjectWithUsage> = emptyList(),
    val totalCount: Int = 0,
    val inactiveCount: Int = 0,
    val showInactive: Boolean = false,
    val searchQuery: String = "",
)

@HiltViewModel
internal class ProjectListViewModel @Inject constructor(
    private val projectRepository: ProjectRepository,
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val showInactive = MutableStateFlow(false)

    val uiState: StateFlow<ProjectListUiState> = combine(
        projectRepository.observeAllWithUsage(),
        searchQuery,
        showInactive,
    ) { allItems, query, includeInactive ->
        val inactiveCount = allItems.count { !it.project.isActive }
        val visibleByStatus = if (includeInactive) {
            allItems
        } else {
            allItems.filter { it.project.isActive }
        }
        val filtered = FuzzySearchMatcher.filterAndRank(
            items = visibleByStatus,
            query = query,
            primaryText = { it.project.displayTitle() },
        )
        ProjectListUiState(
            isLoading = false,
            projects = filtered,
            totalCount = allItems.size,
            inactiveCount = inactiveCount,
            showInactive = includeInactive,
            searchQuery = query,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ProjectListUiState(),
    )

    fun onSearchQueryChanged(query: String) {
        searchQuery.value = query
    }

    fun onToggleShowInactive() {
        showInactive.value = !showInactive.value
    }

    fun setProjectActive(projectId: ProjectId, isActive: Boolean) {
        viewModelScope.launch {
            projectRepository.setActive(projectId = projectId, isActive = isActive)
        }
    }

    fun deleteProject(projectId: ProjectId) {
        viewModelScope.launch {
            projectRepository.deleteProject(projectId)
        }
    }
}
