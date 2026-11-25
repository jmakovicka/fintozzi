package dev.jmakovicka.fintozzi.data.backup

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.jmakovicka.fintozzi.data.common.getWorkManagerOrNull
import dev.jmakovicka.fintozzi.data.preferences.AutoBackupSettings
import dev.jmakovicka.fintozzi.data.preferences.AutoBackupTime
import kotlinx.datetime.TimeZone
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock
import kotlin.time.Instant

@Singleton
class AutoBackupScheduler @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {

    /**
     * Synchronizes WorkManager's periodic auto-backup job with [settings].
     *
     * Pass [replaceExisting] = `true` when the user explicitly toggles auto-backup or changes the
     * scheduled time so the new initial delay takes effect immediately. Pass `false` on app
     * startup so an already-enqueued periodic schedule is preserved without resetting its timer.
     */
    fun syncSchedule(
        settings: AutoBackupSettings,
        replaceExisting: Boolean,
        now: Instant = Clock.System.now(),
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
    ) {
        val workManager = context.getWorkManagerOrNull() ?: return
        if (!settings.enabled || !settings.hasFolder) {
            workManager.cancelUniqueWork(UNIQUE_WORK_NAME)
            return
        }

        val initialDelayMillis = AutoBackupScheduleCalculator.computeInitialDelayMillis(
            targetTime = settings.time,
            now = now,
            timeZone = timeZone,
        )
        val request = buildPeriodicRequest(initialDelayMillis)
        val policy = if (replaceExisting) {
            ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE
        } else {
            ExistingPeriodicWorkPolicy.KEEP
        }
        workManager.enqueueUniquePeriodicWork(UNIQUE_WORK_NAME, policy, request)
    }

    fun scheduleDaily(
        time: AutoBackupTime,
        replaceExisting: Boolean = true,
        now: Instant = Clock.System.now(),
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
    ) {
        val initialDelayMillis = AutoBackupScheduleCalculator.computeInitialDelayMillis(
            targetTime = time,
            now = now,
            timeZone = timeZone,
        )
        val request = buildPeriodicRequest(initialDelayMillis)
        val policy = if (replaceExisting) {
            ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE
        } else {
            ExistingPeriodicWorkPolicy.KEEP
        }
        val workManager = context.getWorkManagerOrNull() ?: return
        workManager.enqueueUniquePeriodicWork(UNIQUE_WORK_NAME, policy, request)
    }

    fun cancel() {
        context.getWorkManagerOrNull()?.cancelUniqueWork(UNIQUE_WORK_NAME)
    }

    private fun buildPeriodicRequest(initialDelayMillis: Long) =
        PeriodicWorkRequestBuilder<AutoBackupWorker>(
            repeatInterval = AutoBackupScheduleCalculator.REPEAT_INTERVAL_HOURS,
            repeatIntervalTimeUnit = TimeUnit.HOURS,
        )
            .setInitialDelay(initialDelayMillis, TimeUnit.MILLISECONDS)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                WorkRequest.MIN_BACKOFF_MILLIS,
                TimeUnit.MILLISECONDS,
            )
            .addTag(WORK_TAG)
            .build()

    companion object {
        const val UNIQUE_WORK_NAME = "fintozzi_daily_auto_backup"
        const val WORK_TAG = "auto_backup"
    }
}
