package dev.jmakovicka.fintozzi.data.preferences

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.jmakovicka.fintozzi.data.backup.AutoBackupScheduleCalculator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppPreferencesStore @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val prefs: SharedPreferences by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    @Volatile
    private var isProviderLoaded: Boolean = false

    @Volatile
    private var isAutoBackupLoaded: Boolean = false

    private val _exchangeRateProvider = MutableStateFlow(ExchangeRateProvider.DEFAULT)
    val exchangeRateProvider: StateFlow<ExchangeRateProvider> = _exchangeRateProvider.asStateFlow()

    private val _autoBackupSettings = MutableStateFlow(AutoBackupSettings())
    val autoBackupSettings: StateFlow<AutoBackupSettings> = _autoBackupSettings.asStateFlow()

    suspend fun loadExchangeRateProvider(): ExchangeRateProvider {
        if (isProviderLoaded) return _exchangeRateProvider.value
        val loaded = withContext(Dispatchers.IO) {
            ExchangeRateProvider.fromStorageKey(
                prefs.getString(KEY_EXCHANGE_RATE_PROVIDER, null),
            )
        }
        if (!isProviderLoaded) {
            _exchangeRateProvider.value = loaded
            isProviderLoaded = true
        }
        return _exchangeRateProvider.value
    }

    fun setExchangeRateProvider(provider: ExchangeRateProvider) {
        isProviderLoaded = true
        _exchangeRateProvider.value = provider
        prefs.edit {
            putString(KEY_EXCHANGE_RATE_PROVIDER, provider.storageKey)
        }
    }

    suspend fun loadAutoBackupSettings(forceReload: Boolean = false): AutoBackupSettings {
        if (isAutoBackupLoaded && !forceReload) return _autoBackupSettings.value
        val loaded = withContext(Dispatchers.IO) {
            readAutoBackupSettingsFromPrefs()
        }
        if (!isAutoBackupLoaded || forceReload) {
            _autoBackupSettings.value = loaded
            isAutoBackupLoaded = true
        }
        return _autoBackupSettings.value
    }

    fun setAutoBackupFolder(uriString: String?, displayName: String?) {
        val current = ensureAutoBackupLoaded()
        val folderChanged = current.folderUri != uriString
        val updated = current.copy(
            folderUri = uriString,
            folderDisplayName = displayName,
            enabled = if (uriString.isNullOrBlank()) false else current.enabled,
            lastBackupFileUri = if (folderChanged) null else current.lastBackupFileUri,
            lastBackupFileName = if (folderChanged) null else current.lastBackupFileName,
        )
        _autoBackupSettings.value = updated
        prefs.edit {
            if (uriString.isNullOrBlank()) {
                remove(KEY_BACKUP_FOLDER_URI)
                remove(KEY_BACKUP_FOLDER_NAME)
                putBoolean(KEY_AUTO_BACKUP_ENABLED, false)
            } else {
                putString(KEY_BACKUP_FOLDER_URI, uriString)
                putString(KEY_BACKUP_FOLDER_NAME, displayName)
            }
            if (folderChanged) {
                remove(KEY_AUTO_BACKUP_LAST_FILE_URI)
                remove(KEY_AUTO_BACKUP_LAST_FILE_NAME)
            }
        }
    }

    fun setAutoBackupReminderEnabled(enabled: Boolean) {
        val updated = ensureAutoBackupLoaded().copy(reminderEnabled = enabled)
        _autoBackupSettings.value = updated
        prefs.edit {
            putBoolean(KEY_AUTO_BACKUP_REMINDER_ENABLED, enabled)
        }
    }

    fun setAutoBackupEnabled(enabled: Boolean) {
        val updated = ensureAutoBackupLoaded().copy(enabled = enabled)
        _autoBackupSettings.value = updated
        prefs.edit {
            putBoolean(KEY_AUTO_BACKUP_ENABLED, enabled)
            if (!enabled) {
                putBoolean(KEY_AUTO_BACKUP_FAILED_NOTIFY, false)
            }
        }
    }

    fun setAutoBackupTime(time: AutoBackupTime) {
        val updated = ensureAutoBackupLoaded().copy(time = time)
        _autoBackupSettings.value = updated
        prefs.edit {
            putInt(KEY_AUTO_BACKUP_TIME, time.toStorageValue())
        }
    }

    fun setAutoBackupWarningEnabled(enabled: Boolean) {
        val updated = ensureAutoBackupLoaded().copy(warningEnabled = enabled)
        _autoBackupSettings.value = updated
        prefs.edit {
            putBoolean(KEY_AUTO_BACKUP_WARNING_ENABLED, enabled)
            if (!enabled) {
                putBoolean(KEY_AUTO_BACKUP_FAILED_NOTIFY, false)
            }
        }
    }

    fun recordAutoBackupSuccess(
        outcome: AutoBackupRunOutcome,
        fileName: String,
        fileUri: String,
        timestampMillis: Long = System.currentTimeMillis(),
    ) {
        val updated = ensureAutoBackupLoaded().copy(
            lastRunTimestampMillis = timestampMillis,
            lastRunOutcome = outcome,
            lastBackupFileName = fileName,
            lastBackupFileUri = fileUri,
        )
        _autoBackupSettings.value = updated
        prefs.edit {
            putLong(KEY_AUTO_BACKUP_LAST_RUN_TIMESTAMP, timestampMillis)
            putString(KEY_AUTO_BACKUP_LAST_RUN_OUTCOME, outcome.storageKey)
            putString(KEY_AUTO_BACKUP_LAST_FILE_NAME, fileName)
            putString(KEY_AUTO_BACKUP_LAST_FILE_URI, fileUri)
            putBoolean(KEY_AUTO_BACKUP_FAILED_NOTIFY, false)
            remove(KEY_AUTO_BACKUP_FAILED_ERROR)
            remove(KEY_AUTO_BACKUP_FAILED_TIMESTAMP)
        }
    }

    fun recordAutoBackupFailure(
        errorMessage: String,
        timestampMillis: Long = System.currentTimeMillis(),
    ) {
        val current = ensureAutoBackupLoaded()
        val updated = current.copy(
            lastRunTimestampMillis = timestampMillis,
            lastRunOutcome = AutoBackupRunOutcome.FAILED,
        )
        _autoBackupSettings.value = updated
        prefs.edit {
            putLong(KEY_AUTO_BACKUP_LAST_RUN_TIMESTAMP, timestampMillis)
            putString(KEY_AUTO_BACKUP_LAST_RUN_OUTCOME, AutoBackupRunOutcome.FAILED.storageKey)
            putBoolean(KEY_AUTO_BACKUP_FAILED_NOTIFY, current.warningEnabled)
            putString(KEY_AUTO_BACKUP_FAILED_ERROR, errorMessage)
            putLong(KEY_AUTO_BACKUP_FAILED_TIMESTAMP, timestampMillis)
        }
    }

    suspend fun evaluateAndConsumeStartupNotice(
        nowMillis: Long = System.currentTimeMillis(),
    ): AutoBackupStartupNotice = withContext(Dispatchers.IO) {
        val settings = readAutoBackupSettingsFromPrefs()
        _autoBackupSettings.update { settings }
        isAutoBackupLoaded = true

        val pendingFailure = if (prefs.getBoolean(KEY_AUTO_BACKUP_FAILED_NOTIFY, false)) {
            AutoBackupFailureNotice(
                errorMessage = prefs.getString(KEY_AUTO_BACKUP_FAILED_ERROR, null).orEmpty(),
                timestampMillis = prefs.getLong(KEY_AUTO_BACKUP_FAILED_TIMESTAMP, nowMillis),
            )
        } else {
            null
        }
        val lastReminderCheck = prefs.getLong(KEY_AUTO_BACKUP_LAST_REMINDER_CHECK, 0L)

        val decision = AutoBackupScheduleCalculator.evaluateStartupNotice(
            autoBackupEnabled = settings.enabled,
            warningEnabled = settings.warningEnabled,
            pendingFailure = pendingFailure,
            reminderEnabled = settings.reminderEnabled,
            lastReminderCheckMillis = lastReminderCheck,
            nowMillis = nowMillis,
        )

        if (decision.shouldClearPendingFailure || decision.updatedReminderCheckMillis != null) {
            prefs.edit {
                if (decision.shouldClearPendingFailure) {
                    putBoolean(KEY_AUTO_BACKUP_FAILED_NOTIFY, false)
                }
                decision.updatedReminderCheckMillis?.let { updatedTs ->
                    putLong(KEY_AUTO_BACKUP_LAST_REMINDER_CHECK, updatedTs)
                }
            }
        }

        decision.notice
    }

    private fun ensureAutoBackupLoaded(): AutoBackupSettings {
        if (!isAutoBackupLoaded) {
            _autoBackupSettings.value = readAutoBackupSettingsFromPrefs()
            isAutoBackupLoaded = true
        }
        return _autoBackupSettings.value
    }

    private fun readAutoBackupSettingsFromPrefs(): AutoBackupSettings {
        val lastRunTs = prefs.getLong(KEY_AUTO_BACKUP_LAST_RUN_TIMESTAMP, 0L)
            .takeIf { it > 0L }
        return AutoBackupSettings(
            folderUri = prefs.getString(KEY_BACKUP_FOLDER_URI, null),
            folderDisplayName = prefs.getString(KEY_BACKUP_FOLDER_NAME, null),
            reminderEnabled = prefs.getBoolean(KEY_AUTO_BACKUP_REMINDER_ENABLED, true),
            enabled = prefs.getBoolean(KEY_AUTO_BACKUP_ENABLED, false),
            time = AutoBackupTime.fromStorageValue(
                prefs.getInt(KEY_AUTO_BACKUP_TIME, AutoBackupTime.DEFAULT.toStorageValue()),
            ),
            warningEnabled = prefs.getBoolean(KEY_AUTO_BACKUP_WARNING_ENABLED, true),
            lastRunTimestampMillis = lastRunTs,
            lastRunOutcome = AutoBackupRunOutcome.fromStorageKey(
                prefs.getString(KEY_AUTO_BACKUP_LAST_RUN_OUTCOME, null),
            ),
            lastBackupFileName = prefs.getString(KEY_AUTO_BACKUP_LAST_FILE_NAME, null),
            lastBackupFileUri = prefs.getString(KEY_AUTO_BACKUP_LAST_FILE_URI, null),
        )
    }

    private companion object {
        const val PREFS_NAME = "app_preferences"
        const val KEY_EXCHANGE_RATE_PROVIDER = "exchange_rate_provider"
        const val KEY_BACKUP_FOLDER_URI = "database_backup_folder_uri"
        const val KEY_BACKUP_FOLDER_NAME = "database_backup_folder_name"
        const val KEY_AUTO_BACKUP_REMINDER_ENABLED = "auto_backup_reminder_enabled"
        const val KEY_AUTO_BACKUP_ENABLED = "auto_backup_enabled"
        const val KEY_AUTO_BACKUP_TIME = "auto_backup_time"
        const val KEY_AUTO_BACKUP_WARNING_ENABLED = "auto_backup_warning_enabled"
        const val KEY_AUTO_BACKUP_LAST_RUN_TIMESTAMP = "auto_backup_last_run_timestamp"
        const val KEY_AUTO_BACKUP_LAST_RUN_OUTCOME = "auto_backup_last_run_outcome"
        const val KEY_AUTO_BACKUP_LAST_FILE_NAME = "auto_backup_last_file_name"
        const val KEY_AUTO_BACKUP_LAST_FILE_URI = "auto_backup_last_file_uri"
        const val KEY_AUTO_BACKUP_FAILED_NOTIFY = "auto_backup_failed_notify"
        const val KEY_AUTO_BACKUP_FAILED_ERROR = "auto_backup_failed_error"
        const val KEY_AUTO_BACKUP_FAILED_TIMESTAMP = "auto_backup_failed_timestamp"
        const val KEY_AUTO_BACKUP_LAST_REMINDER_CHECK = "auto_backup_last_reminder_check"
    }
}
