package dev.jmakovicka.fintozzi.ui.entities.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.currency.ExchangeRateEntry
import dev.jmakovicka.fintozzi.data.currency.ExchangeRatePairHelper
import dev.jmakovicka.fintozzi.data.rates.ExchangeRateDownloadService
import dev.jmakovicka.fintozzi.data.rates.RatesDownloadSummary
import dev.jmakovicka.fintozzi.data.repository.CurrencyRepository
import dev.jmakovicka.fintozzi.data.repository.ExchangeRateRepository
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

internal data class ExchangeRateListUiState(
    val isLoading: Boolean = true,
    val currencies: List<Currency> = emptyList(),
    val fromCurrency: Currency? = null,
    val toCurrency: Currency? = null,
    val rates: List<ExchangeRateEntry> = emptyList(),
    val isDownloadingRates: Boolean = false,
    val downloadSummary: RatesDownloadSummary? = null,
) {
    val hasEnoughCurrencies: Boolean
        get() = currencies.size >= 2 && fromCurrency != null && toCurrency != null
}

private data class RatesDownloadUiState(
    val isDownloading: Boolean = false,
    val summary: RatesDownloadSummary? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
internal class ExchangeRateListViewModel @Inject constructor(
    currencyRepository: CurrencyRepository,
    private val exchangeRateRepository: ExchangeRateRepository,
    private val exchangeRateDownloadService: ExchangeRateDownloadService,
) : ViewModel() {

    private val _selectedPair = MutableStateFlow<Pair<CurrencyId, CurrencyId>?>(null)
    private val _downloadState = MutableStateFlow(RatesDownloadUiState())

    private val currenciesFlow = currencyRepository.observeAllOrdered()

    private val baseStateFlow = combine(
        currenciesFlow,
        _selectedPair,
    ) { currencies, currentPair ->
        val resolvedPair = ExchangeRatePairHelper.resolveInitialPair(
            currencies = currencies,
            currentFromId = currentPair?.first,
            currentToId = currentPair?.second,
        )
        currencies to resolvedPair
    }.flatMapLatest { (currencies, resolvedPair) ->
        if (resolvedPair == null) {
            flowOf(
                ExchangeRateListUiState(
                    isLoading = false,
                    currencies = currencies,
                    fromCurrency = null,
                    toCurrency = null,
                    rates = emptyList(),
                ),
            )
        } else {
            val (fromId, toId) = resolvedPair
            val currencyById = currencies.associateBy { it.id }
            exchangeRateRepository.observeRatesForPair(fromId, toId).map { rates ->
                ExchangeRateListUiState(
                    isLoading = false,
                    currencies = currencies,
                    fromCurrency = currencyById[fromId],
                    toCurrency = currencyById[toId],
                    rates = rates,
                )
            }
        }
    }

    val uiState: StateFlow<ExchangeRateListUiState> = combine(
        baseStateFlow,
        _downloadState,
    ) { base, download ->
        base.copy(
            isDownloadingRates = download.isDownloading,
            downloadSummary = download.summary,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ExchangeRateListUiState(),
    )

    fun onSelectFromCurrency(currencyId: CurrencyId) {
        val state = uiState.value
        val updated = ExchangeRatePairHelper.selectFromCurrency(
            currencies = state.currencies,
            newFromId = currencyId,
            currentFromId = state.fromCurrency?.id,
            currentToId = state.toCurrency?.id,
        )
        if (updated != null) {
            _selectedPair.value = updated
        }
    }

    fun onSelectToCurrency(currencyId: CurrencyId) {
        val state = uiState.value
        val updated = ExchangeRatePairHelper.selectToCurrency(
            currencies = state.currencies,
            newToId = currencyId,
            currentFromId = state.fromCurrency?.id,
            currentToId = state.toCurrency?.id,
        )
        if (updated != null) {
            _selectedPair.value = updated
        }
    }

    fun onFlipCurrencies() {
        val state = uiState.value
        val from = state.fromCurrency?.id ?: return
        val to = state.toCurrency?.id ?: return
        _selectedPair.value = ExchangeRatePairHelper.flipPair(from, to)
    }

    fun deleteRate(entry: ExchangeRateEntry) {
        viewModelScope.launch {
            try {
                exchangeRateRepository.deleteRate(
                    fromCurrencyId = entry.fromCurrencyId,
                    toCurrencyId = entry.toCurrencyId,
                    rateDate = entry.rateDate,
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                // Ignore transient DB errors
            }
        }
    }

    fun downloadAllRates() {
        if (_downloadState.value.isDownloading) return
        viewModelScope.launch {
            _downloadState.value = RatesDownloadUiState(isDownloading = true, summary = null)
            try {
                val summary = exchangeRateDownloadService.downloadAllRates()
                _downloadState.value = RatesDownloadUiState(
                    isDownloading = false,
                    summary = summary.takeIf { it.results.isNotEmpty() },
                )
            } catch (ce: CancellationException) {
                _downloadState.value = RatesDownloadUiState(isDownloading = false, summary = null)
                throw ce
            } catch (_: Exception) {
                _downloadState.value = RatesDownloadUiState(isDownloading = false, summary = null)
            }
        }
    }

    fun dismissDownloadSummary() {
        _downloadState.value = _downloadState.value.copy(summary = null)
    }
}
