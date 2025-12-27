package dev.jmakovicka.fintozzi.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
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