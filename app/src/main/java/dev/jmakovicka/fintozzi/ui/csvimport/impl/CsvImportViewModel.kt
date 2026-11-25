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
    val selectedCounterAccountIds: Set<AccountId> = emptySet(),
    val selectedFileUri: Uri? = null,
    val selectedFileName: String? = null,
    val isImporting: Boolean = false,
    val result: CsvImportResult? = null,
) {
    val selectedAccount: CsvImportAccountOption?
        get() = accounts.firstOrNull { it.account.id == selectedAccountId }

    val eligibleCounterAccounts: List<CsvImportAccountOption>
        get() {
            val target = selectedAccount ?: return emptyList()
            return accounts.filter { option ->
                option.account.id != target.account.id &&
                    option.account.currencyId == target.account.currencyId
            }
        }

    val selectedCounterAccounts: List<CsvImportAccountOption>
        get() = eligibleCounterAccounts.filter { it.account.id in selectedCounterAccountIds }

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
                    val effectiveTargetId = preservedId ?: accounts.firstOrNull()?.account?.id
                    val targetCurrencyId = accounts
                        .firstOrNull { it.account.id == effectiveTargetId }
                        ?.account
                        ?.currencyId
                    val validCounterIds = filterEligibleCounterIds(
                        requestedIds = state.selectedCounterAccountIds,
                        accounts = accounts,
                        targetAccountId = effectiveTargetId,
                        targetCurrencyId = targetCurrencyId,
                    )
                    state.copy(
                        isLoadingAccounts = false,
                        accounts = accounts,
                        selectedAccountId = effectiveTargetId,
                        selectedCounterAccountIds = validCounterIds,
                    )
                }
            }
        }
    }

    fun selectAccount(accountId: AccountId) {
        _uiState.update { state ->
            val targetCurrencyId = state.accounts
                .firstOrNull { it.account.id == accountId }
                ?.account
                ?.currencyId
            val validCounterIds = filterEligibleCounterIds(
                requestedIds = state.selectedCounterAccountIds,
                accounts = state.accounts,
                targetAccountId = accountId,
                targetCurrencyId = targetCurrencyId,
            )
            state.copy(
                selectedAccountId = accountId,
                selectedCounterAccountIds = validCounterIds,
            )
        }
    }

    fun toggleCounterAccount(accountId: AccountId) {
        _uiState.update { state ->
            val eligibleIds = state.eligibleCounterAccounts.mapTo(HashSet()) { it.account.id }
            if (accountId !in eligibleIds) return@update state
            val updated = if (accountId in state.selectedCounterAccountIds) {
                state.selectedCounterAccountIds - accountId
            } else {
                state.selectedCounterAccountIds + accountId
            }
            state.copy(selectedCounterAccountIds = updated)
        }
    }

    fun selectAllCounterAccounts() {
        _uiState.update { state ->
            state.copy(
                selectedCounterAccountIds = state.eligibleCounterAccounts
                    .mapTo(LinkedHashSet()) { it.account.id },
            )
        }
    }

    fun clearCounterAccounts() {
        _uiState.update { it.copy(selectedCounterAccountIds = emptySet()) }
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
        val counterAccountIds = state.selectedCounterAccounts
            .mapTo(LinkedHashSet()) { it.account.id }

        viewModelScope.launch {
            _uiState.update { it.copy(isImporting = true, result = null) }
            val result = try {
                val summary = csvImportRepository.importFromUri(
                    accountId = accountId,
                    uri = fileUri,
                    counterAccountIds = counterAccountIds,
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

    private fun filterEligibleCounterIds(
        requestedIds: Set<AccountId>,
        accounts: List<CsvImportAccountOption>,
        targetAccountId: AccountId?,
        targetCurrencyId: dev.jmakovicka.fintozzi.db.entities.CurrencyId?,
    ): Set<AccountId> {
        if (requestedIds.isEmpty() || targetAccountId == null || targetCurrencyId == null) {
            return emptySet()
        }
        val eligibleIds = accounts.asSequence()
            .filter { it.account.id != targetAccountId && it.account.currencyId == targetCurrencyId }
            .map { it.account.id }
            .toHashSet()
        return requestedIds.filterTo(LinkedHashSet()) { it in eligibleIds }
    }
}
