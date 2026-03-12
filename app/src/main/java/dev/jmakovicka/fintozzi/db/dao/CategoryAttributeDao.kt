package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.CategoryAttributeEntity

@Dao
interface CategoryAttributeDao {
    @Insert
    fun insertAll(vararg categoryAttributes: CategoryAttributeEntity): List<Long>

    @Delete
    fun delete(category: CategoryAttributeEntity)

    @Query("SELECT * FROM category_attribute")
    fun getAll(): List<CategoryAttributeEntity>
}