package dev.jmakovicka.fintozzi.data.common

import android.content.Context
import androidx.work.Configuration
import androidx.work.WorkManager

/**
 * Returns the [WorkManager] instance when WorkManager is already initialized or the host
 * application supports on-demand initialization via [Configuration.Provider] (such as
 * `FintozziApplication`).
 *
 * Returns `null` when `WorkManagerInitializer` is disabled and the application does not implement
 * [Configuration.Provider] (for example, `HiltTestApplication` in instrumented tests).
 */
internal fun Context.getWorkManagerOrNull(): WorkManager? {
    val appContext = applicationContext ?: this
    if (!WorkManager.isInitialized() && appContext !is Configuration.Provider) {
        return null
    }
    return runCatching { WorkManager.getInstance(appContext) }.getOrNull()
}
