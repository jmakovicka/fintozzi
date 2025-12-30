package dev.jmakovicka.fintozzi.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
import dev.jmakovicka.fintozzi.db.entities.CategoryEntity

@Dao
interface CategoryDao {
    @Insert
    fun insert(category: CategoryEntity): Long

    @Upsert
    fun upsert(category: CategoryEntity): Long

    @Insert
    fun insertAll(vararg categories: CategoryEntity): List<Long>

    @Delete
    fun delete(category: CategoryEntity)

    @Query("SELECT * FROM category")
    fun getAll(): List<CategoryEntity>
}