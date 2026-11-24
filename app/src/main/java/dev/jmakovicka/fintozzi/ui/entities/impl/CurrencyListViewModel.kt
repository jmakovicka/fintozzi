package dev.jmakovicka.fintozzi.ui.entities.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.currency.CurrencyPreset
import dev.jmakovicka.fintozzi.data.currency.CurrencyPresetAssetLoader
import dev.jmakovicka.fintozzi.data.rates.ExchangeRateDownloadService
import dev.jmakovicka.fintozzi.data.rates.RatesDownloadSummary
import dev.jmakovicka.fintozzi.data.repository.CurrencyDeleteResult
import dev.jmakovicka.fintozzi.data.repository.CurrencyRepository
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

internal data class CurrencyListUiState(
    val isLoading: Boolean = true,
    val currencies: List<Currency> = emptyList(),
    val presets: List<CurrencyPreset> = emptyList(),
    val isPresetPickerVisible: Boolean = false,
    val isPresetsLoading: Boolean = false,
    val deleteInUseCurrencyTitle: String? = null,
    val isDownloadingRates: Boolean = false,
    val downloadSummary: RatesDownloadSummary? = null,
)

private data class DownloadOverlayState(
    val isDownloading: Boolean = false,
    val summary: RatesDownloadSummary? = null,
)

@HiltViewModel
internal class CurrencyListViewModel @Inject constructor(
    private val currencyRepository: CurrencyRepository,
    private val presetLoader: CurrencyPresetAssetLoader,
    private val exchangeRateDownloadService: ExchangeRateDownloadService,
) : ViewModel() {

    private val presetsFlow = MutableStateFlow<List<CurrencyPreset>>(emptyList())
    private val presetPickerVisibleFlow = MutableStateFlow(false)
    private val presetsLoadingFlow = MutableStateFlow(false)
    private val deleteInUseTitleFlow = MutableStateFlow<String?>(null)
    private val downloadStateFlow = MutableStateFlow(DownloadOverlayState())

    val uiState: StateFlow<CurrencyListUiState> = combine(
        currencyRepository.observeAllOrdered(),
        presetsFlow,
        combine(presetPickerVisibleFlow, presetsLoadingFlow, ::Pair),
        deleteInUseTitleFlow,
        downloadStateFlow,
    ) { currencies, presets, (pickerVisible, presetsLoading), deleteInUseTitle, downloadState ->
        CurrencyListUiState(
            isLoading = false,
            currencies = currencies,
            presets = presets,
            isPresetPickerVisible = pickerVisible,
            isPresetsLoading = presetsLoading,
            deleteInUseCurrencyTitle = deleteInUseTitle,
            isDownloadingRates = downloadState.isDownloading,
            downloadSummary = downloadState.summary,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = CurrencyListUiState(),
    )

    fun openPresetPicker() {
        presetPickerVisibleFlow.value = true
        if (presetsFlow.value.isNotEmpty() || presetsLoadingFlow.value) return
        viewModelScope.launch {
            presetsLoadingFlow.value = true
            try {
                presetsFlow.value = presetLoader.loadPresets()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                presetsFlow.value = emptyList()
            } finally {
                presetsLoadingFlow.value = false
            }
        }
    }

    fun dismissPresetPicker() {
        presetPickerVisibleFlow.value = false
    }

    fun addPreset(preset: CurrencyPreset) {
        presetPickerVisibleFlow.value = false
        viewModelScope.launch {
            currencyRepository.createFromPreset(preset)
        }
    }

    fun makeDefault(currencyId: CurrencyId) {
        viewModelScope.launch {
            currencyRepository.makeDefault(currencyId)
        }
    }

    fun deleteCurrency(currency: Currency) {
        viewModelScope.launch {
            val result = currencyRepository.deleteCurrency(currency.id)
            if (result == CurrencyDeleteResult.IN_USE) {
                deleteInUseTitleFlow.value = currency.title
            }
        }
    }

    fun dismissDeleteInUseDialog() {
        deleteInUseTitleFlow.value = null
    }

    fun downloadAllRates() {
        if (downloadStateFlow.value.isDownloading) return
        viewModelScope.launch {
            downloadStateFlow.value = DownloadOverlayState(isDownloading = true, summary = null)
            try {
                val summary = exchangeRateDownloadService.downloadAllRates()
                downloadStateFlow.value = DownloadOverlayState(
                    isDownloading = false,
                    summary = summary.takeIf { it.results.isNotEmpty() },
                )
            } catch (ce: CancellationException) {
                downloadStateFlow.value = DownloadOverlayState(isDownloading = false, summary = null)
                throw ce
            } catch (_: Exception) {
                downloadStateFlow.value = DownloadOverlayState(isDownloading = false, summary = null)
            }
        }
    }

    fun dismissDownloadSummary() {
        downloadStateFlow.value = downloadStateFlow.value.copy(summary = null)
    }
}
