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
import kotlin.time.Instant

object AutoBackupScheduleCalculator {

    const val REPEAT_INTERVAL_HOURS: Long = 24L
    const val REMINDER_INTERVAL_MILLIS: Long = 7L * 24L * 60L * 60L * 1000L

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
        val nowLocal = now.toLocalDateTime(timeZone)
        val desiredLocalTime = LocalTime(hour = targetTime.hour, minute = targetTime.minute)
        var candidate = LocalDateTime(nowLocal.date, desiredLocalTime).toInstant(timeZone)
        if (candidate <= now) {
            val tomorrow = nowLocal.date.plus(1, DateTimeUnit.DAY)
            candidate = LocalDateTime(tomorrow, desiredLocalTime).toInstant(timeZone)
        }
        return (candidate - now).inWholeMilliseconds.coerceAtLeast(0L)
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
