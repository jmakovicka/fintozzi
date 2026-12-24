package dev.jmakovicka.fintozzi.data.backup

import dev.jmakovicka.fintozzi.data.preferences.AutoBackupFailureNotice
import dev.jmakovicka.fintozzi.data.preferences.AutoBackupStartupNotice
import dev.jmakovicka.fintozzi.data.preferences.AutoBackupTime
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.math.abs
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

object AutoBackupScheduleCalculator {

    const val REPEAT_INTERVAL_HOURS: Long = 24L
    const val REMINDER_INTERVAL_MILLIS: Long = 7L * 24L * 60L * 60L * 1000L
    const val POST_RUN_MIN_GAP_MILLIS: Long = 60L * 60L * 1000L
    const val SCHEDULE_DRIFT_TOLERANCE_MILLIS: Long = 60L * 1000L

    /**
     * Computes the next [Instant] at which [targetTime] occurs in [timeZone] strictly after [now]
     * and at least [minDelayMillis] from [now].
     *
     * Pass [minDelayMillis] = `0L` when scheduling from an explicit user setting so a target time
     * later today runs today. Pass [POST_RUN_MIN_GAP_MILLIS] when re-anchoring immediately after a
     * completed worker run so minor backward clock adjustments or delayed catch-up runs shortly
     * before [targetTime] roll over to the following day instead of triggering back-to-back runs.
     */
    fun computeNextRunInstant(
        targetTime: AutoBackupTime,
        now: Instant,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
        minDelayMillis: Long = 0L,
    ): Instant {
        val earliestAllowed = now + minDelayMillis.coerceAtLeast(0L).milliseconds
        val nowLocal = now.toLocalDateTime(timeZone)
        val desiredLocalTime = LocalTime(hour = targetTime.hour, minute = targetTime.minute)
        var date = nowLocal.date
        var candidate = LocalDateTime(date, desiredLocalTime).toInstant(timeZone)
        while (candidate <= now || candidate < earliestAllowed) {
            date = date.plus(1, DateTimeUnit.DAY)
            candidate = LocalDateTime(date, desiredLocalTime).toInstant(timeZone)
        }
        return candidate
    }

    /**
     * Computes the delay in milliseconds from [now] until the next occurrence of [targetTime]
     * in [timeZone]. If [targetTime] has already passed (or equals [now]) today, schedules for
     * tomorrow at [targetTime].
     */
    fun computeInitialDelayMillis(
        targetTime: AutoBackupTime,
        now: Instant,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
    ): Long {
        val nextRun = computeNextRunInstant(
            targetTime = targetTime,
            now = now,
            timeZone = timeZone,
        )
        return (nextRun - now).inWholeMilliseconds.coerceAtLeast(0L)
    }

    /**
     * Returns `true` when an already-enqueued periodic job's [scheduledNextRunMillis] has drifted
     * away from the expected wall-clock [targetTime] (for example due to legacy periodic drift,
     * timezone changes, or DST transitions) and should be updated to re-anchor to [targetTime].
     *
     * Returns `false` when the job is already due or overdue (so an imminent run is not pushed to
     * tomorrow), when its next run time is unknown (`Long.MAX_VALUE`), or when it already aligns
     * with [targetTime] (including when a recent run intentionally skipped an imminent occurrence
     * within [POST_RUN_MIN_GAP_MILLIS]).
     */
    fun shouldResyncExistingSchedule(
        scheduledNextRunMillis: Long,
        targetTime: AutoBackupTime,
        now: Instant,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
        toleranceMillis: Long = SCHEDULE_DRIFT_TOLERANCE_MILLIS,
    ): Boolean {
        if (scheduledNextRunMillis == Long.MAX_VALUE) return false
        if (scheduledNextRunMillis <= now.toEpochMilliseconds()) return false

        val expectedNext = computeNextRunInstant(
            targetTime = targetTime,
            now = now,
            timeZone = timeZone,
        )
        if (abs(scheduledNextRunMillis - expectedNext.toEpochMilliseconds()) <= toleranceMillis) {
            return false
        }

        if ((expectedNext - now).inWholeMilliseconds < POST_RUN_MIN_GAP_MILLIS) {
            val expectedFollowingDay = computeNextRunInstant(
                targetTime = targetTime,
                now = expectedNext,
                timeZone = timeZone,
            )
            if (
                abs(scheduledNextRunMillis - expectedFollowingDay.toEpochMilliseconds()) <=
                toleranceMillis
            ) {
                return false
            }
        }

        return true
    }

    /**
     * Evaluates whether an in-app notice should be shown on launch, mirroring Financisto's
     * `IntegrityCheckAutobackup` (failure warning when enabled; 7-day reminder when disabled).
     */
    fun evaluateStartupNotice(
        autoBackupEnabled: Boolean,
        warningEnabled: Boolean,
        pendingFailure: AutoBackupFailureNotice?,
        reminderEnabled: Boolean,
        lastReminderCheckMillis: Long,
        nowMillis: Long,
        reminderIntervalMillis: Long = REMINDER_INTERVAL_MILLIS,
    ): StartupNoticeDecision {
        if (autoBackupEnabled) {
            if (warningEnabled && pendingFailure != null) {
                return StartupNoticeDecision(
                    notice = AutoBackupStartupNotice.LastRunFailed(pendingFailure),
                    shouldClearPendingFailure = true,
                    updatedReminderCheckMillis = null,
                )
            }
            return StartupNoticeDecision(
                notice = AutoBackupStartupNotice.None,
                shouldClearPendingFailure = false,
                updatedReminderCheckMillis = null,
            )
        }

        if (!reminderEnabled) {
            return StartupNoticeDecision(
                notice = AutoBackupStartupNotice.None,
                shouldClearPendingFailure = false,
                updatedReminderCheckMillis = null,
            )
        }

        if (lastReminderCheckMillis <= 0L) {
            return StartupNoticeDecision(
                notice = AutoBackupStartupNotice.None,
                shouldClearPendingFailure = false,
                updatedReminderCheckMillis = nowMillis,
            )
        }

        if (nowMillis - lastReminderCheckMillis >= reminderIntervalMillis) {
            return StartupNoticeDecision(
                notice = AutoBackupStartupNotice.EnableReminder,
                shouldClearPendingFailure = false,
                updatedReminderCheckMillis = nowMillis,
            )
        }

        return StartupNoticeDecision(
            notice = AutoBackupStartupNotice.None,
            shouldClearPendingFailure = false,
            updatedReminderCheckMillis = null,
        )
    }
}

data class StartupNoticeDecision(
    val notice: AutoBackupStartupNotice,
    val shouldClearPendingFailure: Boolean,
    val updatedReminderCheckMillis: Long?,
)
