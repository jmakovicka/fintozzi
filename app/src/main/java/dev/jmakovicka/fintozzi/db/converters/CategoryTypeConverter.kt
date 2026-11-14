package dev.jmakovicka.fintozzi.db.converters

import androidx.room3.ColumnTypeConverter
import dev.jmakovicka.fintozzi.db.entities.CategoryType

class CategoryTypeConverter {
    @ColumnTypeConverter
    fun fromCode(value: Int?): CategoryType? {
        return value?.let { CategoryType.fromCode(it) }
    }

    @ColumnTypeConverter
    fun toCode(type: CategoryType?): Int? {
        return type?.code
    }
}
