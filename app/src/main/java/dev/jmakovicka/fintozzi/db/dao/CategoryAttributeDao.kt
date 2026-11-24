package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.AttributeId
import dev.jmakovicka.fintozzi.db.entities.CategoryAttribute
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryAttributeDao {
    @Insert
    suspend fun insertAll(vararg categoryAttributes: CategoryAttribute): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(categoryAttributes: List<CategoryAttribute>): List<Long>

    @Delete
    suspend fun delete(category: CategoryAttribute)

    @Query("SELECT * FROM CategoryAttribute")
    suspend fun getAll(): List<CategoryAttribute>

    @Query("SELECT * FROM CategoryAttribute")
    fun observeAll(): Flow<List<CategoryAttribute>>

    @Query("SELECT attributeId FROM CategoryAttribute WHERE categoryId = :categoryId")
    suspend fun getAttributeIdsForCategory(categoryId: CategoryId): List<AttributeId>

    @Query("DELETE FROM CategoryAttribute WHERE categoryId = :categoryId")
    suspend fun deleteForCategory(categoryId: CategoryId)
}
