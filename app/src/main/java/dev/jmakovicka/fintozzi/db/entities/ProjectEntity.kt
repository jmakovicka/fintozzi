package dev.jmakovicka.fintozzi.db.entities

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.PrimaryKey

import kotlin.time.Instant

@Entity(tableName = "project")
data class ProjectEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "_id") val id: ProjectId = ProjectId(0),
    @ColumnInfo(name = "title") val title: String?,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true,
    @ColumnInfo(name = "update_datetime") val updateDatetime: Instant? = null,
    @ColumnInfo(name = "remote_key") val remoteKey: String? = null,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0
)
