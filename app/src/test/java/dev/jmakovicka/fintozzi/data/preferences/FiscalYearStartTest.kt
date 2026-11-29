package dev.jmakovicka.fintozzi.data.preferences

import kotlinx.datetime.LocalDate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class FiscalYearStartTest {

    @Test
    fun `storage serialization round trips valid dates and falls back on malformed values`() {
        assertEquals("04-01", FiscalYearStart.DEFAULT.toStorageValue())
        assertEquals(FiscalYearStart.DEFAULT, FiscalYearStart.fromStorageValue("04-01"))
        assertEquals(FiscalYearStart(10, 15), FiscalYearStart.fromStorageValue("10-15"))
        assertEquals(FiscalYearStart(2, 29), FiscalYearStart.fromStorageValue("02-29"))

        assertEquals(FiscalYearStart.DEFAULT, FiscalYearStart.fromStorageValue(null))
        assertEquals(FiscalYearStart.DEFAULT, FiscalYearStart.fromStorageValue(""))
        assertEquals(FiscalYearStart.DEFAULT, FiscalYearStart.fromStorageValue("invalid"))
        assertEquals(FiscalYearStart.DEFAULT, FiscalYearStart.fromStorageValue("13-01"))
        assertEquals(FiscalYearStart.DEFAULT, FiscalYearStart.fromStorageValue("04-31"))
        assertEquals(FiscalYearStart.DEFAULT, FiscalYearStart.fromStorageValue("02-30"))
    }

    @Test
    fun `constructor rejects invalid month or day`() {
        assertThrows(IllegalArgumentException::class.java) { FiscalYearStart(0, 1) }
        assertThrows(IllegalArgumentException::class.java) { FiscalYearStart(13, 1) }
        assertThrows(IllegalArgumentException::class.java) { FiscalYearStart(4, 31) }
        assertThrows(IllegalArgumentException::class.java) { FiscalYearStart(2, 30) }
    }

    @Test
    fun `dateInYear clamps February 29 to February 28 in non-leap years`() {
        val feb29 = FiscalYearStart(month = 2, day = 29)
        assertEquals(LocalDate(2024, 2, 29), feb29.dateInYear(2024))
        assertEquals(LocalDate(2025, 2, 28), feb29.dateInYear(2025))
        assertEquals(LocalDate(2028, 2, 29), feb29.dateInYear(2028))
    }

    @Test
    fun `fiscal year ranges are contiguous across leap-day boundaries`() {
        val feb29 = FiscalYearStart(month = 2, day = 29)
        val todayInLeapFy = LocalDate(2024, 3, 1)

        assertEquals(
            LocalDate(2024, 2, 29)..LocalDate(2025, 2, 27),
            feb29.thisFiscalYearRange(todayInLeapFy),
        )
        assertEquals(
            LocalDate(2023, 2, 28)..LocalDate(2024, 2, 28),
            feb29.lastFiscalYearRange(todayInLeapFy),
        )
        assertEquals(
            LocalDate(2023, 2, 28)..LocalDate(2025, 2, 27),
            feb29.thisAndLastFiscalYearRange(todayInLeapFy),
        )
    }
}
