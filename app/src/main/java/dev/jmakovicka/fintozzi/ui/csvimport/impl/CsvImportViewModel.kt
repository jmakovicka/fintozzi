package dev.jmakovicka.fintozzi.ui.csvimport.impl

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.csv.CsvImportError
import dev.jmakovicka.fintozzi.data.csv.CsvImportException
import dev.jmakovicka.fintozzi.data.repository.CsvImportAccountOption
import dev.jmakovicka.fintozzi.data.repository.CsvImportRepository
import dev.jmakovicka.fintozzi.data.repository.CsvImportSummary
import dev.jmakovicka.fintozzi.db.entities.AccountId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

internal sealed interface CsvImportResult {
    data class Success(val summary: CsvImportSummary) : CsvImportResult
    data class KnownError(val error: CsvImportError) : CsvImportResult
    data class UnexpectedError(val detail: String?) : CsvImportResult
}

internal data class CsvImportUiState(
    val isLoadingAccounts: Boolean = true,
    val accounts: List<CsvImportAccountOption> = emptyList(),
    val selectedAccountId: AccountId? = null,
    val selectedFileUri: Uri? = null,
    val selectedFileName: String? = null,
    val isImporting: Boolean = false,
    val result: CsvImportResult? = null,
) {
    val selectedAccount: CsvImportAccountOption?
        get() = accounts.firstOrNull { it.account.id == selectedAccountId }

    val canImport: Boolean
        get() = !isImporting && selectedAccount != null && selectedFileUri != null
}

@HiltViewModel
internal class CsvImportViewModel @Inject constructor(
    private val csvImportRepository: CsvImportRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(CsvImportUiState())
    val uiState: StateFlow<CsvImportUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            csvImportRepository.observeActiveAccounts().collect { accounts ->
                _uiState.update { state ->
                    val preservedId = state.selectedAccountId
                        ?.takeIf { id -> accounts.any { it.account.id == id } }
                    state.copy(
                        isLoadingAccounts = false,
                        accounts = accounts,
                        selectedAccountId = preservedId ?: accounts.firstOrNull()?.account?.id,
                    )
                }
            }
        }
    }

    fun selectAccount(accountId: AccountId) {
        _uiState.update { it.copy(selectedAccountId = accountId) }
    }

    fun selectFile(uri: Uri) {
        _uiState.update {
            it.copy(
                selectedFileUri = uri,
                selectedFileName = uri.lastPathSegment?.substringAfterLast('/'),
                result = null,
            )
        }
        viewModelScope.launch {
            val resolvedName = csvImportRepository.resolveDisplayName(uri)
            if (resolvedName != null) {
                _uiState.update { state ->
                    if (state.selectedFileUri == uri) {
                        state.copy(selectedFileName = resolvedName)
                    } else {
                        state
                    }
                }
            }
        }
    }

    fun clearFile() {
        _uiState.update {
            it.copy(
                selectedFileUri = null,
                selectedFileName = null,
            )
        }
    }

    fun startImport() {
        val state = _uiState.value
        if (state.isImporting) return
        val accountId = state.selectedAccount?.account?.id ?: return
        val fileUri = state.selectedFileUri ?: return

        viewModelScope.launch {
            _uiState.update { it.copy(isImporting = true, result = null) }
            val result = try {
                val summary = csvImportRepository.importFromUri(
                    accountId = accountId,
                    uri = fileUri,
                )
                CsvImportResult.Success(summary)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: CsvImportException) {
                CsvImportResult.KnownError(e.error)
            } catch (e: Exception) {
                CsvImportResult.UnexpectedError(e.localizedMessage)
            }
            _uiState.update {
                it.copy(isImporting = false, result = result)
            }
        }
    }

    fun dismissResult() {
        _uiState.update { it.copy(result = null) }
    }
}
