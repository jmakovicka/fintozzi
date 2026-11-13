package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.Location

@Dao
interface LocationDao {
    @Insert
    fun insertAll(vararg locations: Location): List<Long>

    @Delete
    fun delete(location: Location)

    @Query("SELECT * FROM Location")
    fun getAll(): List<Location>
}