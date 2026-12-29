package dev.jmakovicka.fintozzi.data.preferences

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.edit
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.jmakovicka.fintozzi.data.backup.AutoBackupScheduleCalculator
import dev.jmakovicka.fintozzi.data.currency.ExchangeRatePairHelper
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppPreferencesStore @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    data class NotificationTemplateSettings(
        val defaultStatus: TransactionStatus = TransactionStatus.PENDING,
        val saveBodyToNote: Boolean = true,
    )

    data class NotificationSpecializationSettings(
        val enabled: Boolean = false,
        val defaultStatus: TransactionStatus = TransactionStatus.PENDING,
    )

    private val prefs: SharedPreferences by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val autoBackupMutex = Mutex()
    private val notificationSettingsMutex = Mutex()
    private val notificationSpecializationMutex = Mutex()
    private val lastExchangeRatePairMutex = Mutex()
    private val filePickerLocationsMutex = Mutex()
    private val loadedSpecializationIds = mutableSetOf<String>()
    private val loadedFilePickerLocations = ConcurrentHashMap.newKeySet<FilePickerLocation>()
    private val cachedFilePickerInitialUris = ConcurrentHashMap<FilePickerLocation, String>()

    @Volatile
    private var isProviderLoaded: Boolean = false

    @Volatile
    private var isRateSourceLoaded: Boolean = false

    @Volatile
    private var isLastExchangeRatePairLoaded: Boolean = false

    @Volatile
    private var lastExchangeRatePair: Pair<CurrencyId, CurrencyId>? = null

    @Volatile
    private var isFirstDayOfWeekLoaded: Boolean = false

    @Volatile
    private var isFiscalYearStartLoaded: Boolean = false

    @Volatile
    private var isAutoBackupLoaded: Boolean = false

    @Volatile
    private var isNotificationSettingsLoaded: Boolean = false

    private val _exchangeRateProvider = MutableStateFlow(ExchangeRateProvider.DEFAULT)
    val exchangeRateProvider: StateFlow<ExchangeRateProvider> = _exchangeRateProvider.asStateFlow()

    private val _exchangeRateSource = MutableStateFlow(ExchangeRateSource.DEFAULT)
    val exchangeRateSource: StateFlow<ExchangeRateSource> = _exchangeRateSource.asStateFlow()

    private val _firstDayOfWeek = MutableStateFlow(FirstDayOfWeek.DEFAULT)
    val firstDayOfWeek: StateFlow<FirstDayOfWeek> = _firstDayOfWeek.asStateFlow()

    private val _fiscalYearStart = MutableStateFlow(FiscalYearStart.DEFAULT)
    val fiscalYearStart: StateFlow<FiscalYearStart> = _fiscalYearStart.asStateFlow()

    private val _autoBackupSettings = MutableStateFlow(AutoBackupSettings())
    val autoBackupSettings: StateFlow<AutoBackupSettings> = _autoBackupSettings.asStateFlow()

    private val _notificationTemplateSettings = MutableStateFlow(NotificationTemplateSettings())
    val notificationTemplateSettings: StateFlow<NotificationTemplateSettings> =
        _notificationTemplateSettings.asStateFlow()

    private val _notificationSpecializationSettings =
        MutableStateFlow<Map<String, NotificationSpecializationSettings>>(emptyMap())
    val notificationSpecializationSettings: StateFlow<Map<String, NotificationSpecializationSettings>> =
        _notificationSpecializationSettings.asStateFlow()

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

    suspend fun setExchangeRateProvider(provider: ExchangeRateProvider) {
        isProviderLoaded = true
        _exchangeRateProvider.value = provider
        withContext(Dispatchers.IO) {
            prefs.edit {
                putString(KEY_EXCHANGE_RATE_PROVIDER, provider.storageKey)
            }
        }
    }

    suspend fun loadExchangeRateSource(): ExchangeRateSource {
        if (isRateSourceLoaded) return _exchangeRateSource.value
        val loaded = withContext(Dispatchers.IO) {
            ExchangeRateSource.fromStorageKey(
                prefs.getString(KEY_EXCHANGE_RATE_SOURCE, null),
            )
        }
        if (!isRateSourceLoaded) {
            _exchangeRateSource.value = loaded
            isRateSourceLoaded = true
        }
        return _exchangeRateSource.value
    }

    suspend fun setExchangeRateSource(source: ExchangeRateSource) {
        isRateSourceLoaded = true
        _exchangeRateSource.value = source
        withContext(Dispatchers.IO) {
            prefs.edit {
                putString(KEY_EXCHANGE_RATE_SOURCE, source.storageKey)
            }
        }
    }

    fun isLastExchangeRatePairLoaded(): Boolean = isLastExchangeRatePairLoaded

    fun peekLastExchangeRatePair(): Pair<CurrencyId, CurrencyId>? = lastExchangeRatePair

    suspend fun loadLastExchangeRatePair(): Pair<CurrencyId, CurrencyId>? {
        if (isLastExchangeRatePairLoaded) return lastExchangeRatePair
        return withContext(Dispatchers.IO) {
            lastExchangeRatePairMutex.withLock {
                if (isLastExchangeRatePairLoaded) return@withLock lastExchangeRatePair
                val loaded = readLastExchangeRatePairFromPrefs()
                lastExchangeRatePair = loaded
                isLastExchangeRatePairLoaded = true
                loaded
            }
        }
    }

    suspend fun setLastExchangeRatePair(
        fromCurrencyId: CurrencyId,
        toCurrencyId: CurrencyId,
    ) {
        val pair = ExchangeRatePairHelper.parsePersistedPair(
            fromCurrencyId = fromCurrencyId.value,
            toCurrencyId = toCurrencyId.value,
        ) ?: return
        lastExchangeRatePair = pair
        isLastExchangeRatePairLoaded = true
        withContext(NonCancellable + Dispatchers.IO) {
            lastExchangeRatePairMutex.withLock {
                val latest = lastExchangeRatePair ?: return@withLock
                prefs.edit {
                    putLong(KEY_EXCHANGE_RATE_LAST_FROM_CURRENCY_ID, latest.first.value)
                    putLong(KEY_EXCHANGE_RATE_LAST_TO_CURRENCY_ID, latest.second.value)
                }
            }
        }
    }

    suspend fun loadFirstDayOfWeek(): FirstDayOfWeek {
        if (isFirstDayOfWeekLoaded) return _firstDayOfWeek.value
        val loaded = withContext(Dispatchers.IO) {
            FirstDayOfWeek.fromStorageKey(
                prefs.getString(KEY_FIRST_DAY_OF_WEEK, null),
            )
        }
        if (!isFirstDayOfWeekLoaded) {
            _firstDayOfWeek.value = loaded
            isFirstDayOfWeekLoaded = true
        }
        return _firstDayOfWeek.value
    }

    suspend fun setFirstDayOfWeek(firstDayOfWeek: FirstDayOfWeek) {
        isFirstDayOfWeekLoaded = true
        _firstDayOfWeek.value = firstDayOfWeek
        withContext(Dispatchers.IO) {
            prefs.edit {
                putString(KEY_FIRST_DAY_OF_WEEK, firstDayOfWeek.storageKey)
            }
        }
    }

    suspend fun loadFiscalYearStart(): FiscalYearStart {
        if (isFiscalYearStartLoaded) return _fiscalYearStart.value
        val loaded = withContext(Dispatchers.IO) {
            FiscalYearStart.fromStorageValue(
                prefs.getString(KEY_FISCAL_YEAR_START, null),
            )
        }
        if (!isFiscalYearStartLoaded) {
            _fiscalYearStart.value = loaded
            isFiscalYearStartLoaded = true
        }
        return _fiscalYearStart.value
    }

    suspend fun setFiscalYearStart(fiscalYearStart: FiscalYearStart) {
        isFiscalYearStartLoaded = true
        _fiscalYearStart.value = fiscalYearStart
        withContext(Dispatchers.IO) {
            prefs.edit {
                putString(KEY_FISCAL_YEAR_START, fiscalYearStart.toStorageValue())
            }
        }
    }

    suspend fun loadAutoBackupSettings(forceReload: Boolean = false): AutoBackupSettings =
        withContext(Dispatchers.IO) {
            autoBackupMutex.withLock {
                if (isAutoBackupLoaded && !forceReload) {
                    return@withLock _autoBackupSettings.value
                }
                val loaded = readAutoBackupSettingsFromPrefs()
                _autoBackupSettings.update { loaded }
                isAutoBackupLoaded = true
                loaded
            }
        }

    suspend fun setAutoBackupFolder(uriString: String?, displayName: String?): AutoBackupSettings =
        updateAutoBackupLocked(
            transform = { current ->
                val folderChanged = current.folderUri != uriString
                current.copy(
                    folderUri = uriString,
                    folderDisplayName = displayName,
                    enabled = if (uriString.isNullOrBlank()) false else current.enabled,
                    lastBackupFileUri = if (folderChanged) null else current.lastBackupFileUri,
                    lastBackupFileName = if (folderChanged) null else current.lastBackupFileName,
                )
            },
            persist = { previous, _ ->
                val folderChanged = previous.folderUri != uriString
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
            },
        )

    suspend fun setAutoBackupReminderEnabled(enabled: Boolean): AutoBackupSettings =
        updateAutoBackupLocked(
            transform = { it.copy(reminderEnabled = enabled) },
            persist = { _, _ ->
                putBoolean(KEY_AUTO_BACKUP_REMINDER_ENABLED, enabled)
            },
        )

    suspend fun setAutoBackupEnabled(enabled: Boolean): AutoBackupSettings =
        updateAutoBackupLocked(
            transform = { it.copy(enabled = enabled) },
            persist = { _, _ ->
                putBoolean(KEY_AUTO_BACKUP_ENABLED, enabled)
                if (!enabled) {
                    putBoolean(KEY_AUTO_BACKUP_FAILED_NOTIFY, false)
                }
            },
        )

    suspend fun setAutoBackupTime(time: AutoBackupTime): AutoBackupSettings =
        updateAutoBackupLocked(
            transform = { it.copy(time = time) },
            persist = { _, _ ->
                putInt(KEY_AUTO_BACKUP_TIME, time.toStorageValue())
            },
        )

    suspend fun setAutoBackupWarningEnabled(enabled: Boolean): AutoBackupSettings =
        updateAutoBackupLocked(
            transform = { it.copy(warningEnabled = enabled) },
            persist = { _, _ ->
                putBoolean(KEY_AUTO_BACKUP_WARNING_ENABLED, enabled)
                if (!enabled) {
                    putBoolean(KEY_AUTO_BACKUP_FAILED_NOTIFY, false)
                }
            },
        )

    suspend fun recordAutoBackupSuccess(
        outcome: AutoBackupRunOutcome,
        fileName: String,
        fileUri: String,
        timestampMillis: Long = System.currentTimeMillis(),
    ): AutoBackupSettings =
        updateAutoBackupLocked(
            transform = { current ->
                current.copy(
                    lastRunTimestampMillis = timestampMillis,
                    lastRunOutcome = outcome,
                    lastBackupFileName = fileName,
                    lastBackupFileUri = fileUri,
                )
            },
            persist = { _, _ ->
                putLong(KEY_AUTO_BACKUP_LAST_RUN_TIMESTAMP, timestampMillis)
                putString(KEY_AUTO_BACKUP_LAST_RUN_OUTCOME, outcome.storageKey)
                putString(KEY_AUTO_BACKUP_LAST_FILE_NAME, fileName)
                putString(KEY_AUTO_BACKUP_LAST_FILE_URI, fileUri)
                putBoolean(KEY_AUTO_BACKUP_FAILED_NOTIFY, false)
                remove(KEY_AUTO_BACKUP_FAILED_ERROR)
                remove(KEY_AUTO_BACKUP_FAILED_TIMESTAMP)
            },
        )

    suspend fun recordAutoBackupFailure(
        errorMessage: String,
        timestampMillis: Long = System.currentTimeMillis(),
    ): AutoBackupSettings =
        updateAutoBackupLocked(
            transform = { current ->
                current.copy(
                    lastRunTimestampMillis = timestampMillis,
                    lastRunOutcome = AutoBackupRunOutcome.FAILED,
                )
            },
            persist = { previous, _ ->
                putLong(KEY_AUTO_BACKUP_LAST_RUN_TIMESTAMP, timestampMillis)
                putString(KEY_AUTO_BACKUP_LAST_RUN_OUTCOME, AutoBackupRunOutcome.FAILED.storageKey)
                putBoolean(KEY_AUTO_BACKUP_FAILED_NOTIFY, previous.warningEnabled)
                putString(KEY_AUTO_BACKUP_FAILED_ERROR, errorMessage)
                putLong(KEY_AUTO_BACKUP_FAILED_TIMESTAMP, timestampMillis)
            },
        )

    suspend fun evaluateAndConsumeStartupNotice(
        nowMillis: Long = System.currentTimeMillis(),
    ): AutoBackupStartupNotice = withContext(Dispatchers.IO) {
        autoBackupMutex.withLock {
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
    }

    private suspend fun updateAutoBackupLocked(
        transform: (AutoBackupSettings) -> AutoBackupSettings,
        persist: SharedPreferences.Editor.(previous: AutoBackupSettings, updated: AutoBackupSettings) -> Unit,
    ): AutoBackupSettings = withContext(Dispatchers.IO) {
        autoBackupMutex.withLock {
            val previous = ensureAutoBackupLoadedLocked()
            val updated = transform(previous)
            _autoBackupSettings.update { updated }
            prefs.edit {
                persist(previous, updated)
            }
            updated
        }
    }

    private fun ensureAutoBackupLoadedLocked(): AutoBackupSettings {
        if (!isAutoBackupLoaded) {
            _autoBackupSettings.update { readAutoBackupSettingsFromPrefs() }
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

    suspend fun loadNotificationTemplateSettings(): NotificationTemplateSettings =
        withContext(Dispatchers.IO) {
            notificationSettingsMutex.withLock {
                if (isNotificationSettingsLoaded) {
                    return@withLock _notificationTemplateSettings.value
                }
                val loaded = readNotificationTemplateSettingsFromPrefs()
                _notificationTemplateSettings.update { loaded }
                isNotificationSettingsLoaded = true
                loaded
            }
        }

    suspend fun setNotificationDefaultStatus(status: TransactionStatus): NotificationTemplateSettings =
        withContext(Dispatchers.IO) {
            notificationSettingsMutex.withLock {
                if (!isNotificationSettingsLoaded) {
                    _notificationTemplateSettings.update { readNotificationTemplateSettingsFromPrefs() }
                    isNotificationSettingsLoaded = true
                }
                val updated = _notificationTemplateSettings.value.copy(defaultStatus = status)
                _notificationTemplateSettings.update { updated }
                prefs.edit {
                    putString(KEY_NOTIFICATION_DEFAULT_STATUS, status.code)
                }
                updated
            }
        }

    suspend fun setNotificationSaveBodyToNote(enabled: Boolean): NotificationTemplateSettings =
        withContext(Dispatchers.IO) {
            notificationSettingsMutex.withLock {
                if (!isNotificationSettingsLoaded) {
                    _notificationTemplateSettings.update { readNotificationTemplateSettingsFromPrefs() }
                    isNotificationSettingsLoaded = true
                }
                val updated = _notificationTemplateSettings.value.copy(saveBodyToNote = enabled)
                _notificationTemplateSettings.update { updated }
                prefs.edit {
                    putBoolean(KEY_NOTIFICATION_SAVE_BODY_TO_NOTE, enabled)
                }
                updated
            }
        }

    suspend fun loadNotificationSpecializationSettings(
        specializationIds: Collection<String>,
    ): Map<String, NotificationSpecializationSettings> = withContext(Dispatchers.IO) {
        notificationSpecializationMutex.withLock {
            val missing = specializationIds.filter { it !in loadedSpecializationIds }
            if (missing.isNotEmpty()) {
                val updates = missing.associateWith { id ->
                    readNotificationSpecializationSettingsFromPrefs(id)
                }
                _notificationSpecializationSettings.update { current -> current + updates }
                loadedSpecializationIds.addAll(missing)
            }
            val snapshot = _notificationSpecializationSettings.value
            specializationIds.associateWith { id ->
                snapshot[id] ?: NotificationSpecializationSettings()
            }
        }
    }

    suspend fun loadNotificationSpecializationSettings(
        specializationId: String,
    ): NotificationSpecializationSettings =
        loadNotificationSpecializationSettings(listOf(specializationId))[specializationId]
            ?: NotificationSpecializationSettings()

    suspend fun setNotificationSpecializationEnabled(
        specializationId: String,
        enabled: Boolean,
    ): NotificationSpecializationSettings = withContext(Dispatchers.IO) {
        notificationSpecializationMutex.withLock {
            val current = getOrLoadSpecializationLocked(specializationId)
            val updated = current.copy(enabled = enabled)
            _notificationSpecializationSettings.update { it + (specializationId to updated) }
            prefs.edit {
                putBoolean(specializationEnabledKey(specializationId), enabled)
            }
            updated
        }
    }

    suspend fun setNotificationSpecializationDefaultStatus(
        specializationId: String,
        status: TransactionStatus,
    ): NotificationSpecializationSettings = withContext(Dispatchers.IO) {
        notificationSpecializationMutex.withLock {
            val current = getOrLoadSpecializationLocked(specializationId)
            val updated = current.copy(defaultStatus = status)
            _notificationSpecializationSettings.update { it + (specializationId to updated) }
            prefs.edit {
                putString(specializationStatusKey(specializationId), status.code)
            }
            updated
        }
    }

    private fun getOrLoadSpecializationLocked(
        specializationId: String,
    ): NotificationSpecializationSettings {
        if (specializationId !in loadedSpecializationIds) {
            val loaded = readNotificationSpecializationSettingsFromPrefs(specializationId)
            _notificationSpecializationSettings.update { it + (specializationId to loaded) }
            loadedSpecializationIds.add(specializationId)
            return loaded
        }
        return _notificationSpecializationSettings.value[specializationId]
            ?: NotificationSpecializationSettings()
    }

    private fun readNotificationSpecializationSettingsFromPrefs(
        specializationId: String,
    ): NotificationSpecializationSettings {
        val enabled = prefs.getBoolean(specializationEnabledKey(specializationId), false)
        val statusCode = prefs.getString(specializationStatusKey(specializationId), null)
        val status = statusCode?.let { code ->
            runCatching { TransactionStatus.fromCode(code) }.getOrNull()
        } ?: TransactionStatus.PENDING
        return NotificationSpecializationSettings(
            enabled = enabled,
            defaultStatus = status,
        )
    }

    private fun readNotificationTemplateSettingsFromPrefs(): NotificationTemplateSettings {
        val statusCode = prefs.getString(KEY_NOTIFICATION_DEFAULT_STATUS, null)
        val status = statusCode?.let { code ->
            runCatching { TransactionStatus.fromCode(code) }.getOrNull()
        } ?: TransactionStatus.PENDING
        val saveBody = prefs.getBoolean(KEY_NOTIFICATION_SAVE_BODY_TO_NOTE, true)
        return NotificationTemplateSettings(
            defaultStatus = status,
            saveBodyToNote = saveBody,
        )
    }

    suspend fun loadFilePickerInitialUri(location: FilePickerLocation): Uri? {
        val uriString = if (location in loadedFilePickerLocations) {
            cachedFilePickerInitialUris[location]
        } else {
            withContext(Dispatchers.IO) {
                filePickerLocationsMutex.withLock {
                    if (location !in loadedFilePickerLocations) {
                        val loaded = prefs.getString(filePickerInitialUriKey(location), null)
                            ?.takeIf { it.isNotBlank() }
                        if (loaded != null) {
                            cachedFilePickerInitialUris[location] = loaded
                        } else {
                            cachedFilePickerInitialUris.remove(location)
                        }
                        loadedFilePickerLocations.add(location)
                        loaded
                    } else {
                        cachedFilePickerInitialUris[location]
                    }
                }
            }
        }
        return uriString?.let { runCatching { it.toUri() }.getOrNull() }
    }

    suspend fun recordFilePickerLocation(
        location: FilePickerLocation,
        pickedUri: Uri,
    ) {
        val resolvedUri = resolveInitialLocationUri(pickedUri)
        val uriString = resolvedUri.toString().takeIf { it.isNotBlank() } ?: return
        withContext(NonCancellable + Dispatchers.IO) {
            filePickerLocationsMutex.withLock {
                cachedFilePickerInitialUris[location] = uriString
                loadedFilePickerLocations.add(location)
                prefs.edit {
                    putString(filePickerInitialUriKey(location), uriString)
                }
            }
        }
    }

    private fun resolveInitialLocationUri(pickedUri: Uri): Uri {
        if (pickedUri.authority == DocumentInitialUriHelper.EXTERNAL_STORAGE_AUTHORITY &&
            DocumentsContract.isDocumentUri(context, pickedUri)
        ) {
            val docId = runCatching { DocumentsContract.getDocumentId(pickedUri) }.getOrNull()
            val parentDocId = docId?.let(DocumentInitialUriHelper::deriveExternalStorageParentDocumentId)
            if (parentDocId != null) {
                return DocumentsContract.buildDocumentUri(
                    DocumentInitialUriHelper.EXTERNAL_STORAGE_AUTHORITY,
                    parentDocId,
                )
            }
        }
        return pickedUri
    }

    private fun readLastExchangeRatePairFromPrefs(): Pair<CurrencyId, CurrencyId>? {
        if (!prefs.contains(KEY_EXCHANGE_RATE_LAST_FROM_CURRENCY_ID) ||
            !prefs.contains(KEY_EXCHANGE_RATE_LAST_TO_CURRENCY_ID)
        ) {
            return null
        }
        return ExchangeRatePairHelper.parsePersistedPair(
            fromCurrencyId = prefs.getLong(KEY_EXCHANGE_RATE_LAST_FROM_CURRENCY_ID, -1L),
            toCurrencyId = prefs.getLong(KEY_EXCHANGE_RATE_LAST_TO_CURRENCY_ID, -1L),
        )
    }

    private companion object {
        const val PREFS_NAME = "app_preferences"
        const val KEY_EXCHANGE_RATE_PROVIDER = "exchange_rate_provider"
        const val KEY_EXCHANGE_RATE_SOURCE = "exchange_rate_source"
        const val KEY_EXCHANGE_RATE_LAST_FROM_CURRENCY_ID = "exchange_rate_last_from_currency_id"
        const val KEY_EXCHANGE_RATE_LAST_TO_CURRENCY_ID = "exchange_rate_last_to_currency_id"
        const val KEY_FIRST_DAY_OF_WEEK = "first_day_of_week"
        const val KEY_FISCAL_YEAR_START = "fiscal_year_start"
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
        const val KEY_NOTIFICATION_DEFAULT_STATUS = "notification_template_default_status"
        const val KEY_NOTIFICATION_SAVE_BODY_TO_NOTE = "notification_template_save_body_to_note"

        fun specializationEnabledKey(specializationId: String): String =
            "notification_spec_${specializationId}_enabled"

        fun specializationStatusKey(specializationId: String): String =
            "notification_spec_${specializationId}_status"

        fun filePickerInitialUriKey(location: FilePickerLocation): String =
            "file_picker_initial_uri_${location.storageKey}"
    }
}
