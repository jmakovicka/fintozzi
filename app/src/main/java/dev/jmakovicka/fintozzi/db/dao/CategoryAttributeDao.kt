package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.CategoryAttribute
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryAttributeDao {
    @Insert
    suspend fun insertAll(vararg categoryAttributes: CategoryAttribute): List<Long>

    @Delete
    suspend fun delete(category: CategoryAttribute)

    @Query("SELECT * FROM CategoryAttribute")
    suspend fun getAll(): List<CategoryAttribute>

    @Query("SELECT * FROM CategoryAttribute")
    fun observeAll(): Flow<List<CategoryAttribute>>
}
