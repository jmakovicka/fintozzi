package dev.jmakovicka.fintozzi.ui.entities.impl

import dev.jmakovicka.fintozzi.data.rates.ExchangeRateDownloadService
import dev.jmakovicka.fintozzi.data.rates.RatesDownloadSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class RatesDownloadUiState(
    val isDownloading: Boolean = false,
    val summary: RatesDownloadSummary? = null,
    val errorMessage: String? = null,
)

internal class RatesDownloadDelegate(
    private val scope: CoroutineScope,
    private val exchangeRateDownloadService: ExchangeRateDownloadService,
) {
    private val _state = MutableStateFlow(RatesDownloadUiState())
    val state: StateFlow<RatesDownloadUiState> = _state.asStateFlow()

    fun downloadAllRates() {
        if (_state.value.isDownloading) return
        scope.launch {
            _state.value = RatesDownloadUiState(isDownloading = true)
            try {
                val summary = exchangeRateDownloadService.downloadAllRates()
                _state.value = RatesDownloadUiState(
                    isDownloading = false,
                    summary = summary.takeIf { it.results.isNotEmpty() },
                )
            } catch (ce: CancellationException) {
                _state.value = RatesDownloadUiState(isDownloading = false)
                throw ce
            } catch (e: Exception) {
                _state.value = RatesDownloadUiState(
                    isDownloading = false,
                    errorMessage = e.message?.trim().orEmpty(),
                )
            }
        }
    }

    fun dismissSummary() {
        _state.update { it.copy(summary = null) }
    }

    fun dismissError() {
        _state.update { it.copy(errorMessage = null) }
    }
}
