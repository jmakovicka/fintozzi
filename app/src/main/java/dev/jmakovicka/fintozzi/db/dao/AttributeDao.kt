package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.AttributeEntity

@Dao
interface AttributeDao {
    @Insert
    fun insertAll(vararg attributes: AttributeEntity): List<Long>

    @Delete
    fun delete(attribute: AttributeEntity)

    @Query("SELECT * FROM attribute")
    fun getAll(): List<AttributeEntity>
}