package dev.jmakovicka.fintozzi.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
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