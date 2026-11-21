package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.Attribute
import kotlinx.coroutines.flow.Flow

@Dao
interface AttributeDao {
    @Insert
    suspend fun insertAll(vararg attributes: Attribute): List<Long>

    @Delete
    suspend fun delete(attribute: Attribute)

    @Query("SELECT * FROM Attribute")
    suspend fun getAll(): List<Attribute>

    @Query("SELECT * FROM Attribute")
    fun observeAll(): Flow<List<Attribute>>
}
