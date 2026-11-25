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

    val uiState: StateFlow<PreferencesUiState> = combine(
        appPreferencesStore.autoBackupSettings,
        folderAccessLost,
        appPreferencesStore.exchangeRateProvider,
    ) { autoBackup, accessLost, provider ->
        PreferencesUiState(
            autoBackup = autoBackup,
            isBackupFolderAccessLost = accessLost,
            exchangeRateProvider = provider,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PreferencesUiState(
            autoBackup = appPreferencesStore.autoBackupSettings.value,
            exchangeRateProvider = appPreferencesStore.exchangeRateProvider.value,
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
                appPreferencesStore.setAutoBackupFolder(
                    uriString = treeUri.toString(),
                    displayName = displayName,
                )
                folderAccessLost.value = false

                if (enableAutoBackupAfterPick) {
                    appPreferencesStore.setAutoBackupEnabled(true)
                }

                val updatedSettings = appPreferencesStore.autoBackupSettings.value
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
        appPreferencesStore.setAutoBackupReminderEnabled(enabled)
    }

    fun onAutoBackupEnabledToggled(enabled: Boolean) {
        if (enabled) {
            val current = appPreferencesStore.autoBackupSettings.value
            if (!current.hasFolder || !backupRepository.hasPersistedFolderAccess(current.folderUri)) {
                folderAccessLost.value = current.hasFolder
                _messages.tryEmit(PreferencesMessage.FolderRequiredForAutoBackup)
                return
            }
            appPreferencesStore.setAutoBackupEnabled(true)
            autoBackupScheduler.scheduleDaily(
                time = current.time,
                replaceExisting = true,
            )
        } else {
            appPreferencesStore.setAutoBackupEnabled(false)
            autoBackupScheduler.cancel()
        }
    }

    fun onAutoBackupTimeSelected(time: AutoBackupTime) {
        appPreferencesStore.setAutoBackupTime(time)
        val current = appPreferencesStore.autoBackupSettings.value
        if (current.enabled && current.hasFolder) {
            autoBackupScheduler.scheduleDaily(
                time = time,
                replaceExisting = true,
            )
        }
    }

    fun onAutoBackupWarningToggled(enabled: Boolean) {
        appPreferencesStore.setAutoBackupWarningEnabled(enabled)
    }

    fun onExchangeRateProviderSelected(provider: ExchangeRateProvider) {
        appPreferencesStore.setExchangeRateProvider(provider)
    }
}
