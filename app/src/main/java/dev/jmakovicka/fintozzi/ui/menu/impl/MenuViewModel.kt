package dev.jmakovicka.fintozzi.ui.menu.impl

import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.backup.BackupRestoreSummary
import dev.jmakovicka.fintozzi.data.repository.BackupRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject

internal sealed interface MenuOperationResult {
    data class RestoreSuccess(val summary: BackupRestoreSummary) : MenuOperationResult
    data object BackupSuccess : MenuOperationResult
    data class Error(val isRestore: Boolean, val detail: String?) : MenuOperationResult
}

internal data class MenuUiState(
    val isBusy: Boolean = false,
    @StringRes val busyMessageRes: Int? = null,
    val result: MenuOperationResult? = null,
)

@HiltViewModel
internal class MenuViewModel @Inject constructor(
    private val backupRepository: BackupRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(MenuUiState())
    val uiState: StateFlow<MenuUiState> = _uiState.asStateFlow()

    fun restoreDatabase(uri: Uri) {
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    busyMessageRes = R.string.restore_database_in_progress,
                    result = null,
                )
            }
            val result = try {
                val summary = backupRepository.restoreFromUri(uri)
                MenuOperationResult.RestoreSuccess(summary)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                MenuOperationResult.Error(isRestore = true, detail = e.localizedMessage)
            }
            _uiState.update {
                it.copy(isBusy = false, busyMessageRes = null, result = result)
            }
        }
    }

    fun backupDatabase(uri: Uri) {
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    busyMessageRes = R.string.backup_database_in_progress,
                    result = null,
                )
            }
            val result = try {
                backupRepository.backupToUri(uri)
                MenuOperationResult.BackupSuccess
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                MenuOperationResult.Error(isRestore = false, detail = e.localizedMessage)
            }
            _uiState.update {
                it.copy(isBusy = false, busyMessageRes = null, result = result)
            }
        }
    }

    fun dismissResult() {
        _uiState.update { it.copy(result = null) }
    }

    companion object {
        private val BACKUP_NAME_FORMATTER: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS", Locale.ROOT)

        fun generateBackupFileName(now: LocalDateTime = LocalDateTime.now()): String {
            return "${now.format(BACKUP_NAME_FORMATTER)}.backup"
        }
    }
}
