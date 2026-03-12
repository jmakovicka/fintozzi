package dev.jmakovicka.fintozzi.db.entities

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey
import kotlin.time.Instant

@Entity(
    tableName = "account",
    foreignKeys = [
        ForeignKey(
            entity = CurrencyEntity::class,
            parentColumns = ["_id"],
            childColumns = ["currency_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["_id"],
            childColumns = ["last_category_id"],
            onDelete = ForeignKey.SET_NULL
        ),
    ],
    indices = [
        // Index for querying by account (performance for Account Blotter)
        Index(value = ["currency_id"]),
        Index(value = ["last_category_id"]),
    ]
)
data class AccountEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "_id") val id: AccountId = AccountId(0),
    @ColumnInfo(name = "title") val title: String,
    @ColumnInfo(name = "creation_datetime") val creationDatetime: Instant,
    @ColumnInfo(name = "currency_id") val currencyId: CurrencyId,
    @ColumnInfo(name = "total_amount") val totalAmount: Long = 0,
    @ColumnInfo(name = "type") val type: String = "CASH",
    @ColumnInfo(name = "issuer") val issuer: String? = null,
    @ColumnInfo(name = "number") val number: String? = null,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true,
    @ColumnInfo(name = "is_include_into_totals") val isIncludeIntoTotals: Boolean = true,
    @ColumnInfo(name = "last_category_id") val lastCategoryId: Long? = null,
    @ColumnInfo(name = "total_limit") val totalLimit: Long = 0,
    @ColumnInfo(name = "card_issuer") val cardIssuer: String? = null,
    @ColumnInfo(name = "closing_day") val closingDay: Int = 0,
    @ColumnInfo(name = "payment_day") val paymentDay: Int = 0,
    @ColumnInfo(name = "note") val note: String? = null,
    @ColumnInfo(name = "last_transaction_datetime") val lastTransactionDatetime: Instant? = null,
    @ColumnInfo(name = "update_datetime") val updateDatetime: Instant? = null,
    @ColumnInfo(name = "remote_key") val remoteKey: String? = null
)