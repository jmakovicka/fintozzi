package dev.jmakovicka.fintozzi.db.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

import kotlin.time.Instant

@Entity(
    tableName = "currency_exchange_rate",
    primaryKeys = ["from_currency_id", "to_currency_id", "rate_date"]
)
data class CurrencyExchangeRateEntity(
    @ColumnInfo(name = "from_currency_id") val fromCurrencyId: Long,
    @ColumnInfo(name = "to_currency_id") val toCurrencyId: Long,
    @ColumnInfo(name = "rate_date") val rateDate: Long,
    @ColumnInfo(name = "rate") val rate: Float,
    @ColumnInfo(name = "update_datetime") val updateDatetime: Instant? = null,
    @ColumnInfo(name = "remote_key") val remoteKey: String? = null
)
