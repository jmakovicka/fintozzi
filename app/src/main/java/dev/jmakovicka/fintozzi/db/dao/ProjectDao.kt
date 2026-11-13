package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.Project

@Dao
interface ProjectDao {
    @Insert
    fun insertAll(vararg projects: Project): List<Long>

    @Delete
    fun delete(project: Project)

    @Query("SELECT * FROM Project")
    fun getAll(): List<Project>
}