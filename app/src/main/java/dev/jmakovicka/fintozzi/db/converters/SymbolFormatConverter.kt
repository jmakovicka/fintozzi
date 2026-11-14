package dev.jmakovicka.fintozzi.db.converters

import androidx.room3.ColumnTypeConverter
import dev.jmakovicka.fintozzi.db.entities.SymbolFormat

class SymbolFormatConverter {
    @ColumnTypeConverter
    fun fromCode(value: String?): SymbolFormat? {
        return value?.let { SymbolFormat.fromCode(it) }
    }

    @ColumnTypeConverter
    fun toCode(format: SymbolFormat?): String? {
        return format?.code
    }
}
