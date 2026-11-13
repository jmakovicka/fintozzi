package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.Attribute

@Dao
interface AttributeDao {
    @Insert
    fun insertAll(vararg attributes: Attribute): List<Long>

    @Delete
    fun delete(attribute: Attribute)

    @Query("SELECT * FROM Attribute")
    fun getAll(): List<Attribute>
}