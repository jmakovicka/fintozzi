package dev.jmakovicka.fintozzi.db.converters

import kotlin.time.Clock
import kotlin.time.Instant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class DatetimeConverterTest {

    private val converter = DatetimeConverter()

    @Test
    fun `datetimeFromLong with a null value`() {
        // Given a null Long value, the function should return null. This tests the null-safety feature of Kotlin.
        val result = converter.fromTimestamp(null)
        assertNull(result)
    }

    @Test
    fun `datetimeFromLong with a valid positive epoch millisecond value`() {
        // Given a standard positive epoch time in milliseconds, the function should return the correct Instant object.
        val epochMillis = 1672531200000L // 2023-01-01T00:00:00Z
        val expectedInstant = Instant.fromEpochMilliseconds(epochMillis)
        val result = converter.fromTimestamp(epochMillis)
        assertEquals(expectedInstant, result)
    }

    @Test
    fun `datetimeFromLong with a valid negative epoch millisecond value`() {
        // Given a negative epoch time (representing a date before 1970-01-01), the function should correctly convert it to an Instant object.
        val epochMillis = -1L // One millisecond before epoch
        val expectedInstant = Instant.fromEpochMilliseconds(epochMillis)
        val result = converter.fromTimestamp(epochMillis)
        assertEquals(expectedInstant, result)
    }

    @Test
    fun `datetimeFromLong with epoch zero`() {
        // Given the value 0L, the function should return the epoch instant itself (1970-01-01T00:00:00Z).
        val epochMillis = 0L
        val expectedInstant = Instant.fromEpochMilliseconds(0)
        val result = converter.fromTimestamp(epochMillis)
        assertEquals(expectedInstant, result)
    }

    @Test
    fun `datetimeFromLong with Long MAX VALUE`() {
        // Test with the maximum possible Long value to check for any overflow exceptions or unexpected behavior at the upper boundary of the input range.
        val maxMillis = Long.MAX_VALUE
        val expectedInstant = Instant.fromEpochMilliseconds(maxMillis)
        val result = converter.fromTimestamp(maxMillis)
        assertEquals(expectedInstant, result)
    }

    @Test
    fun `datetimeFromLong with Long MIN VALUE`() {
        // Test with the minimum possible Long value to check for any overflow exceptions or unexpected behavior at the lower boundary of the input range.
        val minMillis = Long.MIN_VALUE
        val expectedInstant = Instant.fromEpochMilliseconds(minMillis)
        val result = converter.fromTimestamp(minMillis)
        assertEquals(expectedInstant, result)
    }

    @Test
    fun `datetimeFromLong with a value representing the current time`() {
        // Given a Long from System.currentTimeMillis(), the function should produce a corresponding Instant. This is a common real-world use case.
        val nowMillis = Clock.System.now().toEpochMilliseconds()
        val expectedInstant = Instant.fromEpochMilliseconds(nowMillis)
        val result = converter.fromTimestamp(nowMillis)
        assertEquals(expectedInstant, result)
    }

    @Test
    fun `datetimeToLong with a null Instant`() {
        // Given a null Instant object, the function should return a null Long. This verifies the correct handling of nullable inputs.
        val result = converter.toTimestamp(null)
        assertNull(result)
    }

    @Test
    fun `datetimeToLong with a valid Instant object  post epoch `() {
        // Given a standard Instant object representing a time after the epoch, the function should return the correct positive epoch millisecond value.
        val expectedMillis = 1672531200000L
        val instant = Instant.fromEpochMilliseconds(expectedMillis)
        val result = converter.toTimestamp(instant)
        assertEquals(expectedMillis, result)
    }

    @Test
    fun `datetimeToLong with a valid Instant object  pre epoch `() {
        // Given an Instant representing a time before 1970-01-01, the function should return the correct negative epoch millisecond value.
        val expectedMillis = -123456789L
        val instant = Instant.fromEpochMilliseconds(expectedMillis)
        val result = converter.toTimestamp(instant)
        assertEquals(expectedMillis, result)
    }

    @Test
    fun `datetimeToLong with the epoch Instant`() {
        // Given an Instant representing exactly the epoch (Instant.EPOCH), the function should return 0L.
        val instant = Instant.fromEpochMilliseconds(0)
        val result = converter.toTimestamp(instant)
        assertEquals(0L, result)
    }

    @Test
    fun `datetimeToLong with an Instant having nanosecond precision`() {
        // Given an Instant with nanosecond precision, the function should truncate the nanoseconds and return the milliseconds. This tests for lossy conversion as documented.
        val instantWithNanos = Instant.parse("2023-01-01T00:00:00.123456789Z")
        val expectedMillis = 1672531200123L
        val result = converter.toTimestamp(instantWithNanos)
        assertEquals(expectedMillis, result)
    }

    @Test
    fun `datetimeToLong and datetimeFromLong roundtrip conversion`() {
        // A value converted by datetimeToLong and then back by datetimeFromLong should result in an Instant with the same millisecond value, although nanosecond precision may be lost.
        val originalInstant = Instant.parse("2025-10-21T10:30:15.987654321Z")
        val asLong = converter.toTimestamp(originalInstant)
        val finalInstant = converter.fromTimestamp(asLong)

        // We expect the nanosecond part to be truncated
        val expectedInstant = Instant.fromEpochMilliseconds(originalInstant.toEpochMilliseconds())

        assertEquals(expectedInstant, finalInstant)
    }

    @Test
    fun `datetimeFromLong and datetimeToLong roundtrip conversion`() {
        // A Long value converted by datetimeFromLong and then back by datetimeToLong should result in the original Long value.
        val originalLong = 1234567890123L
        val asInstant = converter.fromTimestamp(originalLong)
        val finalLong = converter.toTimestamp(asInstant)
        assertEquals(originalLong, finalLong)
    }

}
