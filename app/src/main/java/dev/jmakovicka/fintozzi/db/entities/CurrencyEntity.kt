package dev.jmakovicka.fintozzi.db.entities

import androidx.room3.Entity
import androidx.room3.PrimaryKey

import kotlin.time.Instant

@Entity(tableName = "currency")
data class CurrencyEntity(
    @PrimaryKey(autoGenerate = true)
    val id: CurrencyId = CurrencyId(0),
    val name: String,
    val title: String,
    val symbol: String,
    val isDefault: Boolean = false,
    val decimals: Int = 2,
    val decimalSeparator: String? = null,
    val groupSeparator: String? = null,
    val symbolFormat: String = "RS", // e.g., Rate/Symbol
    val updateDatetime: Instant? = null,
    val remoteKey: String? = null,
    val sortOrder: Int = 0,
    val isActive: Boolean = true
)
