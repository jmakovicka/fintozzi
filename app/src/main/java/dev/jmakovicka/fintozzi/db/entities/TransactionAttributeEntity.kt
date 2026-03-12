package dev.jmakovicka.fintozzi.db.entities

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index

@Entity(
    tableName = "transaction_attribute",
    primaryKeys = ["transaction_id", "attribute_id"],
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["_id"],
            childColumns = ["transaction_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = AttributeEntity::class,
            parentColumns = ["_id"],
            childColumns = ["attribute_id"],
            onDelete = ForeignKey.CASCADE
        ),
    ],
    indices = [
        Index(value = ["transaction_id"]),
        Index(value = ["attribute_id"]),
    ]
)
data class TransactionAttributeEntity(
    @ColumnInfo(name = "transaction_id") val transactionId: TransactionId,
    @ColumnInfo(name = "attribute_id") val attributeId: AttributeId,
    @ColumnInfo(name = "value") val value: String?
)