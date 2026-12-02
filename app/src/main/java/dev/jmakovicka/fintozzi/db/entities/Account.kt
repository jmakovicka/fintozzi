package dev.jmakovicka.fintozzi.db.entities

import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey
import kotlin.time.Instant

@Entity(
    foreignKeys = [
        ForeignKey(
            entity = Currency::class,
            parentColumns = ["id"],
            childColumns = ["currencyId"],
            onDelete = ForeignKey.CASCADE
        ),
    ],
    indices = [
        // Foreign keys
        Index(value = ["currencyId"]),
    ]
)
data class Account(
    @PrimaryKey(autoGenerate = true) val id: AccountId = AccountId(0),
    val title: String,
    val creationDatetime: Instant,
    val currencyId: CurrencyId,
    val totalAmount: Amount = Amount.ZERO,
    val type: AccountType = AccountType.CASH,
    val issuer: String? = null,
    val number: String? = null,
    val sortOrder: Int = 0,
    val isActive: Boolean = true,
    val isIncludeIntoTotals: Boolean = true,
    val isIncludeIntoReports: Boolean = true,
    val totalLimit: Amount = Amount.ZERO,
    val note: String? = null,
    val lastTransactionDatetime: Instant? = null,
    val updateDatetime: Instant? = null,
)
