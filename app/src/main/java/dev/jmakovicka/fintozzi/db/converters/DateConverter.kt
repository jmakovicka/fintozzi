package dev.jmakovicka.fintozzi.db.converters

import androidx.room3.ColumnTypeConverter

import kotlinx.datetime.LocalDate
import kotlinx.datetime.number

class DateConverter {
    @ColumnTypeConverter
    fun fromIntegerDate(value: Int?): LocalDate? {
        return value?.let { LocalDate(value / 10000, (value / 100) % 100, value % 100) }
    }

    @ColumnTypeConverter
    fun toIntegerDate(datetime: LocalDate?): Int? {
        return datetime?.let { datetime.year * 10000 + datetime.month.number * 100 + datetime.day }
    }
}