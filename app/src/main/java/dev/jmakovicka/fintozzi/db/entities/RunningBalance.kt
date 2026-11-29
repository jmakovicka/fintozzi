package dev.jmakovicka.fintozzi.db.entities

import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import kotlin.time.Instant

@Entity(
    primaryKeys = ["accountId", "transactionId"],
    foreignKeys = [
        ForeignKey(
            entity = Account::class,
            parentColumns = ["id"],
            childColumns = ["accountId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = Transaction::class,
            parentColumns = ["id"],
            childColumns = ["transactionId"],
            onDelete = ForeignKey.RESTRICT
        ),
    ],
    indices = [
        Index(value = ["accountId", "datetime", "transactionId"]),
        Index(value = ["transactionId"]),
    ]
)
data class RunningBalance(
    val accountId: AccountId,
    val transactionId: TransactionId,
    val datetime: Instant,
    val balance: Amount
)
