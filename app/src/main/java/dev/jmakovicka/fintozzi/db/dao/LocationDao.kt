package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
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