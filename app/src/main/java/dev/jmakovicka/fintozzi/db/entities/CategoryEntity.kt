package dev.jmakovicka.fintozzi.db.entities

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
            parentColumns = ["id"],
            childColumns = ["parentId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = LocationEntity::class,
            parentColumns = ["id"],
            childColumns = ["lastLocationId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["lastProjectId"],
            onDelete = ForeignKey.SET_NULL
        ),
    ],
    indices = [
        Index(value = ["parentId"]),
        Index(value = ["lastLocationId"]),
        Index(value = ["lastProjectId"]),
    ]
)
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: CategoryId = CategoryId(0),
    val title: String,
    val parentId: CategoryId? = null,
    val lastLocationId: LocationId? = null,
    val lastProjectId: ProjectId? = null,
    val sortOrder: Int = 0,
    val type: Int = 0, // Expense vs Income
    val updateDatetime: Instant? = null,
    val remoteKey: String? = null,
    val isActive: Boolean = true
)
