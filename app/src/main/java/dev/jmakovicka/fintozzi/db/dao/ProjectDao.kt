package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.ProjectEntity

@Dao
interface ProjectDao {
    @Insert
    fun insertAll(vararg projects: ProjectEntity): List<Long>

    @Delete
    fun delete(project: ProjectEntity)

    @Query("SELECT * FROM project")
    fun getAll(): List<ProjectEntity>
}