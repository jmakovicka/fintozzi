package dev.jmakovicka.fintozzi.data.repository

import androidx.room3.immediateTransaction
import androidx.room3.useWriterConnection
import dev.jmakovicka.fintozzi.db.MainDatabase
import dev.jmakovicka.fintozzi.db.dao.ProjectDao
import dev.jmakovicka.fintozzi.db.dao.ProjectWithUsage
import dev.jmakovicka.fintozzi.db.entities.Project
import dev.jmakovicka.fintozzi.db.entities.ProjectId
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock
import kotlin.time.Instant

@Singleton
class ProjectRepository @Inject constructor(
    private val database: MainDatabase,
    private val projectDao: ProjectDao,
) {
    fun observeAllWithUsage(): Flow<List<ProjectWithUsage>> = projectDao.observeAllWithUsage()

    suspend fun getProject(projectId: ProjectId): Project? = projectDao.getById(projectId)

    suspend fun createProject(
        title: String,
        isActive: Boolean = true,
        now: Instant = Clock.System.now(),
    ): ProjectId {
        val normalizedTitle = title.trim().take(MAX_TITLE_LENGTH)
        require(normalizedTitle.isNotEmpty()) { "Project title must not be blank" }
        return database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                ProjectId(
                    projectDao.insert(
                        Project(
                            title = normalizedTitle,
                            isActive = isActive,
                            updateDatetime = now,
                        ),
                    ),
                )
            }
        }
    }

    suspend fun updateProject(
        projectId: ProjectId,
        title: String,
        isActive: Boolean,
        now: Instant = Clock.System.now(),
    ) {
        val normalizedTitle = title.trim().take(MAX_TITLE_LENGTH)
        require(normalizedTitle.isNotEmpty()) { "Project title must not be blank" }
        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                projectDao.updateEditableFields(
                    projectId = projectId,
                    title = normalizedTitle,
                    isActive = isActive,
                    updateDatetime = now,
                )
            }
        }
    }

    suspend fun setActive(
        projectId: ProjectId,
        isActive: Boolean,
        now: Instant = Clock.System.now(),
    ) {
        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                projectDao.setActive(
                    projectId = projectId,
                    isActive = isActive,
                    updateDatetime = now,
                )
            }
        }
    }

    /**
     * Deletes the project; Room foreign keys clear `Transaction.projectId` and
     * `Category.lastProjectId` (`ON DELETE SET NULL`) and remove `BudgetProject` links
     * (`ON DELETE CASCADE`).
     */
    suspend fun deleteProject(projectId: ProjectId): Boolean =
        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                projectDao.deleteById(projectId) > 0
            }
        }

    companion object {
        const val MAX_TITLE_LENGTH: Int = 100
    }
}
