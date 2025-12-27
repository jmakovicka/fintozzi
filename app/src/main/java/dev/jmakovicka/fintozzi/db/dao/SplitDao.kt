package dev.jmakovicka.fintozzi.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import dev.jmakovicka.fintozzi.db.entities.SplitEntity

@Dao
interface SplitDao {
    @Insert
    fun insertAll(vararg splits: SplitEntity): List<Long>

    @Delete
    fun delete(split: SplitEntity)

    @Query("SELECT * FROM split")
    fun getAll(): List<SplitEntity>
}