package dev.jmakovicka.fintozzi.db.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey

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
    ]
)
data class RunningBalanceEntity(
    @ColumnInfo(name = "account_id") val accountId: Long,
    @ColumnInfo(name = "transaction_id") val transactionId: Long,
    @ColumnInfo(name = "datetime") val datetime: Long,
    @ColumnInfo(name = "balance") val balance: Long
)
