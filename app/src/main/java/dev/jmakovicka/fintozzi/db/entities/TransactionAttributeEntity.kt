package dev.jmakovicka.fintozzi.db.entities

import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index

@Entity(
    tableName = "transaction_attribute",
    primaryKeys = ["transactionId", "attributeId"],
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["transactionId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = AttributeEntity::class,
            parentColumns = ["id"],
            childColumns = ["attributeId"],
            onDelete = ForeignKey.CASCADE
        ),
    ],
    indices = [
        Index(value = ["transactionId"]),
        Index(value = ["attributeId"]),
    ]
)
data class TransactionAttributeEntity(
    val transactionId: TransactionId,
    val attributeId: AttributeId,
    val value: String?
)