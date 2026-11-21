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
        ForeignKey(
            entity = Category::class,
            parentColumns = ["id"],
            childColumns = ["lastCategoryId"],
            onDelete = ForeignKey.SET_NULL
        ),
    ],
    indices = [
        // Index for querying by account (performance for Account Blotter)
        Index(value = ["currencyId"]),
        Index(value = ["lastCategoryId"]),
    ]
)
data class Account(
    @PrimaryKey(autoGenerate = true) val id: AccountId = AccountId(0),
    val title: String,
    val creationDatetime: Instant,
    val currencyId: CurrencyId,
    val totalAmount: Long = 0,
    val type: AccountType = AccountType.CASH,
    val issuer: String? = null,
    val number: String? = null,
    val sortOrder: Int = 0,
    val isActive: Boolean = true,
    val isIncludeIntoTotals: Boolean = true,
    val lastCategoryId: CategoryId? = null,
    val totalLimit: Long = 0,
    val cardIssuer: String? = null,
    val closingDay: Int = 0,
    val paymentDay: Int = 0,
    val note: String? = null,
    val lastTransactionDatetime: Instant? = null,
    val updateDatetime: Instant? = null,
    val remoteKey: String? = null
)
