package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Upsert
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