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
