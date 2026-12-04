package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Update
import dev.jmakovicka.fintozzi.db.entities.NotificationTemplate
import dev.jmakovicka.fintozzi.db.entities.NotificationTemplateId
import kotlinx.coroutines.flow.Flow
import kotlin.time.Instant

@Dao
interface NotificationTemplateDao {

    @Insert
    suspend fun insert(template: NotificationTemplate): Long

    @Update
    suspend fun update(template: NotificationTemplate)

    @Query("SELECT * FROM NotificationTemplate WHERE id = :id")
    suspend fun getById(id: NotificationTemplateId): NotificationTemplate?

    @Query("SELECT * FROM NotificationTemplate ORDER BY sortOrder ASC, id ASC")
    suspend fun getAll(): List<NotificationTemplate>

    @Query("SELECT * FROM NotificationTemplate ORDER BY sortOrder ASC, id ASC")
    fun observeAll(): Flow<List<NotificationTemplate>>

    @Query(
        """
        SELECT * FROM NotificationTemplate
        WHERE isActive = 1
          AND ((:title LIKE title) OR (title = :packageName))
        ORDER BY sortOrder ASC, LENGTH(template) DESC, id ASC
        """,
    )
    suspend fun findActiveMatching(
        packageName: String,
        title: String,
    ): List<NotificationTemplate>

    @Query("SELECT MAX(sortOrder) FROM NotificationTemplate")
    suspend fun getMaxSortOrder(): Int?

    @Query(
        """
        UPDATE NotificationTemplate
        SET isActive = :isActive, updateDatetime = :updateDatetime
        WHERE id = :id
        """,
    )
    suspend fun setActive(
        id: NotificationTemplateId,
        isActive: Boolean,
        updateDatetime: Instant,
    )

    @Query("UPDATE NotificationTemplate SET sortOrder = :sortOrder WHERE id = :id")
    suspend fun updateSortOrder(
        id: NotificationTemplateId,
        sortOrder: Int,
    )

    @Query("DELETE FROM NotificationTemplate WHERE id = :id")
    suspend fun deleteById(id: NotificationTemplateId): Int
}
