package dev.jmakovicka.fintozzi.data.backup

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkRequest
import androidx.work.await
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.jmakovicka.fintozzi.data.common.getWorkManagerOrNull
import dev.jmakovicka.fintozzi.data.preferences.AutoBackupSettings
import dev.jmakovicka.fintozzi.data.preferences.AutoBackupTime
import kotlinx.coroutines.flow.first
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
     * scheduled time so the new target time takes effect immediately. Pass `false` on app startup
     * or when opening Preferences so an aligned or currently-due schedule is preserved, while a
     * missing or drifted schedule is re-anchored to [AutoBackupSettings.time].
     */
    suspend fun syncSchedule(
        settings: AutoBackupSettings,
        replaceExisting: Boolean,
        now: Instant = Clock.System.now(),
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
    ) {
        if (!settings.enabled || !settings.hasFolder) {
            cancel()
            return
        }
        scheduleDaily(
            time = settings.time,
            replaceExisting = replaceExisting,
            now = now,
            timeZone = timeZone,
        )
    }

    suspend fun scheduleDaily(
        time: AutoBackupTime,
        replaceExisting: Boolean = true,
        now: Instant = Clock.System.now(),
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
    ) {
        val workManager = context.getWorkManagerOrNull() ?: return
        val nextRunMillis = AutoBackupScheduleCalculator.computeNextRunInstant(
            targetTime = time,
            now = now,
            timeZone = timeZone,
        ).toEpochMilliseconds()

        if (replaceExisting) {
            val request = buildPeriodicRequest(nextRunMillis)
            workManager.enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            ).await()
            return
        }

        val existingWork = workManager
            .getWorkInfosForUniqueWorkFlow(UNIQUE_WORK_NAME)
            .first()
            .firstOrNull { !it.state.isFinished }

        if (existingWork == null) {
            val request = buildPeriodicRequest(nextRunMillis)
            workManager.enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            ).await()
            return
        }

        if (existingWork.state != WorkInfo.State.ENQUEUED || existingWork.runAttemptCount > 0) {
            return
        }

        val needsResync = AutoBackupScheduleCalculator.shouldResyncExistingSchedule(
            scheduledNextRunMillis = existingWork.nextScheduleTimeMillis,
            targetTime = time,
            now = now,
            timeZone = timeZone,
        )
        if (needsResync) {
            val request = buildPeriodicRequest(nextRunMillis)
            workManager.enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            ).await()
        }
    }

    /**
     * Re-anchors the active periodic auto-backup job to the next wall-clock occurrence of [time]
     * after a run finishes. Uses [ExistingPeriodicWorkPolicy.UPDATE] with
     * `setNextScheduleTimeOverride` so the currently running worker is not cancelled and OS
     * Doze/JobScheduler delays cannot accumulate drift across days.
     */
    suspend fun scheduleNextRunAfterExecution(
        time: AutoBackupTime,
        now: Instant = Clock.System.now(),
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
    ) {
        val workManager = context.getWorkManagerOrNull() ?: return
        val nextRunMillis = AutoBackupScheduleCalculator.computeNextRunInstant(
            targetTime = time,
            now = now,
            timeZone = timeZone,
            minDelayMillis = AutoBackupScheduleCalculator.POST_RUN_MIN_GAP_MILLIS,
        ).toEpochMilliseconds()
        val request = buildPeriodicRequest(nextRunMillis)
        workManager.enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        ).await()
    }

    fun cancel() {
        context.getWorkManagerOrNull()?.cancelUniqueWork(UNIQUE_WORK_NAME)
    }

    private fun buildPeriodicRequest(nextScheduleTimeOverrideMillis: Long) =
        PeriodicWorkRequestBuilder<AutoBackupWorker>(
            repeatInterval = AutoBackupScheduleCalculator.REPEAT_INTERVAL_HOURS,
            repeatIntervalTimeUnit = TimeUnit.HOURS,
        )
            .setNextScheduleTimeOverride(nextScheduleTimeOverrideMillis)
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
