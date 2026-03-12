package dev.jmakovicka.fintozzi.db.entities

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.PrimaryKey
import kotlin.time.Instant

@Entity(tableName = "location")
data class LocationEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "_id") val id: LocationId = LocationId(0),
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "datetime") val datetime: Instant? = null,
    @ColumnInfo(name = "provider") val provider: String? = null,
    @ColumnInfo(name = "accuracy") val accuracy: Float? = null,
    @ColumnInfo(name = "latitude") val latitude: Double? = null,
    @ColumnInfo(name = "longitude") val longitude: Double? = null,
    @ColumnInfo(name = "is_payee") val isPayee: Boolean = false, // Integer 0/1 in DB
    @ColumnInfo(name = "resolved_address") val resolvedAddress: String? = null,
    @ColumnInfo(name = "update_datetime") val updateDatetime: Instant? = null,
    @ColumnInfo(name = "remote_key") val remoteKey: String? = null,
    @ColumnInfo(name = "title") val title: String? = null,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true
)
