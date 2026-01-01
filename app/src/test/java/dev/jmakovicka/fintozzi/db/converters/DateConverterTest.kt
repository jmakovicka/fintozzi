package dev.jmakovicka.fintozzi.db.converters

import kotlinx.datetime.LocalDate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class DateConverterTest {

    private val converter = DateConverter()

    @Test
    fun `fromIntegerDate with a valid date integer`() {
        // Pass a valid integer representing a date (e.g., 20231026 for Oct 26, 2023) and assert that the correct LocalDate object is returned.
        val dateInt = 20231026
        val expectedDate = LocalDate(2023, 10, 26)
        val result = converter.fromIntegerDate(dateInt)
        assertEquals(expectedDate, result)
    }

    @Test
    fun `fromIntegerDate with a null input`() {
        // Pass null to fromIntegerDate and assert that the function returns null.
        val result = converter.fromIntegerDate(null)
        assertNull(result)
    }

    @Test
    fun `fromIntegerDate with a leap year date`() {
        // Test conversion of February 29th in a leap year (e.g., 20240229) to ensure the date is parsed correctly.
        val dateInt = 20240229
        val expectedDate = LocalDate(2024, 2, 29)
        val result = converter.fromIntegerDate(dateInt)
        assertEquals(expectedDate, result)
    }

    @Test
    fun `fromIntegerDate with a non leap year February 29th`() {
        // Pass an integer for a non-existent date like February 29th in a non-leap year (e.g., 20230229) and assert that the function throws a DateTimeException.
        val dateInt = 20230229
        assertThrows(IllegalArgumentException::class.java) {
            converter.fromIntegerDate(dateInt)
        }
    }

    @Test
    fun `fromIntegerDate with an invalid month`() {
        // Pass an integer with an invalid month (e.g., 20231301 for month 13) and assert that a DateTimeException is thrown.
        val dateInt = 20231301
        assertThrows(IllegalArgumentException::class.java) {
            converter.fromIntegerDate(dateInt)
        }
    }

    @Test
    fun `fromIntegerDate with an invalid day`() {
        // Pass an integer with an invalid day for a given month (e.g., 20230431 for April 31st) and assert that a DateTimeException is thrown.
        val dateInt = 20230431
        assertThrows(IllegalArgumentException::class.java) {
            converter.fromIntegerDate(dateInt)
        }
    }

    @Test
    fun `fromIntegerDate with a zero value`() {
        // Pass the integer 0 and assert that a DateTimeException is thrown due to an invalid year/month/day.
        val dateInt = 0
        assertThrows(IllegalArgumentException::class.java) {
            converter.fromIntegerDate(dateInt)
        }
    }

    @Test
    fun `fromIntegerDate with a negative integer value`() {
        // Pass a negative integer (e.g., -20231026) and assert that a DateTimeException is thrown due to invalid date components.
        val dateInt = -20231026
        assertThrows(IllegalArgumentException::class.java) {
            converter.fromIntegerDate(dateInt)
        }
    }

    @Test
    fun `fromIntegerDate with an integer representing a boundary start date`() {
        // Test with a very early valid date, such as January 1st of year 1 (10101).
        val dateInt = 10101
        val expectedDate = LocalDate(1, 1, 1)
        val result = converter.fromIntegerDate(dateInt)
        assertEquals(expectedDate, result)
    }

    @Test
    fun `fromIntegerDate with an integer representing a boundary end date`() {
        // Test with a far-future valid date, like December 31st of year 9999 (99991231).
        val dateInt = 99991231
        val expectedDate = LocalDate(9999, 12, 31)
        val result = converter.fromIntegerDate(dateInt)
        assertEquals(expectedDate, result)
    }

    @Test
    fun `toIntegerDate with a valid LocalDate`() {
        // Pass a valid LocalDate object (e.g., for Oct 26, 2023) and assert that the correct integer representation (20231026) is returned.
        val date = LocalDate(2023, 10, 26)
        val expectedInt = 20231026
        val result = converter.toIntegerDate(date)
        assertEquals(expectedInt, result)
    }

    @Test
    fun `toIntegerDate with a null input`() {
        // Pass null to toIntegerDate and assert that the function returns null.
        val result = converter.toIntegerDate(null)
        assertNull(result)
    }

    @Test
    fun `toIntegerDate with a leap year date`() {
        // Test conversion of a LocalDate for February 29th in a leap year (e.g., LocalDate(2024, 2, 29)) and check for the correct integer (20240229).
        val date = LocalDate(2024, 2, 29)
        val expectedInt = 20240229
        val result = converter.toIntegerDate(date)
        assertEquals(expectedInt, result)
    }

    @Test
    fun `toIntegerDate with a single digit month and day`() {
        // Pass a LocalDate with single-digit month and day (e.g., LocalDate(2023, 3, 5)) and verify the integer format is correct with leading zeros in the calculation (20230305).
        val date = LocalDate(2023, 3, 5)
        val expectedInt = 20230305
        val result = converter.toIntegerDate(date)
        assertEquals(expectedInt, result)
    }

    @Test
    fun `toIntegerDate with a boundary start date`() {
        // Test with a LocalDate representing a very early date (e.g., LocalDate(1, 1, 1)) and check for the correct integer (10101).
        val date = LocalDate(1, 1, 1)
        val expectedInt = 10101
        val result = converter.toIntegerDate(date)
        assertEquals(expectedInt, result)
    }

    @Test
    fun `toIntegerDate with a boundary end date`() {
        // Test with a LocalDate representing a far-future date (e.g., LocalDate(9999, 12, 31)) and check for the correct integer (99991231).
        val date = LocalDate(9999, 12, 31)
        val expectedInt = 99991231
        val result = converter.toIntegerDate(date)
        assertEquals(expectedInt, result)
    }

    @Test
    fun `Round trip conversion from integer to LocalDate and back`() {
        // Take a valid integer, convert it to a LocalDate using fromIntegerDate, then convert it back to an integer using toIntegerDate.
        // Assert that the final integer is identical to the original.
        val originalInt = 20231225
        val asDate = converter.fromIntegerDate(originalInt)
        val finalInt = converter.toIntegerDate(asDate)
        assertEquals(originalInt, finalInt)
    }


    @Test
    fun `Round trip conversion from LocalDate to integer and back`() {
        // Take a valid LocalDate, convert it to an integer using toIntegerDate, then convert it back to a LocalDate using fromIntegerDate.
        // Assert that the final LocalDate object is identical to the original.
        val originalDate = LocalDate(2024, 8, 15)
        val asInt = converter.toIntegerDate(originalDate)
        val finalDate = converter.fromIntegerDate(asInt)
        assertEquals(originalDate, finalDate)
    }
}
