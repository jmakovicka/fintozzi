package dev.jmakovicka.fintozzi.db.converters

import androidx.room3.ColumnTypeConverter
import dev.jmakovicka.fintozzi.db.entities.TransactionType

class TransactionTypeConverter {
    @ColumnTypeConverter
    fun fromCode(value: Int?): TransactionType? {
        return value?.let { TransactionType.fromCode(it) }
    }

    @ColumnTypeConverter
    fun toCode(type: TransactionType?): Int? {
        return type?.code
    }
}
