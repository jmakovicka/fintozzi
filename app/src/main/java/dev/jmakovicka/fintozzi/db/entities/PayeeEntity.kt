package dev.jmakovicka.fintozzi.db.entities

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey
import kotlin.time.Instant

@Entity(tableName = "payee",
    foreignKeys = [
        ForeignKey(
            entity = LocationEntity::class,
            parentColumns = ["_id"],
            childColumns = ["last_category_id"],
            onDelete = ForeignKey.SET_NULL
        ),
    ],
    indices = [
        Index(value = ["last_category_id"]),
    ]
)
data class PayeeEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "_id") val id: PayeeId = PayeeId(0),
    @ColumnInfo(name = "title") val title: String?,
    @ColumnInfo(name = "last_category_id") val lastCategoryId: CategoryId? = null,
    @ColumnInfo(name = "update_datetime") val updateDatetime: Instant? = null,
    @ColumnInfo(name = "remote_key") val remoteKey: String? = null,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true
)