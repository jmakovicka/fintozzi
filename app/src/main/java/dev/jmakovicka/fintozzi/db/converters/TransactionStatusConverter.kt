package dev.jmakovicka.fintozzi.db.converters

import androidx.room3.ColumnTypeConverter
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus

class TransactionStatusConverter {
    @ColumnTypeConverter
    fun fromCode(value: String?): TransactionStatus? {
        return value?.let { TransactionStatus.fromCode(it) }
    }

    @ColumnTypeConverter
    fun toCode(status: TransactionStatus?): String? {
        return status?.code
    }
}
