package dev.jmakovicka.fintozzi.db.entities

import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import kotlinx.datetime.LocalDate
import kotlin.time.Instant

@Entity(
    tableName = "currency_exchange_rate",
    primaryKeys = ["fromCurrencyId", "toCurrencyId", "rateDate"],
    foreignKeys = [
        ForeignKey(
            entity = CurrencyEntity::class,
            parentColumns = ["id"],
            childColumns = ["fromCurrencyId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = CurrencyEntity::class,
            parentColumns = ["id"],
            childColumns = ["toCurrencyId"],
            onDelete = ForeignKey.CASCADE
        ),
    ],
    indices = [
        Index(value = ["fromCurrencyId"]),
        Index(value = ["toCurrencyId"]),
    ]
)
data class CurrencyExchangeRateEntity(
    val fromCurrencyId: CurrencyId,
    val toCurrencyId: CurrencyId,
    val rateDate: LocalDate,
    val rate: Float,
    val updateDatetime: Instant? = null,
    val remoteKey: String? = null
)
