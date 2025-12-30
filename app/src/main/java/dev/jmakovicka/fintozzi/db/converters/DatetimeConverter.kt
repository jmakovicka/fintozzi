package dev.jmakovicka.fintozzi.db.converters

import androidx.room.TypeConverter

import kotlin.time.Instant

class DatetimeConverter {
    @TypeConverter
    fun datetimeFromLong(value: Long?): Instant? {
        return value?.let { Instant.fromEpochMilliseconds(it) }
    }

    @TypeConverter
    fun datetimeToLong(datetime: Instant?): Long? {
        return datetime?.toEpochMilliseconds()
    }
}