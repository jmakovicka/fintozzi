package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Embedded
import androidx.room3.Insert
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.Tag
import dev.jmakovicka.fintozzi.db.entities.TagId
import kotlinx.coroutines.flow.Flow
import kotlin.time.Instant

data class TagWithUsage(
    @Embedded val tag: Tag,
    val transactionCount: Int,
    val budgetCount: Int,
)

@Dao
interface TagDao {
    @Insert
    suspend fun insert(tag: Tag): Long

    @Insert
    suspend fun insertAll(vararg tags: Tag): List<Long>

    @Delete
    suspend fun delete(tag: Tag)

    @Query("SELECT * FROM Tag")
    suspend fun getAll(): List<Tag>

    @Query("SELECT * FROM Tag")
    fun observeAll(): Flow<List<Tag>>

    @Query(
        """
        SELECT t.*,
               (SELECT COUNT(*) FROM TransactionTag tt WHERE tt.tagId = t.id) AS transactionCount,
               (SELECT COUNT(*) FROM BudgetTag bt WHERE bt.tagId = t.id) AS budgetCount
        FROM Tag t
        WHERE t.id > 0
        ORDER BY t.isActive DESC, t.title COLLATE NOCASE ASC, t.id ASC
        """,
    )
    fun observeAllWithUsage(): Flow<List<TagWithUsage>>

    @Query("SELECT * FROM Tag WHERE id = :tagId")
    suspend fun getById(tagId: TagId): Tag?

    @Query(
        """
        UPDATE Tag SET
            title = :title,
            color = :color,
            isActive = :isActive,
            updateDatetime = :updateDatetime
        WHERE id = :tagId
        """,
    )
    suspend fun updateEditableFields(
        tagId: TagId,
        title: String,
        color: Int?,
        isActive: Boolean,
        updateDatetime: Instant,
    )

    @Query("UPDATE Tag SET isActive = :isActive, updateDatetime = :updateDatetime WHERE id = :tagId")
    suspend fun setActive(
        tagId: TagId,
        isActive: Boolean,
        updateDatetime: Instant,
    )

    @Query("DELETE FROM Tag WHERE id = :tagId")
    suspend fun deleteById(tagId: TagId): Int
}
