package dev.jmakovicka.fintozzi.db.entities

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.PrimaryKey

import kotlin.time.Instant

@Entity(tableName = "currency")
data class CurrencyEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "_id") val id: CurrencyId = CurrencyId(0),
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "title") val title: String,
    @ColumnInfo(name = "symbol") val symbol: String,
    @ColumnInfo(name = "is_default") val isDefault: Boolean = false,
    @ColumnInfo(name = "decimals") val decimals: Int = 2,
    @ColumnInfo(name = "decimal_separator") val decimalSeparator: String? = null,
    @ColumnInfo(name = "group_separator") val groupSeparator: String? = null,
    @ColumnInfo(name = "symbol_format") val symbolFormat: String = "RS", // e.g., Rate/Symbol
    @ColumnInfo(name = "update_datetime") val updateDatetime: Instant? = null,
    @ColumnInfo(name = "remote_key") val remoteKey: String? = null,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true
)
