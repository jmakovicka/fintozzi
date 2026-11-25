package dev.jmakovicka.fintozzi.data.scheduled

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Schedules and maintains AndroidX WorkManager work for automatic scheduled-transaction posting.
 *
 * Uses standard WorkManager / JobScheduler scheduling (no exact alarms, no battery-optimization
 * exemptions, and automatic persistence across device reboots):
 * - [UNIQUE_IMMEDIATE_WORK_NAME] executes right away on app startup, backup restore, or after
 *   creating/editing/deleting a scheduled transaction.
 * - [UNIQUE_NEXT_WORK_NAME] is a targeted one-time wake-up delayed to the earliest upcoming
 *   scheduled occurrence across all active schedules.
 * - [UNIQUE_PERIODIC_WORK_NAME] is a low-frequency 12-hour safety net active only while at least
 *   one future scheduled transaction exists, protecting against clock/DST shifts.
 */
@Singleton
class ScheduledTransactionScheduler @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    /**
     * Enqueues an immediate background check to post any currently due scheduled transactions
     * and recalculate the next WorkManager wake-up delay.
     */
    fun enqueueImmediateSync(mode: ScheduledExecutionMode = ScheduledExecutionMode.NORMAL) {
        val workManager = getWorkManagerOrNull() ?: return
        val request = OneTimeWorkRequestBuilder<ScheduledTransactionWorker>()
            .setInputData(workDataOf(ScheduledTransactionWorker.KEY_EXECUTION_MODE to mode.name))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, RETRY_BACKOFF_MINUTES, TimeUnit.MINUTES)
            .addTag(WORK_TAG)
            .build()

        workManager.enqueueUniqueWork(
            UNIQUE_IMMEDIATE_WORK_NAME,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            request,
        )
    }

    /**
     * Schedules the next targeted wake-up and periodic safety net when [nextWakeUpInstant] is
     * non-null, or cancels background wake-ups when no upcoming scheduled transactions remain.
     */
    fun scheduleNext(
        nextWakeUpInstant: Instant?,
        now: Instant = Clock.System.now(),
    ) {
        val workManager = getWorkManagerOrNull() ?: return
        if (nextWakeUpInstant == null) {
            workManager.cancelUniqueWork(UNIQUE_NEXT_WORK_NAME)
            workManager.cancelUniqueWork(UNIQUE_PERIODIC_WORK_NAME)
            return
        }

        val delayMillis = (nextWakeUpInstant.toEpochMilliseconds() - now.toEpochMilliseconds())
            .coerceAtLeast(MIN_WAKEUP_DELAY_MILLIS)

        val nextRequest = OneTimeWorkRequestBuilder<ScheduledTransactionWorker>()
            .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
            .setInputData(
                workDataOf(
                    ScheduledTransactionWorker.KEY_EXECUTION_MODE to ScheduledExecutionMode.NORMAL.name,
                ),
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, RETRY_BACKOFF_MINUTES, TimeUnit.MINUTES)
            .addTag(WORK_TAG)
            .build()

        workManager.enqueueUniqueWork(
            UNIQUE_NEXT_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            nextRequest,
        )

        val periodicRequest = PeriodicWorkRequestBuilder<ScheduledTransactionWorker>(
            PERIODIC_SAFETY_NET_HOURS,
            TimeUnit.HOURS,
        )
            .setInitialDelay(PERIODIC_SAFETY_NET_HOURS, TimeUnit.HOURS)
            .setInputData(
                workDataOf(
                    ScheduledTransactionWorker.KEY_EXECUTION_MODE to ScheduledExecutionMode.NORMAL.name,
                ),
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, RETRY_BACKOFF_MINUTES, TimeUnit.MINUTES)
            .addTag(WORK_TAG)
            .build()

        workManager.enqueueUniquePeriodicWork(
            UNIQUE_PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            periodicRequest,
        )
    }

    private fun getWorkManagerOrNull(): WorkManager? {
        if (!WorkManager.isInitialized()) return null
        return runCatching { WorkManager.getInstance(context) }.getOrNull()
    }

    companion object {
        const val UNIQUE_IMMEDIATE_WORK_NAME = "fintozzi_scheduled_tx_immediate"
        const val UNIQUE_NEXT_WORK_NAME = "fintozzi_scheduled_tx_next"
        const val UNIQUE_PERIODIC_WORK_NAME = "fintozzi_scheduled_tx_periodic"
        const val WORK_TAG = "fintozzi_scheduled_transactions"
        private const val MIN_WAKEUP_DELAY_MILLIS = 1_000L
        private const val PERIODIC_SAFETY_NET_HOURS = 12L
        private const val RETRY_BACKOFF_MINUTES = 15L
    }
}
