package dev.jmakovicka.fintozzi.db.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

import kotlin.time.Instant

@Entity(tableName = "category")
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "_id") val id: Long = 0,
    @ColumnInfo(name = "title") val title: String,
    @ColumnInfo(name = "left") val left: Int = 0, // Nested Set Model
    @ColumnInfo(name = "right") val right: Int = 0, // Nested Set Model
    @ColumnInfo(name = "last_location_id") val lastLocationId: Long = 0,
    @ColumnInfo(name = "last_project_id") val lastProjectId: Long = 0,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "type") val type: Int = 0, // Expense vs Income
    @ColumnInfo(name = "update_datetime") val updateDatetime: Instant? = null,
    @ColumnInfo(name = "remote_key") val remoteKey: String? = null,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true
)
