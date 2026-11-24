package dev.jmakovicka.fintozzi.ui.entities.impl

import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.repository.ProjectRepository
import dev.jmakovicka.fintozzi.db.entities.Project
import dev.jmakovicka.fintozzi.db.entities.ProjectId
import kotlinx.coroutines.flow.map
import javax.inject.Inject

internal fun Project.displayTitle(): String =
    title?.trim()?.takeIf(String::isNotEmpty) ?: "#${id.value}"

@HiltViewModel
internal class ProjectListViewModel @Inject constructor(
    projectRepository: ProjectRepository,
) : BaseSimpleEntityListViewModel(
    itemsFlow = projectRepository.observeAllWithUsage().map { items ->
        items.map { item ->
            SimpleEntityListItem(
                id = item.project.id.value,
                title = item.project.displayTitle(),
                isActive = item.project.isActive,
                transactionCount = item.transactionCount,
                budgetCount = item.budgetCount,
            )
        }
    },
    setItemActive = { id, isActive ->
        projectRepository.setActive(projectId = ProjectId(id), isActive = isActive)
    },
    deleteItem = { id ->
        projectRepository.deleteProject(ProjectId(id))
    },
)
