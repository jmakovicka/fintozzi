package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Upsert
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import kotlinx.coroutines.flow.Flow
import kotlin.time.Instant

@Dao
interface CategoryDao {
    @Insert
    suspend fun insert(category: Category): Long

    @Upsert
    suspend fun upsert(category: Category): Long

    @Insert
    suspend fun insertAll(vararg categories: Category): List<Long>

    @Delete
    suspend fun delete(category: Category)

    @Query("SELECT * FROM Category")
    suspend fun getAll(): List<Category>

    @Query("SELECT * FROM Category")
    fun observeAll(): Flow<List<Category>>

    @Query("SELECT * FROM Category WHERE id = :categoryId")
    suspend fun getById(categoryId: CategoryId): Category?

    @Query(
        """
        SELECT COALESCE(MAX(sortOrder), -1) + 1
        FROM Category
        WHERE (:parentId IS NULL AND parentId IS NULL) OR parentId = :parentId
        """,
    )
    suspend fun nextSortOrder(parentId: CategoryId?): Int

    @Query(
        """
        UPDATE Category SET
            title = :title,
            parentId = :parentId,
            type = :type,
            sortOrder = :sortOrder,
            updateDatetime = :updateDatetime
        WHERE id = :categoryId
        """,
    )
    suspend fun updateEditableFields(
        categoryId: CategoryId,
        title: String,
        parentId: CategoryId?,
        type: CategoryType,
        sortOrder: Int,
        updateDatetime: Instant,
    )

    @Query("UPDATE Category SET type = :type, updateDatetime = :updateDatetime WHERE id IN (:categoryIds)")
    suspend fun updateTypeForIds(
        categoryIds: List<CategoryId>,
        type: CategoryType,
        updateDatetime: Instant,
    )

    @Query("UPDATE Category SET sortOrder = :sortOrder, updateDatetime = :updateDatetime WHERE id = :categoryId")
    suspend fun updateSortOrder(
        categoryId: CategoryId,
        sortOrder: Int,
        updateDatetime: Instant,
    )

    @Query("DELETE FROM Category WHERE id IN (:categoryIds)")
    suspend fun deleteByIds(categoryIds: List<CategoryId>): Int
}
