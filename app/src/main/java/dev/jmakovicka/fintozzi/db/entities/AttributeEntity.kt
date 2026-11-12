package dev.jmakovicka.fintozzi.db.entities

import androidx.room3.Entity
import androidx.room3.PrimaryKey

import kotlin.time.Instant

@Entity(tableName = "attribute")
data class AttributeEntity(
    @PrimaryKey(autoGenerate = true)
    val id: AttributeId = AttributeId(0),
    val type: Int = 1,
    val title: String?,
    val listValues: String? = null,
    val defaultValue: String? = null,
    val updatedOn: Instant? = null,
    val remoteKey: String? = null,
    val sortOrder: Int = 0,
    val isActive: Boolean = true
)