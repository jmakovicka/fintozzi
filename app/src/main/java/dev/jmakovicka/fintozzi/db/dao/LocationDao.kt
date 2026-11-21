package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.Location
import kotlinx.coroutines.flow.Flow

@Dao
interface LocationDao {
    @Insert
    suspend fun insertAll(vararg locations: Location): List<Long>

    @Delete
    suspend fun delete(location: Location)

    @Query("SELECT * FROM Location")
    suspend fun getAll(): List<Location>

    @Query("SELECT * FROM Location")
    fun observeAll(): Flow<List<Location>>
}
