package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Upsert
import dev.jmakovicka.fintozzi.db.entities.Category

@Dao
interface CategoryDao {
    @Insert
    fun insert(category: Category): Long

    @Upsert
    fun upsert(category: Category): Long

    @Insert
    fun insertAll(vararg categories: Category): List<Long>

    @Delete
    fun delete(category: Category)

    @Query("SELECT * FROM Category")
    fun getAll(): List<Category>
}