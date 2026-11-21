package dev.jmakovicka.fintozzi.db.converters

import androidx.room3.ColumnTypeConverter
import dev.jmakovicka.fintozzi.db.entities.AttributeType

class AttributeTypeConverter {
    @ColumnTypeConverter
    fun fromCode(value: Int?): AttributeType? {
        return value?.let { AttributeType.fromCode(it) }
    }

    @ColumnTypeConverter
    fun toCode(type: AttributeType?): Int? {
        return type?.code
    }
}
