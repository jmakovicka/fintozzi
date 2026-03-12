package dev.jmakovicka.fintozzi.db.entities

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey

import kotlin.time.Instant

@Entity(
    tableName = "category",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["_id"],
            childColumns = ["parent_id"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = LocationEntity::class,
            parentColumns = ["_id"],
            childColumns = ["last_location_id"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["_id"],
            childColumns = ["last_project_id"],
            onDelete = ForeignKey.SET_NULL
        ),
    ],
    indices = [
        Index(value = ["parent_id"]),
        Index(value = ["last_location_id"]),
        Index(value = ["last_project_id"]),
    ]
)
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "_id") val id: CategoryId = CategoryId(0),
    @ColumnInfo(name = "title") val title: String,
    @ColumnInfo(name = "parent_id") val parentId: CategoryId? = null,
    @ColumnInfo(name = "last_location_id") val lastLocationId: LocationId? = null,
    @ColumnInfo(name = "last_project_id") val lastProjectId: ProjectId? = null,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "type") val type: Int = 0, // Expense vs Income
    @ColumnInfo(name = "update_datetime") val updateDatetime: Instant? = null,
    @ColumnInfo(name = "remote_key") val remoteKey: String? = null,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true
)
