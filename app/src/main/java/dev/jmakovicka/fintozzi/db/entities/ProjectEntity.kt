package dev.jmakovicka.fintozzi.db.entities

import androidx.room3.Entity
import androidx.room3.PrimaryKey

import kotlin.time.Instant

@Entity(tableName = "project")
data class ProjectEntity(
    @PrimaryKey(autoGenerate = true)
    val id: ProjectId = ProjectId(0),
    val title: String?,
    val isActive: Boolean = true,
    val updateDatetime: Instant? = null,
    val remoteKey: String? = null,
    val sortOrder: Int = 0
)
