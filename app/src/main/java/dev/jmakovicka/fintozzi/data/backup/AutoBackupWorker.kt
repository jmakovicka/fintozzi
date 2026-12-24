package dev.jmakovicka.fintozzi.data.backup

import android.content.Context
import android.util.Log
import androidx.core.net.toUri
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dev.jmakovicka.fintozzi.data.preferences.AppPreferencesStore
import dev.jmakovicka.fintozzi.data.preferences.AutoBackupRunOutcome
import dev.jmakovicka.fintozzi.data.preferences.AutoBackupTime
import dev.jmakovicka.fintozzi.data.repository.AutoBackupExecutionResult
import dev.jmakovicka.fintozzi.data.repository.AutoBackupFolderUnavailableException
import dev.jmakovicka.fintozzi.data.repository.BackupRepository
import kotlinx.coroutines.CancellationException

@HiltWorker
class AutoBackupWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val appPreferencesStore: AppPreferencesStore,
    private val backupRepository: BackupRepository,
    private val autoBackupScheduler: AutoBackupScheduler,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val settings = appPreferencesStore.loadAutoBackupSettings(forceReload = true)
        if (!settings.enabled) {
            return Result.success()
        }

        val folderUriString = settings.folderUri
        var shouldReanchor = true
        val workResult = if (folderUriString.isNullOrBlank()) {
            appPreferencesStore.recordAutoBackupFailure(
                errorMessage = "No backup folder configured.",
            )
            // Keep periodic work active for future runs once the user selects a folder.
            Result.success()
        } else {
            try {
                val result = backupRepository.runAutoBackup(
                    folderUri = folderUriString.toUri(),
                    recordedLastBackupUri = settings.lastBackupFileUri,
                )
                when (result) {
                    is AutoBackupExecutionResult.Saved -> {
                        appPreferencesStore.recordAutoBackupSuccess(
                            outcome = AutoBackupRunOutcome.SAVED,
                            fileName = result.fileName,
                            fileUri = result.fileUri,
                        )
                        Log.i(TAG, "Auto-backup saved: ${result.fileName}")
                    }
                    is AutoBackupExecutionResult.SkippedUnchanged -> {
                        appPreferencesStore.recordAutoBackupSuccess(
                            outcome = AutoBackupRunOutcome.SKIPPED_UNCHANGED,
                            fileName = result.existingFileName,
                            fileUri = result.existingFileUri,
                        )
                        Log.i(TAG, "Auto-backup skipped (identical to ${result.existingFileName})")
                    }
                }
                Result.success()
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: AutoBackupFolderUnavailableException) {
                Log.w(TAG, "Auto-backup folder unavailable", e)
                appPreferencesStore.recordAutoBackupFailure(
                    errorMessage = e.localizedMessage ?: "Backup folder is unavailable.",
                )
                Result.success()
            } catch (e: SecurityException) {
                Log.w(TAG, "Auto-backup permission denied", e)
                appPreferencesStore.recordAutoBackupFailure(
                    errorMessage = e.localizedMessage
                        ?: "Permission to access backup folder was revoked.",
                )
                Result.success()
            } catch (e: Exception) {
                Log.w(TAG, "Auto-backup attempt $runAttemptCount failed", e)
                if (runAttemptCount < MAX_TRANSIENT_RETRIES) {
                    shouldReanchor = false
                    Result.retry()
                } else {
                    appPreferencesStore.recordAutoBackupFailure(
                        errorMessage = e.localizedMessage ?: e.javaClass.simpleName,
                    )
                    // Return success after recording the failure so WorkManager does NOT terminate
                    // the periodic schedule permanently.
                    Result.success()
                }
            }
        }

        if (shouldReanchor) {
            // Re-read settings in case the user changed the scheduled time or disabled
            // auto-backup while this run was in progress.
            val latestSettings = try {
                appPreferencesStore.loadAutoBackupSettings(forceReload = true)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                settings
            }
            if (latestSettings.enabled) {
                reanchorNextRun(latestSettings.time)
            }
        }

        return workResult
    }

    private suspend fun reanchorNextRun(time: AutoBackupTime) {
        try {
            autoBackupScheduler.scheduleNextRunAfterExecution(time)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "Failed to schedule next anchored auto-backup run", e)
        }
    }

    private companion object {
        const val TAG = "AutoBackupWorker"
        const val MAX_TRANSIENT_RETRIES = 2
    }
}
