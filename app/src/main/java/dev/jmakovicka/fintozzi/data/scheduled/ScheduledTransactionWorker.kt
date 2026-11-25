package dev.jmakovicka.fintozzi.data.scheduled

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dev.jmakovicka.fintozzi.data.repository.ScheduledTransactionRepository
import kotlinx.coroutines.CancellationException

/**
 * WorkManager worker that posts all due scheduled transactions, notifies the user when enabled,
 * and schedules the next wake-up for any remaining future occurrences.
 */
@HiltWorker
class ScheduledTransactionWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val scheduledTransactionRepository: ScheduledTransactionRepository,
    private val scheduledTransactionNotifier: ScheduledTransactionNotifier,
    private val scheduledTransactionScheduler: ScheduledTransactionScheduler,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val mode = inputData.getString(KEY_EXECUTION_MODE)
            ?.let { raw -> runCatching { ScheduledExecutionMode.valueOf(raw) }.getOrNull() }
            ?: ScheduledExecutionMode.NORMAL

        return try {
            val report = scheduledTransactionRepository.executeDueScheduledTransactions(mode = mode)
            scheduledTransactionNotifier.notifyExecutionReport(report)
            scheduledTransactionScheduler.scheduleNext(report.nextWakeUpInstant)
            Result.success()
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "Scheduled transaction execution attempt $runAttemptCount failed", e)
            if (runAttemptCount < MAX_RETRY_ATTEMPTS) {
                Result.retry()
            } else {
                // Return success on exhausted retries so PeriodicWorkRequest is not cancelled.
                Result.success()
            }
        }
    }

    companion object {
        const val KEY_EXECUTION_MODE = "execution_mode"
        private const val TAG = "ScheduledTxWorker"
        private const val MAX_RETRY_ATTEMPTS = 2
    }
}
