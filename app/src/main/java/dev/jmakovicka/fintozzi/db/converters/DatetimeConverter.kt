package dev.jmakovicka.fintozzi.db.converters

import androidx.room3.TypeConverter

import kotlin.time.Instant

class DatetimeConverter {
    @TypeConverter
    fun fromTimestamp(value: Long?): Instant? {
        return value?.let { Instant.fromEpochMilliseconds(it) }
    }

    @TypeConverter
    fun toTimestamp(datetime: Instant?): Long? {
        return datetime?.toEpochMilliseconds()
    }
}