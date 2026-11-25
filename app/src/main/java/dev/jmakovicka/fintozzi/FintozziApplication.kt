package dev.jmakovicka.fintozzi

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import dev.jmakovicka.fintozzi.data.backup.AutoBackupScheduler
import dev.jmakovicka.fintozzi.data.preferences.AppPreferencesStore
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledExecutionMode
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledTransactionScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class FintozziApplication : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var appPreferencesStore: AppPreferencesStore

    @Inject
    lateinit var autoBackupScheduler: AutoBackupScheduler

    @Inject
    lateinit var scheduledTransactionScheduler: ScheduledTransactionScheduler

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        applicationScope.launch {
            try {
                val settings = appPreferencesStore.loadAutoBackupSettings()
                autoBackupScheduler.syncSchedule(
                    settings = settings,
                    replaceExisting = false,
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                // Keep app startup resilient; schedule will be re-synced when Preferences opens.
            }
            try {
                scheduledTransactionScheduler.enqueueImmediateSync(ScheduledExecutionMode.NORMAL)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                // Keep app startup resilient; WorkManager will retry on next launch or edit.
            }
        }
    }
}
