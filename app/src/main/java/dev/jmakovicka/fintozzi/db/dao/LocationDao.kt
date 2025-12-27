package dev.jmakovicka.fintozzi.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import dev.jmakovicka.fintozzi.db.entities.LocationEntity

@Dao
interface LocationDao {
    @Insert
    fun insertAll(vararg locations: LocationEntity): List<Long>

    @Delete
    fun delete(location: LocationEntity)

    @Query("SELECT * FROM location")
    fun getAll(): List<LocationEntity>
}