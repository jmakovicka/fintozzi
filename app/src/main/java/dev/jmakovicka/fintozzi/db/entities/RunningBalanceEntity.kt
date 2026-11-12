package dev.jmakovicka.fintozzi.db.entities

import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import kotlin.time.Instant

@Entity(
    tableName = "running_balance",
    primaryKeys = ["accountId", "transactionId"],
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["accountId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = TransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["transactionId"],
            onDelete = ForeignKey.RESTRICT
        ),
    ],
    indices = [
        Index(value = ["accountId"]),
        Index(value = ["transactionId"]),
    ]
)
data class RunningBalanceEntity(
    val accountId: AccountId,
    val transactionId: TransactionId,
    val datetime: Instant,
    val balance: Long
)
