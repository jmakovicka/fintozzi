package dev.jmakovicka.fintozzi.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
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