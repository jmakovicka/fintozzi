package dev.jmakovicka.fintozzi.ui.entities.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.currency.ExchangeRateEntry
import dev.jmakovicka.fintozzi.data.currency.ExchangeRatePairHelper
import dev.jmakovicka.fintozzi.data.preferences.AppPreferencesStore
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
import kotlinx.coroutines.flow.filterIsInstance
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
    val downloadError: String? = null,
) {
    val hasEnoughCurrencies: Boolean
        get() = currencies.size >= 2 && fromCurrency != null && toCurrency != null
}

private sealed interface PairSelectionState {
    data object Loading : PairSelectionState
    data class Loaded(val pair: Pair<CurrencyId, CurrencyId>?) : PairSelectionState
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
internal class ExchangeRateListViewModel @Inject constructor(
    currencyRepository: CurrencyRepository,
    private val exchangeRateRepository: ExchangeRateRepository,
    exchangeRateDownloadService: ExchangeRateDownloadService,
    private val appPreferencesStore: AppPreferencesStore,
) : ViewModel() {

    private val _selectionState = MutableStateFlow<PairSelectionState>(
        if (appPreferencesStore.isLastExchangeRatePairLoaded()) {
            PairSelectionState.Loaded(appPreferencesStore.peekLastExchangeRatePair())
        } else {
            PairSelectionState.Loading
        },
    )
    private val ratesDownload = RatesDownloadDelegate(viewModelScope, exchangeRateDownloadService)

    init {
        if (_selectionState.value is PairSelectionState.Loading) {
            viewModelScope.launch {
                val loaded = appPreferencesStore.loadLastExchangeRatePair()
                _selectionState.compareAndSet(
                    expect = PairSelectionState.Loading,
                    update = PairSelectionState.Loaded(loaded),
                )
            }
        }
    }

    private val currenciesFlow = currencyRepository.observeAllOrdered()

    private val baseStateFlow = combine(
        currenciesFlow,
        _selectionState.filterIsInstance<PairSelectionState.Loaded>(),
    ) { currencies, selectionState ->
        val currentPair = selectionState.pair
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
        ratesDownload.state,
    ) { base, download ->
        base.copy(
            isDownloadingRates = download.isDownloading,
            downloadSummary = download.summary,
            downloadError = download.errorMessage,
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
            updateSelectedPair(updated)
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
            updateSelectedPair(updated)
        }
    }

    fun onFlipCurrencies() {
        val state = uiState.value
        val from = state.fromCurrency?.id ?: return
        val to = state.toCurrency?.id ?: return
        updateSelectedPair(ExchangeRatePairHelper.flipPair(from, to))
    }

    private fun updateSelectedPair(pair: Pair<CurrencyId, CurrencyId>) {
        _selectionState.value = PairSelectionState.Loaded(pair)
        viewModelScope.launch {
            appPreferencesStore.setLastExchangeRatePair(
                fromCurrencyId = pair.first,
                toCurrencyId = pair.second,
            )
        }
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
        ratesDownload.downloadAllRates()
    }

    fun dismissDownloadSummary() {
        ratesDownload.dismissSummary()
    }

    fun dismissDownloadError() {
        ratesDownload.dismissError()
    }
}
