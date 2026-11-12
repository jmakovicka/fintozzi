package dev.jmakovicka.fintozzi.db.entities

import androidx.room3.Entity
import androidx.room3.PrimaryKey
import kotlin.time.Instant

@Entity(tableName = "location")
data class LocationEntity(
    @PrimaryKey(autoGenerate = true)
    val id: LocationId = LocationId(0),
    val name: String,
    val datetime: Instant? = null,
    val provider: String? = null,
    val accuracy: Float? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val isPayee: Boolean = false, // Integer 0/1 in DB
    val resolvedAddress: String? = null,
    val updateDatetime: Instant? = null,
    val remoteKey: String? = null,
    val title: String? = null,
    val sortOrder: Int = 0,
    val isActive: Boolean = true
)
