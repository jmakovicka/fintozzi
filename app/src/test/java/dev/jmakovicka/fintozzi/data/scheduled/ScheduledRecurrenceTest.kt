package dev.jmakovicka.fintozzi.data.scheduled

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ScheduledRecurrenceTest {

    private val utc = TimeZone.UTC

    private fun instant(year: Int, month: Int, day: Int, hour: Int = 9, minute: Int = 0) =
        LocalDateTime(LocalDate(year, month, day), LocalTime(hour, minute, 0)).toInstant(utc)

    // --- Wire format codec tests ---

    @Test
    fun `no recur returns null wire string`() {
        val noRecur = ScheduledRecurrence(
            frequency = ScheduledFrequency.NO_RECUR,
            startDate = LocalDate(2026, 3, 15),
            startTime = LocalTime(9, 30),
        )
        assertNull(noRecur.toWireStringOrNull())
        assertEquals("2026-03-15T09:30:00~NO_RECUR:null~INDEFINETELY:null", noRecur.serialize())
    }

    @Test
    fun `daily recurrence round trips with Financisto spelling and end conditions`() {
        val indefinite = ScheduledRecurrence(
            frequency = ScheduledFrequency.DAILY,
            startDate = LocalDate(2026, 1, 10),
            startTime = LocalTime(8, 15),
            interval = 3,
            until = ScheduledUntil.INDEFINITELY,
        )
        val wireIndef = indefinite.toWireStringOrNull()
        assertEquals("2026-01-10T08:15:00~DAILY:interval@3#~INDEFINETELY:null", wireIndef)
        assertEquals(indefinite.copy(stopsOnDate = LocalDate(2026, 7, 10), weeklyDays = setOf(ScheduledDayOfWeek.SAT)), ScheduledRecurrence.parse(wireIndef))

        // Also accept corrected INDEFINITELY spelling when parsing
        val parsedAltSpelling = ScheduledRecurrence.parse("2026-01-10T08:15:00~DAILY:interval@3#~INDEFINITELY:null")
        assertNotNull(parsedAltSpelling)
        assertEquals(ScheduledUntil.INDEFINITELY, parsedAltSpelling!!.until)
        assertEquals(3, parsedAltSpelling.interval)

        val exactTimes = indefinite.copy(
            until = ScheduledUntil.EXACTLY_TIMES,
            exactCount = 12,
        )
        val wireCount = exactTimes.toWireStringOrNull()
        assertEquals("2026-01-10T08:15:00~DAILY:interval@3#~EXACTLY_TIMES:count@12#", wireCount)
        val parsedCount = ScheduledRecurrence.parse(wireCount)
        assertEquals(ScheduledUntil.EXACTLY_TIMES, parsedCount?.until)
        assertEquals(12, parsedCount?.exactCount)

        val stopsOn = indefinite.copy(
            until = ScheduledUntil.STOPS_ON_DATE,
            stopsOnDate = LocalDate(2026, 12, 31),
        )
        val wireDate = stopsOn.toWireStringOrNull()
        assertEquals("2026-01-10T08:15:00~DAILY:interval@3#~STOPS_ON_DATE:date@20261231T000000#", wireDate)
        val parsedDate = ScheduledRecurrence.parse(wireDate)
        assertEquals(ScheduledUntil.STOPS_ON_DATE, parsedDate?.until)
        assertEquals(LocalDate(2026, 12, 31), parsedDate?.stopsOnDate)
    }

    @Test
    fun `weekly recurrence uses Financisto THR wire name and accepts both THR and THU`() {
        val weekly = ScheduledRecurrence(
            frequency = ScheduledFrequency.WEEKLY,
            startDate = LocalDate(2026, 4, 6),
            startTime = LocalTime(10, 0),
            interval = 2,
            weeklyDays = setOf(ScheduledDayOfWeek.MON, ScheduledDayOfWeek.THR, ScheduledDayOfWeek.FRI),
            until = ScheduledUntil.INDEFINITELY,
        )
        val wire = weekly.toWireStringOrNull()
        assertEquals("2026-04-06T10:00:00~WEEKLY:interval@2#days@MON,THR,FRI#~INDEFINETELY:null", wire)

        val parsed = ScheduledRecurrence.parse(wire)
        assertNotNull(parsed)
        assertEquals(ScheduledFrequency.WEEKLY, parsed!!.frequency)
        assertEquals(2, parsed.interval)
        assertEquals(setOf(ScheduledDayOfWeek.MON, ScheduledDayOfWeek.THR, ScheduledDayOfWeek.FRI), parsed.weeklyDays)

        val parsedThu = ScheduledRecurrence.parse("2026-04-06T10:00:00~WEEKLY:interval@1#days@THU,SU#~INDEFINETELY:null")
        assertNotNull(parsedThu)
        assertEquals(setOf(ScheduledDayOfWeek.THR, ScheduledDayOfWeek.SUN), parsedThu!!.weeklyDays)
    }

    @Test
    fun `monthly every nth day and specific day round trip cleanly`() {
        val nthDay = ScheduledRecurrence(
            frequency = ScheduledFrequency.MONTHLY,
            startDate = LocalDate(2026, 1, 15),
            startTime = LocalTime(7, 0),
            interval = 1,
            monthlyPattern = ScheduledMonthlyPattern.EVERY_NTH_DAY,
            monthlyDayOfMonth = 28,
        )
        val wireNth = nthDay.toWireStringOrNull()
        assertEquals(
            "2026-01-15T07:00:00~MONTHLY:interval@1#count@1#monthly_pattern_0@EVERY_NTH_DAY#monthly_pattern_params_0@28#~INDEFINETELY:null",
            wireNth,
        )
        val parsedNth = ScheduledRecurrence.parse(wireNth)
        assertNotNull(parsedNth)
        assertEquals(ScheduledMonthlyPattern.EVERY_NTH_DAY, parsedNth!!.monthlyPattern)
        assertEquals(28, parsedNth.monthlyDayOfMonth)

        val specificDay = nthDay.copy(
            interval = 3,
            monthlyPattern = ScheduledMonthlyPattern.SPECIFIC_DAY,
            specificDayPrefix = SpecificDayPrefix.LAST,
            specificDayPostfix = SpecificDayPostfix.WEEKDAY,
        )
        val wireSpec = specificDay.toWireStringOrNull()
        assertEquals(
            "2026-01-15T07:00:00~MONTHLY:interval@3#count@1#monthly_pattern_0@SPECIFIC_DAY#monthly_pattern_params_0@LAST-WEEKDAY#~INDEFINETELY:null",
            wireSpec,
        )
        val parsedSpec = ScheduledRecurrence.parse(wireSpec)
        assertNotNull(parsedSpec)
        assertEquals(3, parsedSpec!!.interval)
        assertEquals(ScheduledMonthlyPattern.SPECIFIC_DAY, parsedSpec.monthlyPattern)
        assertEquals(SpecificDayPrefix.LAST, parsedSpec.specificDayPrefix)
        assertEquals(SpecificDayPostfix.WEEKDAY, parsedSpec.specificDayPostfix)
    }

    @Test
    fun `geeky recurrence normalizes RRULE prefix and parses invalid input safely`() {
        val geeky = ScheduledRecurrence(
            frequency = ScheduledFrequency.GEEKY,
            startDate = LocalDate(2026, 1, 1),
            startTime = LocalTime(12, 0),
            geekyRRule = "RRULE:freq=monthly;byday=fr;bymonthday=13",
        )
        val wire = geeky.toWireStringOrNull()
        assertEquals(
            "2026-01-01T12:00:00~GEEKY:interval@FREQ=MONTHLY;BYDAY=FR;BYMONTHDAY=13#~INDEFINETELY:null",
            wire,
        )
        val parsed = ScheduledRecurrence.parse(wire)
        assertNotNull(parsed)
        assertEquals(ScheduledFrequency.GEEKY, parsed!!.frequency)
        assertEquals("FREQ=MONTHLY;BYDAY=FR;BYMONTHDAY=13", parsed.geekyRRule)

        assertNull(ScheduledRecurrence.parse(null))
        assertNull(ScheduledRecurrence.parse(""))
        assertNull(ScheduledRecurrence.parse("malformed"))
        assertNull(ScheduledRecurrence.parse("bad-date~DAILY:interval@1#~INDEFINETELY:null"))
        assertNull(ScheduledRecurrence.parse("2026-01-01T00:00:00~UNKNOWN:interval@1#~INDEFINETELY:null"))
    }

    // --- Occurrence generation tests ---

    @Test
    fun `daily occurrence generation respects interval, count, and stop date`() {
        val daily = ScheduledRecurrence(
            frequency = ScheduledFrequency.DAILY,
            startDate = LocalDate(2026, 3, 1),
            startTime = LocalTime(9, 0),
            interval = 2,
            until = ScheduledUntil.EXACTLY_TIMES,
            exactCount = 4,
        )
        val all = daily.generateOccurrences(afterInclusive = instant(2026, 3, 1, 0, 0), maxCount = 10, timeZone = utc)
        assertEquals(
            listOf(
                LocalDate(2026, 3, 1),
                LocalDate(2026, 3, 3),
                LocalDate(2026, 3, 5),
                LocalDate(2026, 3, 7),
            ),
            all.map { it.toLocalDateTime(utc).date },
        )

        // Querying after 2 occurrences have elapsed leaves only the remaining 2
        val remaining = daily.generateOccurrences(afterInclusive = instant(2026, 3, 4, 0, 0), maxCount = 10, timeZone = utc)
        assertEquals(
            listOf(LocalDate(2026, 3, 5), LocalDate(2026, 3, 7)),
            remaining.map { it.toLocalDateTime(utc).date },
        )

        // Stops on date (inclusive)
        val stops = daily.copy(until = ScheduledUntil.STOPS_ON_DATE, stopsOnDate = LocalDate(2026, 3, 5))
        val bounded = stops.generateOccurrences(afterInclusive = instant(2026, 3, 1, 0, 0), maxCount = 10, timeZone = utc)
        assertEquals(
            listOf(LocalDate(2026, 3, 1), LocalDate(2026, 3, 3), LocalDate(2026, 3, 5)),
            bounded.map { it.toLocalDateTime(utc).date },
        )
    }

    @Test
    fun `weekly occurrence generation selects configured weekdays with interval`() {
        // 2026-04-06 is Monday
        val weekly = ScheduledRecurrence(
            frequency = ScheduledFrequency.WEEKLY,
            startDate = LocalDate(2026, 4, 6),
            startTime = LocalTime(18, 0),
            interval = 2,
            weeklyDays = setOf(ScheduledDayOfWeek.MON, ScheduledDayOfWeek.WED),
            until = ScheduledUntil.INDEFINITELY,
        )
        val occurrences = weekly.generateOccurrences(
            afterInclusive = instant(2026, 4, 6, 18, 0),
            maxCount = 4,
            timeZone = utc,
        )
        assertEquals(
            listOf(
                LocalDate(2026, 4, 6),  // Mon week 1
                LocalDate(2026, 4, 8),  // Wed week 1
                LocalDate(2026, 4, 20), // Mon week 3
                LocalDate(2026, 4, 22), // Wed week 3
            ),
            occurrences.map { it.toLocalDateTime(utc).date },
        )
    }

    @Test
    fun `monthly every 31st skips shorter months`() {
        val monthly31 = ScheduledRecurrence(
            frequency = ScheduledFrequency.MONTHLY,
            startDate = LocalDate(2026, 1, 31),
            startTime = LocalTime(8, 0),
            interval = 1,
            monthlyPattern = ScheduledMonthlyPattern.EVERY_NTH_DAY,
            monthlyDayOfMonth = 31,
        )
        val dates = monthly31.generateOccurrences(
            afterInclusive = instant(2026, 1, 1, 0, 0),
            maxCount = 4,
            timeZone = utc,
        ).map { it.toLocalDateTime(utc).date }

        assertEquals(
            listOf(
                LocalDate(2026, 1, 31),
                LocalDate(2026, 3, 31),
                LocalDate(2026, 5, 31),
                LocalDate(2026, 7, 31),
            ),
            dates,
        )
    }

    @Test
    fun `monthly specific day handles LAST WEEKDAY and SECOND MONDAY`() {
        // Jan 2026: 31 is Saturday -> last weekday is Fri Jan 30
        // Feb 2026: 28 is Saturday -> last weekday is Fri Feb 27
        // Mar 2026: 31 is Tuesday -> last weekday is Tue Mar 31
        val lastWeekday = ScheduledRecurrence(
            frequency = ScheduledFrequency.MONTHLY,
            startDate = LocalDate(2026, 1, 1),
            startTime = LocalTime(9, 0),
            monthlyPattern = ScheduledMonthlyPattern.SPECIFIC_DAY,
            specificDayPrefix = SpecificDayPrefix.LAST,
            specificDayPostfix = SpecificDayPostfix.WEEKDAY,
        )
        assertEquals(
            listOf(
                LocalDate(2026, 1, 30),
                LocalDate(2026, 2, 27),
                LocalDate(2026, 3, 31),
            ),
            lastWeekday.generateOccurrences(instant(2026, 1, 1), maxCount = 3, timeZone = utc)
                .map { it.toLocalDateTime(utc).date },
        )

        // Jan 2026 Mondays: 5, 12 -> 2nd Monday is Jan 12
        // Feb 2026 Mondays: 2, 9 -> 2nd Monday is Feb 9
        val secondMonday = lastWeekday.copy(
            specificDayPrefix = SpecificDayPrefix.SECOND,
            specificDayPostfix = SpecificDayPostfix.MONDAY,
        )
        assertEquals(
            listOf(LocalDate(2026, 1, 12), LocalDate(2026, 2, 9)),
            secondMonday.generateOccurrences(instant(2026, 1, 1), maxCount = 2, timeZone = utc)
                .map { it.toLocalDateTime(utc).date },
        )
    }

    @Test
    fun `geeky RRULE evaluates Friday the 13th, yearly rules, and validation`() {
        assertTrue(ScheduledRecurrence.isValidGeekyRRule("FREQ=MONTHLY;BYDAY=FR;BYMONTHDAY=13"))
        assertTrue(ScheduledRecurrence.isValidGeekyRRule("RRULE:FREQ=YEARLY;BYMONTH=1;BYMONTHDAY=1;COUNT=3"))
        assertFalse(ScheduledRecurrence.isValidGeekyRRule(""))
        assertFalse(ScheduledRecurrence.isValidGeekyRRule("FREQ=BOGUS"))
        assertFalse(ScheduledRecurrence.isValidGeekyRRule("FREQ=DAILY;INTERVAL=0"))
        assertFalse(ScheduledRecurrence.isValidGeekyRRule("FREQ=MONTHLY;BYDAY=XX"))

        // 2026 Friday the 13th dates: Feb 13, Mar 13, Nov 13
        val friday13 = ScheduledRecurrence(
            frequency = ScheduledFrequency.GEEKY,
            startDate = LocalDate(2026, 1, 1),
            startTime = LocalTime(9, 0),
            geekyRRule = "FREQ=MONTHLY;BYDAY=FR;BYMONTHDAY=13",
        )
        assertEquals(
            listOf(
                LocalDate(2026, 2, 13),
                LocalDate(2026, 3, 13),
                LocalDate(2026, 11, 13),
            ),
            friday13.generateOccurrences(instant(2026, 1, 1), maxCount = 3, timeZone = utc)
                .map { it.toLocalDateTime(utc).date },
        )

        val yearlyNewYear = ScheduledRecurrence(
            frequency = ScheduledFrequency.GEEKY,
            startDate = LocalDate(2026, 1, 1),
            startTime = LocalTime(0, 0),
            geekyRRule = "FREQ=YEARLY;BYMONTH=1;BYMONTHDAY=1;COUNT=2",
        )
        assertEquals(
            listOf(LocalDate(2026, 1, 1), LocalDate(2027, 1, 1)),
            yearlyNewYear.generateOccurrences(instant(2026, 1, 1, 0, 0), maxCount = 5, timeZone = utc)
                .map { it.toLocalDateTime(utc).date },
        )
    }

    @Test
    fun `computeNextScheduledOccurrence handles one-time, recurring, lastRecurrence, and expired schedules`() {
        val scheduledDt = instant(2026, 5, 1, 9, 0)
        val now = instant(2026, 4, 20, 9, 0)

        // One-time not yet executed returns datetime
        assertEquals(
            scheduledDt,
            ScheduledRecurrence.computeNextScheduledOccurrence(
                datetime = scheduledDt,
                recurrenceRaw = null,
                lastRecurrenceMillis = null,
                now = now,
                timeZone = utc,
            ),
        )

        // One-time already executed returns null
        assertNull(
            ScheduledRecurrence.computeNextScheduledOccurrence(
                datetime = scheduledDt,
                recurrenceRaw = null,
                lastRecurrenceMillis = scheduledDt.toEpochMilliseconds(),
                now = now,
                timeZone = utc,
            ),
        )

        // Recurring advances strictly past lastRecurrenceMillis
        val dailyWire = "2026-04-20T09:00:00~DAILY:interval@1#~EXACTLY_TIMES:count@2#"
        val nextAfterFirst = ScheduledRecurrence.computeNextScheduledOccurrence(
            datetime = instant(2026, 4, 20, 9, 0),
            recurrenceRaw = dailyWire,
            lastRecurrenceMillis = instant(2026, 4, 20, 9, 0).toEpochMilliseconds(),
            now = instant(2026, 4, 20, 9, 0),
            timeZone = utc,
        )
        assertEquals(instant(2026, 4, 21, 9, 0), nextAfterFirst)

        // Recurring expired after count returns null
        val expired = ScheduledRecurrence.computeNextScheduledOccurrence(
            datetime = instant(2026, 4, 20, 9, 0),
            recurrenceRaw = dailyWire,
            lastRecurrenceMillis = instant(2026, 4, 21, 9, 0).toEpochMilliseconds(),
            now = instant(2026, 4, 21, 9, 0),
            timeZone = utc,
        )
        assertNull(expired)
    }

    // --- Notification options tests ---

    @Test
    fun `notification options codec detects OFF and preserves legacy custom values`() {
        assertTrue(ScheduledNotificationOptions.isEnabled(null))
        assertTrue(ScheduledNotificationOptions.isEnabled(""))
        assertFalse(ScheduledNotificationOptions.isOff(null))

        assertTrue(ScheduledNotificationOptions.isOff(";OFF;OFF;"))
        assertTrue(ScheduledNotificationOptions.isOff(";off;OFF;"))
        assertFalse(ScheduledNotificationOptions.isEnabled(";OFF;OFF;"))

        val legacyCustom = "content://media/ringtone/1;SHORT;GREEN;"
        assertTrue(ScheduledNotificationOptions.isEnabled(legacyCustom))
        assertFalse(ScheduledNotificationOptions.isOff(legacyCustom))

        // Saving disabled emits canonical OFF wire value
        assertEquals(";OFF;OFF;", ScheduledNotificationOptions.resolveForSave(enabled = false, originalRaw = null))
        assertEquals(";OFF;OFF;", ScheduledNotificationOptions.resolveForSave(enabled = false, originalRaw = legacyCustom))

        // Saving enabled preserves legacy custom value, or returns null for default/previously-off
        assertEquals(legacyCustom, ScheduledNotificationOptions.resolveForSave(enabled = true, originalRaw = legacyCustom))
        assertNull(ScheduledNotificationOptions.resolveForSave(enabled = true, originalRaw = ";OFF;OFF;"))
        assertNull(ScheduledNotificationOptions.resolveForSave(enabled = true, originalRaw = null))
    }
}
