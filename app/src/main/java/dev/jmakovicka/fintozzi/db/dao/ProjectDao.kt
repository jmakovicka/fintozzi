package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Embedded
import androidx.room3.Insert
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.Project
import dev.jmakovicka.fintozzi.db.entities.ProjectId
import kotlinx.coroutines.flow.Flow
import kotlin.time.Instant

data class ProjectWithUsage(
    @Embedded val project: Project,
    val transactionCount: Int,
    val budgetCount: Int,
)

@Dao
interface ProjectDao {
    @Insert
    suspend fun insert(project: Project): Long

    @Insert
    suspend fun insertAll(vararg projects: Project): List<Long>

    @Delete
    suspend fun delete(project: Project)

    @Query("SELECT * FROM Project")
    suspend fun getAll(): List<Project>

    @Query("SELECT * FROM Project")
    fun observeAll(): Flow<List<Project>>

    @Query(
        """
        SELECT p.*,
               (SELECT COUNT(*) FROM `Transaction` t WHERE t.projectId = p.id) AS transactionCount,
               (SELECT COUNT(*) FROM BudgetProject bp WHERE bp.projectId = p.id) AS budgetCount
        FROM Project p
        WHERE p.id > 0
        ORDER BY p.isActive DESC, p.title COLLATE NOCASE ASC, p.id ASC
        """,
    )
    fun observeAllWithUsage(): Flow<List<ProjectWithUsage>>

    @Query("SELECT * FROM Project WHERE id = :projectId")
    suspend fun getById(projectId: ProjectId): Project?

    @Query(
        """
        UPDATE Project SET
            title = :title,
            isActive = :isActive,
            updateDatetime = :updateDatetime
        WHERE id = :projectId
        """,
    )
    suspend fun updateEditableFields(
        projectId: ProjectId,
        title: String,
        isActive: Boolean,
        updateDatetime: Instant,
    )

    @Query("UPDATE Project SET isActive = :isActive, updateDatetime = :updateDatetime WHERE id = :projectId")
    suspend fun setActive(
        projectId: ProjectId,
        isActive: Boolean,
        updateDatetime: Instant,
    )

    @Query("DELETE FROM Project WHERE id = :projectId")
    suspend fun deleteById(projectId: ProjectId): Int
}
