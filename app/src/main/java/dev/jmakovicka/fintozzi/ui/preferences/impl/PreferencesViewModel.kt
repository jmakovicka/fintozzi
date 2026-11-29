package dev.jmakovicka.fintozzi.ui.preferences.impl

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.backup.AutoBackupScheduler
import dev.jmakovicka.fintozzi.data.preferences.AppPreferencesStore
import dev.jmakovicka.fintozzi.data.preferences.AutoBackupSettings
import dev.jmakovicka.fintozzi.data.preferences.AutoBackupTime
import dev.jmakovicka.fintozzi.data.preferences.ExchangeRateProvider
import dev.jmakovicka.fintozzi.data.preferences.ExchangeRateSource
import dev.jmakovicka.fintozzi.data.preferences.FirstDayOfWeek
import dev.jmakovicka.fintozzi.data.preferences.FiscalYearStart
import dev.jmakovicka.fintozzi.data.repository.BackupRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

internal data class PreferencesUiState(
    val autoBackup: AutoBackupSettings = AutoBackupSettings(),
    val isBackupFolderAccessLost: Boolean = false,
    val exchangeRateProvider: ExchangeRateProvider = ExchangeRateProvider.DEFAULT,
    val exchangeRateSource: ExchangeRateSource = ExchangeRateSource.DEFAULT,
    val firstDayOfWeek: FirstDayOfWeek = FirstDayOfWeek.DEFAULT,
    val fiscalYearStart: FiscalYearStart = FiscalYearStart.DEFAULT,
)

internal sealed interface PreferencesMessage {
    data class FolderSelected(val displayName: String) : PreferencesMessage
    data object FolderRequiredForAutoBackup : PreferencesMessage
    data object FolderAccessError : PreferencesMessage
}

@HiltViewModel
internal class PreferencesViewModel @Inject constructor(
    private val appPreferencesStore: AppPreferencesStore,
    private val backupRepository: BackupRepository,
    private val autoBackupScheduler: AutoBackupScheduler,
) : ViewModel() {

    private val folderAccessLost = MutableStateFlow(false)

    private val _messages = MutableSharedFlow<PreferencesMessage>(extraBufferCapacity = 1)
    val messages: SharedFlow<PreferencesMessage> = _messages.asSharedFlow()

    private val calendarPreferences = combine(
        appPreferencesStore.firstDayOfWeek,
        appPreferencesStore.fiscalYearStart,
    ) { firstDayOfWeek, fiscalYearStart ->
        firstDayOfWeek to fiscalYearStart
    }

    val uiState: StateFlow<PreferencesUiState> = combine(
        appPreferencesStore.autoBackupSettings,
        folderAccessLost,
        appPreferencesStore.exchangeRateProvider,
        appPreferencesStore.exchangeRateSource,
        calendarPreferences,
    ) { autoBackup, accessLost, provider, rateSource, (firstDayOfWeek, fiscalYearStart) ->
        PreferencesUiState(
            autoBackup = autoBackup,
            isBackupFolderAccessLost = accessLost,
            exchangeRateProvider = provider,
            exchangeRateSource = rateSource,
            firstDayOfWeek = firstDayOfWeek,
            fiscalYearStart = fiscalYearStart,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PreferencesUiState(
            autoBackup = appPreferencesStore.autoBackupSettings.value,
            exchangeRateProvider = appPreferencesStore.exchangeRateProvider.value,
            exchangeRateSource = appPreferencesStore.exchangeRateSource.value,
            firstDayOfWeek = appPreferencesStore.firstDayOfWeek.value,
            fiscalYearStart = appPreferencesStore.fiscalYearStart.value,
        ),
    )

    init {
        viewModelScope.launch {
            try {
                appPreferencesStore.loadExchangeRateProvider()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                // Keep default provider on read failure
            }
        }
        viewModelScope.launch {
            try {
                appPreferencesStore.loadExchangeRateSource()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                // Keep default rate source on read failure
            }
        }
        viewModelScope.launch {
            try {
                appPreferencesStore.loadFirstDayOfWeek()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                // Keep default first day of week on read failure
            }
        }
        viewModelScope.launch {
            try {
                appPreferencesStore.loadFiscalYearStart()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                // Keep default fiscal year start on read failure
            }
        }
        viewModelScope.launch {
            try {
                val settings = appPreferencesStore.loadAutoBackupSettings(forceReload = true)
                folderAccessLost.value = settings.hasFolder &&
                    !backupRepository.hasPersistedFolderAccess(settings.folderUri)
                autoBackupScheduler.syncSchedule(
                    settings = settings,
                    replaceExisting = false,
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                // Keep default auto-backup settings on read failure
            }
        }
    }

    fun onBackupFolderSelected(treeUri: Uri, enableAutoBackupAfterPick: Boolean) {
        viewModelScope.launch {
            try {
                val displayName = backupRepository.persistBackupFolderAccess(treeUri)
                var updatedSettings = appPreferencesStore.setAutoBackupFolder(
                    uriString = treeUri.toString(),
                    displayName = displayName,
                )
                folderAccessLost.value = false

                if (enableAutoBackupAfterPick) {
                    updatedSettings = appPreferencesStore.setAutoBackupEnabled(true)
                }

                if (updatedSettings.enabled) {
                    autoBackupScheduler.scheduleDaily(
                        time = updatedSettings.time,
                        replaceExisting = enableAutoBackupAfterPick,
                    )
                }
                _messages.tryEmit(PreferencesMessage.FolderSelected(displayName))
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                _messages.tryEmit(PreferencesMessage.FolderAccessError)
            }
        }
    }

    fun onFolderPickCancelledForEnable() {
        _messages.tryEmit(PreferencesMessage.FolderRequiredForAutoBackup)
    }

    fun onAutoBackupReminderToggled(enabled: Boolean) {
        viewModelScope.launch {
            appPreferencesStore.setAutoBackupReminderEnabled(enabled)
        }
    }

    fun onAutoBackupEnabledToggled(enabled: Boolean) {
        viewModelScope.launch {
            if (enabled) {
                val current = appPreferencesStore.loadAutoBackupSettings()
                if (!current.hasFolder || !backupRepository.hasPersistedFolderAccess(current.folderUri)) {
                    folderAccessLost.value = current.hasFolder
                    _messages.tryEmit(PreferencesMessage.FolderRequiredForAutoBackup)
                    return@launch
                }
                val updated = appPreferencesStore.setAutoBackupEnabled(true)
                autoBackupScheduler.scheduleDaily(
                    time = updated.time,
                    replaceExisting = true,
                )
            } else {
                appPreferencesStore.setAutoBackupEnabled(false)
                autoBackupScheduler.cancel()
            }
        }
    }

    fun onAutoBackupTimeSelected(time: AutoBackupTime) {
        viewModelScope.launch {
            val updated = appPreferencesStore.setAutoBackupTime(time)
            if (updated.enabled && updated.hasFolder) {
                autoBackupScheduler.scheduleDaily(
                    time = updated.time,
                    replaceExisting = true,
                )
            }
        }
    }

    fun onAutoBackupWarningToggled(enabled: Boolean) {
        viewModelScope.launch {
            appPreferencesStore.setAutoBackupWarningEnabled(enabled)
        }
    }

    fun onExchangeRateProviderSelected(provider: ExchangeRateProvider) {
        viewModelScope.launch {
            appPreferencesStore.setExchangeRateProvider(provider)
        }
    }

    fun onExchangeRateSourceSelected(source: ExchangeRateSource) {
        viewModelScope.launch {
            appPreferencesStore.setExchangeRateSource(source)
        }
    }

    fun onFirstDayOfWeekSelected(firstDayOfWeek: FirstDayOfWeek) {
        viewModelScope.launch {
            appPreferencesStore.setFirstDayOfWeek(firstDayOfWeek)
        }
    }

    fun onFiscalYearStartSelected(fiscalYearStart: FiscalYearStart) {
        viewModelScope.launch {
            appPreferencesStore.setFiscalYearStart(fiscalYearStart)
        }
    }
}
