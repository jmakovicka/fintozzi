package dev.jmakovicka.fintozzi.db.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "transaction_attribute", primaryKeys = ["transaction_id", "attribute_id"])
data class TransactionAttributeEntity(
    @ColumnInfo(name = "transaction_id") val transactionId: Long,
    @ColumnInfo(name = "attribute_id") val attributeId: Long,
    @ColumnInfo(name = "value") val value: String?
)