package dev.jmakovicka.fintozzi.ui.common

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.backup.BackupRestoreSummary
import dev.jmakovicka.fintozzi.data.preferences.AppPreferencesStore
import dev.jmakovicka.fintozzi.data.preferences.FilePickerLocation
import dev.jmakovicka.fintozzi.data.repository.BackupRepository
import dev.jmakovicka.fintozzi.data.repository.SetupBootstrapRepository
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledExecutionMode
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledTransactionScheduler
import dev.jmakovicka.fintozzi.data.setup.SetupBootstrapSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
sealed interface SetupRestoreResult {
    @Immutable
    data class Success(val summary: BackupRestoreSummary) : SetupRestoreResult

    @Immutable
    data class Error(val detail: String?) : SetupRestoreResult
}

@Immutable
data class SetupBootstrapUiState(
    val isLoading: Boolean = true,
    val snapshot: SetupBootstrapSnapshot = SetupBootstrapSnapshot.EMPTY,
    val isRestoring: Boolean = false,
    val restoreResult: SetupRestoreResult? = null,
)

private data class RestoreProgressState(
    val isRestoring: Boolean = false,
    val restoreResult: SetupRestoreResult? = null,
)

@HiltViewModel
class SetupBootstrapViewModel @Inject constructor(
    setupBootstrapRepository: SetupBootstrapRepository,
    private val backupRepository: BackupRepository,
    private val scheduledTransactionScheduler: ScheduledTransactionScheduler,
    private val appPreferencesStore: AppPreferencesStore,
) : ViewModel() {

    private val restoreState = MutableStateFlow(RestoreProgressState())

    init {
        viewModelScope.launch {
            appPreferencesStore.loadFilePickerInitialUri(FilePickerLocation.DATABASE_BACKUP)
        }
    }

    val uiState: StateFlow<SetupBootstrapUiState> = combine(
        setupBootstrapRepository
            .observeSnapshot()
            .map<SetupBootstrapSnapshot, SetupBootstrapSnapshot?> { it }
            .onStart { emit(null) },
        restoreState,
    ) { snapshot, restore ->
        SetupBootstrapUiState(
            isLoading = snapshot == null,
            snapshot = snapshot ?: SetupBootstrapSnapshot.EMPTY,
            isRestoring = restore.isRestoring,
            restoreResult = restore.restoreResult,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SetupBootstrapUiState(),
    )

    suspend fun loadBackupInitialUri(): Uri? =
        appPreferencesStore.loadFilePickerInitialUri(FilePickerLocation.DATABASE_BACKUP)

    fun restoreDatabase(uri: Uri) {
        if (restoreState.value.isRestoring) return
        viewModelScope.launch {
            restoreState.update { it.copy(isRestoring = true, restoreResult = null) }
            appPreferencesStore.recordFilePickerLocation(FilePickerLocation.DATABASE_BACKUP, uri)
            val result = try {
                val summary = backupRepository.restoreFromUri(uri)
                scheduledTransactionScheduler.enqueueImmediateSync(ScheduledExecutionMode.RESTORE_MISSED)
                SetupRestoreResult.Success(summary)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                SetupRestoreResult.Error(detail = e.localizedMessage)
            }
            restoreState.update { it.copy(isRestoring = false, restoreResult = result) }
        }
    }

    fun dismissRestoreResult() {
        restoreState.update { it.copy(restoreResult = null) }
    }
}
