package dev.jmakovicka.fintozzi.db.converters

import org.junit.jupiter.api.Test

class DateConverterTest {

    @Test
    fun `fromTimestamp with a valid positive timestamp`() {
        // Test converting a non-null, positive Long timestamp (e.g., a recent date) to an Instant object and verify the conversion is accurate.
        // TODO implement test
    }

    @Test
    fun `fromTimestamp with a null timestamp`() {
        // Test converting a null Long timestamp to ensure the function correctly returns a null Instant.
        // TODO implement test
    }

    @Test
    fun `fromTimestamp with zero timestamp`() {
        // Test converting the zero timestamp (0L), which represents the Unix epoch (1970-01-01T00:00:00Z), and verify the corresponding Instant is correct.
        // TODO implement test
    }

    @Test
    fun `fromTimestamp with a negative timestamp`() {
        // Test converting a negative Long timestamp (representing a date before the Unix epoch) and verify the resulting Instant is correct.
        // TODO implement test
    }

    @Test
    fun `fromTimestamp with Long MAX VALUE`() {
        // Test the upper boundary by converting Long.MAX_VALUE to an Instant to check for potential overflows or exceptions, although Instant is designed to handle this.
        // TODO implement test
    }

    @Test
    fun `fromTimestamp with Long MIN VALUE`() {
        // Test the lower boundary by converting Long.MIN_VALUE to an Instant to check for potential overflows or exceptions for dates far in the past.
        // TODO implement test
    }

    @Test
    fun `dateToTimestamp with a valid recent Instant`() {
        // Test converting a non-null Instant object (e.g., Instant.now()) to a Long timestamp and verify the millisecond value is correct.
        // TODO implement test
    }

    @Test
    fun `dateToTimestamp with a null Instant`() {
        // Test converting a null Instant to ensure the function correctly returns a null Long.
        // TODO implement test
    }

    @Test
    fun `dateToTimestamp with the epoch Instant`() {
        // Test converting the epoch Instant (Instant.EPOCH) to a Long and verify that the result is 0L.
        // TODO implement test
    }

    @Test
    fun `dateToTimestamp with a pre epoch Instant`() {
        // Test converting an Instant that represents a date before 1970-01-01T00:00:00Z and verify that the resulting Long timestamp is negative.
        // TODO implement test
    }

    @Test
    fun `dateToTimestamp with Instant MAX`() {
        // Test the upper boundary by converting Instant.MAX to a Long. This tests the maximum supported date by the Instant class.
        // TODO implement test
    }

    @Test
    fun `dateToTimestamp with Instant MIN`() {
        // Test the lower boundary by converting Instant.MIN to a Long. This tests the minimum supported date by the Instant class.
        // TODO implement test
    }

    @Test
    fun `Round trip conversion from timestamp`() {
        // Test a full conversion cycle starting with a Long timestamp.
        // Convert it to an Instant and then back to a Long to ensure the final value equals the original value.
        // TODO implement test
    }

    @Test
    fun `Round trip conversion from Instant`() {
        // Test a full conversion cycle starting with an Instant object.
        // Convert it to a Long and then back to an Instant to ensure the final object equals the original object.
        // TODO implement test
    }

}