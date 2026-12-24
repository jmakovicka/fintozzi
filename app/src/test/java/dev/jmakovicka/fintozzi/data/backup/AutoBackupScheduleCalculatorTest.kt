package dev.jmakovicka.fintozzi.data.backup

import dev.jmakovicka.fintozzi.data.preferences.AutoBackupFailureNotice
import dev.jmakovicka.fintozzi.data.preferences.AutoBackupRunOutcome
import dev.jmakovicka.fintozzi.data.preferences.AutoBackupStartupNotice
import dev.jmakovicka.fintozzi.data.preferences.AutoBackupTime
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

class AutoBackupScheduleCalculatorTest {

    private val utc = TimeZone.UTC

    @Test
    fun `initial delay schedules later today when target time is in the future`() {
        val now = LocalDateTime(LocalDate(2026, 11, 25), LocalTime(4, 30)).toInstant(utc)
        val delay = AutoBackupScheduleCalculator.computeInitialDelayMillis(
            targetTime = AutoBackupTime(6, 0),
            now = now,
            timeZone = utc,
        )
        assertEquals((1.hours + 30.minutes).inWholeMilliseconds, delay)
    }

    @Test
    fun `initial delay rolls over to tomorrow when target time has already passed`() {
        val now = LocalDateTime(LocalDate(2026, 11, 25), LocalTime(20, 15)).toInstant(utc)
        val delay = AutoBackupScheduleCalculator.computeInitialDelayMillis(
            targetTime = AutoBackupTime(6, 0),
            now = now,
            timeZone = utc,
        )
        assertEquals((9.hours + 45.minutes).inWholeMilliseconds, delay)
    }

    @Test
    fun `initial delay rolls over to tomorrow when now equals target time`() {
        val now = LocalDateTime(LocalDate(2026, 11, 25), LocalTime(6, 0)).toInstant(utc)
        val delay = AutoBackupScheduleCalculator.computeInitialDelayMillis(
            targetTime = AutoBackupTime(6, 0),
            now = now,
            timeZone = utc,
        )
        assertEquals(24.hours.inWholeMilliseconds, delay)
    }

    @Test
    fun `initial delay respects daylight saving spring-forward transition`() {
        val prague = TimeZone.of("Europe/Prague")
        // 2026-03-29 springs forward from 02:00 CET to 03:00 CEST (23-hour day)
        val now = LocalDateTime(LocalDate(2026, 3, 28), LocalTime(6, 0)).toInstant(prague)
        val delay = AutoBackupScheduleCalculator.computeInitialDelayMillis(
            targetTime = AutoBackupTime(6, 0),
            now = now,
            timeZone = prague,
        )
        assertEquals(23.hours.inWholeMilliseconds, delay)
    }

    @Test
    fun `post-run next instant stays anchored to preset time after delayed execution`() {
        val target = AutoBackupTime(6, 0)
        val delayedRun = LocalDateTime(LocalDate(2026, 12, 1), LocalTime(6, 35, 39)).toInstant(utc)
        val next = AutoBackupScheduleCalculator.computeNextRunInstant(
            targetTime = target,
            now = delayedRun,
            timeZone = utc,
            minDelayMillis = AutoBackupScheduleCalculator.POST_RUN_MIN_GAP_MILLIS,
        )
        assertEquals(
            LocalDateTime(LocalDate(2026, 12, 2), LocalTime(6, 0)).toInstant(utc),
            next,
        )
    }

    @Test
    fun `post-run next instant rolls over to tomorrow when run completes shortly before target time`() {
        val target = AutoBackupTime(6, 0)
        // E.g. NTP clock adjustment or delayed catch-up run finishing 20 minutes before 06:00
        val earlyRun = LocalDateTime(LocalDate(2026, 12, 2), LocalTime(5, 40)).toInstant(utc)
        val next = AutoBackupScheduleCalculator.computeNextRunInstant(
            targetTime = target,
            now = earlyRun,
            timeZone = utc,
            minDelayMillis = AutoBackupScheduleCalculator.POST_RUN_MIN_GAP_MILLIS,
        )
        assertEquals(
            LocalDateTime(LocalDate(2026, 12, 3), LocalTime(6, 0)).toInstant(utc),
            next,
        )
    }

    @Test
    fun `post-run next instant targets today when catch-up run finishes well before target time`() {
        val target = AutoBackupTime(6, 0)
        val catchUpRun = LocalDateTime(LocalDate(2026, 12, 2), LocalTime(3, 30)).toInstant(utc)
        val next = AutoBackupScheduleCalculator.computeNextRunInstant(
            targetTime = target,
            now = catchUpRun,
            timeZone = utc,
            minDelayMillis = AutoBackupScheduleCalculator.POST_RUN_MIN_GAP_MILLIS,
        )
        assertEquals(
            LocalDateTime(LocalDate(2026, 12, 2), LocalTime(6, 0)).toInstant(utc),
            next,
        )
    }

    @Test
    fun `post-run next instant respects daylight saving fall-back transition`() {
        val prague = TimeZone.of("Europe/Prague")
        // 2026-10-25 falls back from 03:00 CEST to 02:00 CET (25-hour day)
        val delayedRun = LocalDateTime(LocalDate(2026, 10, 24), LocalTime(6, 20)).toInstant(prague)
        val next = AutoBackupScheduleCalculator.computeNextRunInstant(
            targetTime = AutoBackupTime(6, 0),
            now = delayedRun,
            timeZone = prague,
            minDelayMillis = AutoBackupScheduleCalculator.POST_RUN_MIN_GAP_MILLIS,
        )
        assertEquals(
            LocalDateTime(LocalDate(2026, 10, 25), LocalTime(6, 0)).toInstant(prague),
            next,
        )
    }

    @Test
    fun `shouldResyncExistingSchedule returns true when existing work has drifted`() {
        val now = LocalDateTime(LocalDate(2026, 12, 24), LocalTime(8, 41)).toInstant(utc)
        val driftedNextRun = LocalDateTime(LocalDate(2026, 12, 25), LocalTime(10, 16))
            .toInstant(utc)
            .toEpochMilliseconds()

        assertTrue(
            AutoBackupScheduleCalculator.shouldResyncExistingSchedule(
                scheduledNextRunMillis = driftedNextRun,
                targetTime = AutoBackupTime(6, 0),
                now = now,
                timeZone = utc,
            ),
        )
    }

    @Test
    fun `shouldResyncExistingSchedule returns false when schedule already matches target time`() {
        val now = LocalDateTime(LocalDate(2026, 12, 24), LocalTime(8, 41)).toInstant(utc)
        val alignedNextRun = LocalDateTime(LocalDate(2026, 12, 25), LocalTime(6, 0, 15))
            .toInstant(utc)
            .toEpochMilliseconds()

        assertFalse(
            AutoBackupScheduleCalculator.shouldResyncExistingSchedule(
                scheduledNextRunMillis = alignedNextRun,
                targetTime = AutoBackupTime(6, 0),
                now = now,
                timeZone = utc,
            ),
        )
    }

    @Test
    fun `shouldResyncExistingSchedule returns false when scheduled work is already due`() {
        val now = LocalDateTime(LocalDate(2026, 12, 25), LocalTime(6, 5)).toInstant(utc)
        val overdueRun = LocalDateTime(LocalDate(2026, 12, 25), LocalTime(6, 0))
            .toInstant(utc)
            .toEpochMilliseconds()

        assertFalse(
            AutoBackupScheduleCalculator.shouldResyncExistingSchedule(
                scheduledNextRunMillis = overdueRun,
                targetTime = AutoBackupTime(6, 0),
                now = now,
                timeZone = utc,
            ),
        )
    }

    @Test
    fun `shouldResyncExistingSchedule preserves tomorrow anchor when post-run skipped imminent window`() {
        val now = LocalDateTime(LocalDate(2026, 12, 25), LocalTime(5, 45)).toInstant(utc)
        val tomorrowRun = LocalDateTime(LocalDate(2026, 12, 26), LocalTime(6, 0))
            .toInstant(utc)
            .toEpochMilliseconds()

        assertFalse(
            AutoBackupScheduleCalculator.shouldResyncExistingSchedule(
                scheduledNextRunMillis = tomorrowRun,
                targetTime = AutoBackupTime(6, 0),
                now = now,
                timeZone = utc,
            ),
        )
    }

    @Test
    fun `shouldResyncExistingSchedule returns false when next schedule time is unknown`() {
        val now = LocalDateTime(LocalDate(2026, 12, 24), LocalTime(8, 41)).toInstant(utc)
        assertFalse(
            AutoBackupScheduleCalculator.shouldResyncExistingSchedule(
                scheduledNextRunMillis = Long.MAX_VALUE,
                targetTime = AutoBackupTime(6, 0),
                now = now,
                timeZone = utc,
            ),
        )
    }

    @Test
    fun `startup notice shows failure when enabled with warning on and pending failure`() {
        val failure = AutoBackupFailureNotice(
            errorMessage = "Folder unavailable",
            timestampMillis = 1_000L,
        )
        val decision = AutoBackupScheduleCalculator.evaluateStartupNotice(
            autoBackupEnabled = true,
            warningEnabled = true,
            pendingFailure = failure,
            reminderEnabled = true,
            lastReminderCheckMillis = 0L,
            nowMillis = 5_000L,
        )
        assertEquals(AutoBackupStartupNotice.LastRunFailed(failure), decision.notice)
        assertTrue(decision.shouldClearPendingFailure)
        assertNull(decision.updatedReminderCheckMillis)
    }

    @Test
    fun `startup notice suppresses failure when warning preference is disabled`() {
        val failure = AutoBackupFailureNotice(
            errorMessage = "Folder unavailable",
            timestampMillis = 1_000L,
        )
        val decision = AutoBackupScheduleCalculator.evaluateStartupNotice(
            autoBackupEnabled = true,
            warningEnabled = false,
            pendingFailure = failure,
            reminderEnabled = true,
            lastReminderCheckMillis = 0L,
            nowMillis = 5_000L,
        )
        assertEquals(AutoBackupStartupNotice.None, decision.notice)
        assertFalse(decision.shouldClearPendingFailure)
    }

    @Test
    fun `startup notice initializes reminder timestamp on first launch without nagging`() {
        val decision = AutoBackupScheduleCalculator.evaluateStartupNotice(
            autoBackupEnabled = false,
            warningEnabled = true,
            pendingFailure = null,
            reminderEnabled = true,
            lastReminderCheckMillis = 0L,
            nowMillis = 10_000L,
        )
        assertEquals(AutoBackupStartupNotice.None, decision.notice)
        assertEquals(10_000L, decision.updatedReminderCheckMillis)
    }

    @Test
    fun `startup notice stays silent before reminder interval elapses`() {
        val interval = AutoBackupScheduleCalculator.REMINDER_INTERVAL_MILLIS
        val decision = AutoBackupScheduleCalculator.evaluateStartupNotice(
            autoBackupEnabled = false,
            warningEnabled = true,
            pendingFailure = null,
            reminderEnabled = true,
            lastReminderCheckMillis = 1_000L,
            nowMillis = 1_000L + interval - 1L,
        )
        assertEquals(AutoBackupStartupNotice.None, decision.notice)
        assertNull(decision.updatedReminderCheckMillis)
    }

    @Test
    fun `startup notice emits reminder once interval has elapsed`() {
        val interval = AutoBackupScheduleCalculator.REMINDER_INTERVAL_MILLIS
        val now = 1_000L + interval
        val decision = AutoBackupScheduleCalculator.evaluateStartupNotice(
            autoBackupEnabled = false,
            warningEnabled = true,
            pendingFailure = null,
            reminderEnabled = true,
            lastReminderCheckMillis = 1_000L,
            nowMillis = now,
        )
        assertEquals(AutoBackupStartupNotice.EnableReminder, decision.notice)
        assertEquals(now, decision.updatedReminderCheckMillis)
    }

    @Test
    fun `startup notice stays silent when reminder preference is disabled`() {
        val decision = AutoBackupScheduleCalculator.evaluateStartupNotice(
            autoBackupEnabled = false,
            warningEnabled = true,
            pendingFailure = null,
            reminderEnabled = false,
            lastReminderCheckMillis = 1_000L,
            nowMillis = 1_000L + AutoBackupScheduleCalculator.REMINDER_INTERVAL_MILLIS * 2,
        )
        assertEquals(AutoBackupStartupNotice.None, decision.notice)
        assertNull(decision.updatedReminderCheckMillis)
    }

    @Test
    fun `AutoBackupTime storage encoding round-trips and falls back on invalid values`() {
        assertEquals(600, AutoBackupTime.DEFAULT.toStorageValue())
        assertEquals("06:00", AutoBackupTime.DEFAULT.format24Hour())
        assertEquals(AutoBackupTime(23, 45), AutoBackupTime.fromStorageValue(2345))
        assertEquals(AutoBackupTime(0, 5), AutoBackupTime.fromStorageValue(5))
        assertEquals(AutoBackupTime.DEFAULT, AutoBackupTime.fromStorageValue(-1))
        assertEquals(AutoBackupTime.DEFAULT, AutoBackupTime.fromStorageValue(2599))
        assertEquals(AutoBackupRunOutcome.SKIPPED_UNCHANGED, AutoBackupRunOutcome.fromStorageKey("skipped_unchanged"))
        assertNull(AutoBackupRunOutcome.fromStorageKey("unknown"))
    }
}
