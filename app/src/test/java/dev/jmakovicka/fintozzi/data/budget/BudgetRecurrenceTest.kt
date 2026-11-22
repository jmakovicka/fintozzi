package dev.jmakovicka.fintozzi.data.budget

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BudgetRecurrenceTest {

    private val utc = TimeZone.UTC

    @Test
    fun `no recur generates single period and round trips wire format`() {
        val recurrence = BudgetRecurrence(
            interval = BudgetRecurInterval.NO_RECUR,
            startDate = LocalDate(2026, 11, 1),
            period = BudgetRecurPeriod.STOPS_ON_DATE,
            stopsOnDate = LocalDate(2026, 11, 30),
        )
        assertFalse(recurrence.isRecurring)

        val periods = recurrence.generatePeriods(utc)
        assertEquals(1, periods.size)
        assertEquals(LocalDate(2026, 11, 1), periods[0].startDate.toLocalDateTime(utc).date)
        assertEquals(LocalDate(2026, 11, 30), periods[0].endDate.toLocalDateTime(utc).date)

        val serialized = recurrence.serialize(utc)
        val parsed = BudgetRecurrence.parse(serialized, timeZone = utc)
        assertEquals(recurrence.interval, parsed.interval)
        assertEquals(recurrence.startDate, parsed.startDate)
        assertEquals(recurrence.period, parsed.period)
        assertEquals(recurrence.stopsOnDate, parsed.stopsOnDate)
    }

    @Test
    fun `monthly recurrence generates consecutive calendar month periods`() {
        val recurrence = BudgetRecurrence(
            interval = BudgetRecurInterval.MONTHLY,
            startDate = LocalDate(2026, 1, 1),
            period = BudgetRecurPeriod.EXACTLY_TIMES,
            stopsOnDate = LocalDate(2026, 12, 31),
            times = 3,
        )
        assertTrue(recurrence.isRecurring)

        val periods = recurrence.generatePeriods(utc)
        assertEquals(3, periods.size)
        assertEquals(LocalDate(2026, 1, 1), periods[0].startDate.toLocalDateTime(utc).date)
        assertEquals(LocalDate(2026, 1, 31), periods[0].endDate.toLocalDateTime(utc).date)
        assertEquals(LocalDate(2026, 2, 1), periods[1].startDate.toLocalDateTime(utc).date)
        assertEquals(LocalDate(2026, 2, 28), periods[1].endDate.toLocalDateTime(utc).date)
        assertEquals(LocalDate(2026, 3, 1), periods[2].startDate.toLocalDateTime(utc).date)
        assertEquals(LocalDate(2026, 3, 31), periods[2].endDate.toLocalDateTime(utc).date)

        val parsed = BudgetRecurrence.parse(recurrence.serialize(utc), timeZone = utc)
        assertEquals(BudgetRecurInterval.MONTHLY, parsed.interval)
        assertEquals(BudgetRecurPeriod.EXACTLY_TIMES, parsed.period)
        assertEquals(3, parsed.times)
    }

    @Test
    fun `weekly recurrence stops on date`() {
        val recurrence = BudgetRecurrence(
            interval = BudgetRecurInterval.WEEKLY,
            startDate = LocalDate(2026, 11, 2),
            period = BudgetRecurPeriod.STOPS_ON_DATE,
            stopsOnDate = LocalDate(2026, 11, 20),
        )
        val periods = recurrence.generatePeriods(utc)
        assertEquals(3, periods.size)
        assertEquals(LocalDate(2026, 11, 2), periods[0].startDate.toLocalDateTime(utc).date)
        assertEquals(LocalDate(2026, 11, 8), periods[0].endDate.toLocalDateTime(utc).date)
        assertEquals(LocalDate(2026, 11, 9), periods[1].startDate.toLocalDateTime(utc).date)
        assertEquals(LocalDate(2026, 11, 15), periods[1].endDate.toLocalDateTime(utc).date)
        assertEquals(LocalDate(2026, 11, 16), periods[2].startDate.toLocalDateTime(utc).date)
        assertEquals(LocalDate(2026, 11, 22), periods[2].endDate.toLocalDateTime(utc).date)

        val serialized = recurrence.serialize(utc)
        assertTrue(serialized.contains("days=MON"))
        val parsed = BudgetRecurrence.parse(serialized, timeZone = utc)
        assertEquals(BudgetRecurInterval.WEEKLY, parsed.interval)
        assertEquals(LocalDate(2026, 11, 20), parsed.stopsOnDate)
    }

    @Test
    fun `parse handles legacy financisto every-x-day format gracefully`() {
        val raw = "EVERY_X_DAY,startDate=1793491200000,period=EXACTLY_TIMES,periodParam=2,days=10"
        val parsed = BudgetRecurrence.parse(raw, timeZone = utc)
        assertEquals(BudgetRecurInterval.EVERY_X_DAY, parsed.interval)
        assertEquals(BudgetRecurPeriod.EXACTLY_TIMES, parsed.period)
        assertEquals(2, parsed.times)
        assertEquals(10, parsed.everyXDays)
        assertEquals(2, parsed.generatePeriods(utc).size)
    }
}
