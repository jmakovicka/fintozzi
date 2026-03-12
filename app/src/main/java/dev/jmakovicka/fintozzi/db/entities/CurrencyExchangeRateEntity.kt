package dev.jmakovicka.fintozzi.db.entities

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import kotlinx.datetime.LocalDate
import kotlin.time.Instant

@Entity(
    tableName = "currency_exchange_rate",
    primaryKeys = ["from_currency_id", "to_currency_id", "rate_date"],
    foreignKeys = [
        ForeignKey(
            entity = CurrencyEntity::class,
            parentColumns = ["_id"],
            childColumns = ["from_currency_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = CurrencyEntity::class,
            parentColumns = ["_id"],
            childColumns = ["to_currency_id"],
            onDelete = ForeignKey.CASCADE
        ),
    ],
    indices = [
        Index(value = ["from_currency_id"]),
        Index(value = ["to_currency_id"]),
    ]
)
data class CurrencyExchangeRateEntity(
    @ColumnInfo(name = "from_currency_id") val fromCurrencyId: CurrencyId,
    @ColumnInfo(name = "to_currency_id") val toCurrencyId: CurrencyId,
    @ColumnInfo(name = "rate_date") val rateDate: LocalDate,
    @ColumnInfo(name = "rate") val rate: Float,
    @ColumnInfo(name = "update_datetime") val updateDatetime: Instant? = null,
    @ColumnInfo(name = "remote_key") val remoteKey: String? = null
)
