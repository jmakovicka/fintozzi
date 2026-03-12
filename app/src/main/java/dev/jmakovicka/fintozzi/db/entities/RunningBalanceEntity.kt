package dev.jmakovicka.fintozzi.db.entities

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import kotlin.time.Instant

@Entity(
    tableName = "running_balance",
    primaryKeys = ["account_id", "transaction_id"],
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["_id"],
            childColumns = ["account_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = TransactionEntity::class,
            parentColumns = ["_id"],
            childColumns = ["transaction_id"],
            onDelete = ForeignKey.RESTRICT
        ),
    ],
    indices = [
        Index(value = ["account_id"]),
        Index(value = ["transaction_id"]),
    ]
)
data class RunningBalanceEntity(
    @ColumnInfo(name = "account_id") val accountId: AccountId,
    @ColumnInfo(name = "transaction_id") val transactionId: TransactionId,
    @ColumnInfo(name = "datetime") val datetime: Instant,
    @ColumnInfo(name = "balance") val balance: Long
)
