package dev.jmakovicka.fintozzi.db.converters

import androidx.room3.ColumnTypeConverter

import kotlin.time.Instant

class DatetimeConverter {
    @ColumnTypeConverter
    fun fromTimestamp(value: Long?): Instant? {
        return value?.let { Instant.fromEpochMilliseconds(it) }
    }

    @ColumnTypeConverter
    fun toTimestamp(datetime: Instant?): Long? {
        return datetime?.toEpochMilliseconds()
    }
}