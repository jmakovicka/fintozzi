package dev.jmakovicka.fintozzi.db.entities

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.PrimaryKey

import kotlin.time.Instant

@Entity(tableName = "attribute")
data class AttributeEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "_id") val id: AttributeId = AttributeId(0),
    @ColumnInfo(name = "type") val type: Int = 1,
    @ColumnInfo(name = "title") val title: String?,
    @ColumnInfo(name = "list_values") val listValues: String? = null,
    @ColumnInfo(name = "default_value") val defaultValue: String? = null,
    @ColumnInfo(name = "update_datetime") val updatedOn: Instant? = null,
    @ColumnInfo(name = "remote_key") val remoteKey: String? = null,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true
)