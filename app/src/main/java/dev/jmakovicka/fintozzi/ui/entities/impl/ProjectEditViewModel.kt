package dev.jmakovicka.fintozzi.ui.entities.impl

import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.repository.ProjectRepository
import dev.jmakovicka.fintozzi.db.entities.ProjectId

@HiltViewModel(assistedFactory = ProjectEditViewModel.Factory::class)
internal class ProjectEditViewModel @AssistedInject constructor(
    @Assisted projectId: Long?,
    projectRepository: ProjectRepository,
) : BaseSimpleEntityEditViewModel(
    entityId = projectId,
    maxTitleLength = ProjectRepository.MAX_TITLE_LENGTH,
    loadEntity = { id ->
        projectRepository.getProject(ProjectId(id))?.let {
            SimpleEntityEditInitialData(title = it.title.orEmpty(), isActive = it.isActive)
        }
    },
    createEntity = { title, isActive ->
        projectRepository.createProject(title = title, isActive = isActive)
    },
    updateEntity = { id, title, isActive ->
        projectRepository.updateProject(projectId = ProjectId(id), title = title, isActive = isActive)
    },
) {
    @AssistedFactory
    interface Factory {
        fun create(projectId: Long?): ProjectEditViewModel
    }
}
