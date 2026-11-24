package dev.jmakovicka.fintozzi.ui.entities.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.currency.ExchangeRatePairHelper
import dev.jmakovicka.fintozzi.data.rates.ExchangeRateDownloadService
import dev.jmakovicka.fintozzi.data.repository.CurrencyRepository
import dev.jmakovicka.fintozzi.data.repository.ExchangeRateRepository
import dev.jmakovicka.fintozzi.data.transaction.ExchangeRateMath
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

internal data class ExchangeRateEditUiState(
    val isLoading: Boolean = true,
    val isEditing: Boolean = false,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    val isInvalid: Boolean = false,
    val isDownloadingRate: Boolean = false,
    val downloadError: String? = null,
    val fromCurrency: Currency? = null,
    val toCurrency: Currency? = null,
    val rateDate: LocalDate = LocalDate(2026, 1, 1),
    val originalDate: LocalDate? = null,
    val rateText: String = "",
    val showRateError: Boolean = false,
    val willOverwriteExisting: Boolean = false,
) {
    val parsedRate: Double?
        get() = ExchangeRateMath.parseRate(rateText)?.takeIf(ExchangeRatePairHelper::isValidRate)
}

@HiltViewModel(assistedFactory = ExchangeRateEditViewModel.Factory::class)
internal class ExchangeRateEditViewModel @AssistedInject constructor(
    private val currencyRepository: CurrencyRepository,
    private val exchangeRateRepository: ExchangeRateRepository,
    private val exchangeRateDownloadService: ExchangeRateDownloadService,
    @Assisted("fromCurrencyId") private val initialFromCurrencyId: Long,
    @Assisted("toCurrencyId") private val initialToCurrencyId: Long,
    @Assisted("rateDateIso") private val initialRateDateIso: String?,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(
            @Assisted("fromCurrencyId") fromCurrencyId: Long,
            @Assisted("toCurrencyId") toCurrencyId: Long,
            @Assisted("rateDateIso") rateDateIso: String?,
        ): ExchangeRateEditViewModel
    }

    private val _uiState = MutableStateFlow(
        ExchangeRateEditUiState(
            isEditing = initialRateDateIso != null,
        ),
    )
    val uiState: StateFlow<ExchangeRateEditUiState> = _uiState.asStateFlow()

    private var overwriteCheckJob: Job? = null

    init {
        loadInitialState()
    }

    private fun loadInitialState() {
        viewModelScope.launch {
            try {
                val fromId = CurrencyId(initialFromCurrencyId)
                val toId = CurrencyId(initialToCurrencyId)
                val fromCurrency = currencyRepository.getCurrency(fromId)
                val toCurrency = currencyRepository.getCurrency(toId)
                if (fromCurrency == null || toCurrency == null || fromId == toId) {
                    _uiState.update { it.copy(isLoading = false, isInvalid = true) }
                    return@launch
                }

                val parsedOriginalDate = initialRateDateIso?.let { iso ->
                    runCatching { LocalDate.parse(iso) }.getOrNull()
                }

                if (parsedOriginalDate != null) {
                    val existingRate = exchangeRateRepository.findRate(fromId, toId, parsedOriginalDate)
                    val initialRate = existingRate ?: 1.0
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isEditing = true,
                            fromCurrency = fromCurrency,
                            toCurrency = toCurrency,
                            rateDate = parsedOriginalDate,
                            originalDate = parsedOriginalDate,
                            rateText = ExchangeRateMath.formatRateForInput(initialRate),
                            willOverwriteExisting = false,
                        )
                    }
                } else {
                    val today = Clock.System.now()
                        .toLocalDateTime(TimeZone.currentSystemDefault())
                        .date
                    val latestRate = exchangeRateRepository.findLatestRate(fromId, toId)
                    val existsToday = exchangeRateRepository.hasRateOnDate(fromId, toId, today)
                    val initialRate = latestRate ?: 1.0
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isEditing = false,
                            fromCurrency = fromCurrency,
                            toCurrency = toCurrency,
                            rateDate = today,
                            originalDate = null,
                            rateText = ExchangeRateMath.formatRateForInput(initialRate),
                            willOverwriteExisting = existsToday,
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                _uiState.update { it.copy(isLoading = false, isInvalid = true) }
            }
        }
    }

    fun onRateChanged(rawText: String) {
        val cleaned = rawText.filter { it.isDigit() || it == '.' || it == ',' }
        _uiState.update {
            it.copy(
                rateText = cleaned,
                showRateError = false,
            )
        }
    }

    fun onDateSelected(date: LocalDate) {
        val current = _uiState.value
        val from = current.fromCurrency ?: return
        val to = current.toCurrency ?: return
        _uiState.update {
            it.copy(
                rateDate = date,
                willOverwriteExisting = false,
            )
        }

        overwriteCheckJob?.cancel()
        if (date == current.originalDate) return

        overwriteCheckJob = viewModelScope.launch {
            try {
                val exists = exchangeRateRepository.hasRateOnDate(from.id, to.id, date)
                _uiState.update { state ->
                    if (state.rateDate == date && state.originalDate != date) {
                        state.copy(willOverwriteExisting = exists)
                    } else {
                        state
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                // Non-critical hint
            }
        }
    }

    fun onFlipDirection() {
        _uiState.update { state ->
            val from = state.fromCurrency ?: return@update state
            val to = state.toCurrency ?: return@update state
            val invertedText = state.parsedRate?.let { rate ->
                val reciprocal = 1.0 / rate
                if (ExchangeRatePairHelper.isValidRate(reciprocal)) {
                    ExchangeRateMath.formatRateForInput(reciprocal)
                } else {
                    state.rateText
                }
            } ?: state.rateText

            state.copy(
                fromCurrency = to,
                toCurrency = from,
                rateText = invertedText,
                showRateError = false,
            )
        }
    }

    fun downloadRate() {
        val current = _uiState.value
        if (current.isDownloadingRate || current.isSaving || current.isLoading) return
        val from = current.fromCurrency ?: return
        val to = current.toCurrency ?: return
        val targetDate = current.rateDate

        _uiState.update { it.copy(isDownloadingRate = true, downloadError = null) }
        viewModelScope.launch {
            try {
                val downloaded = exchangeRateDownloadService.downloadSingleRate(
                    fromCurrency = from,
                    toCurrency = to,
                    date = targetDate,
                )
                val rate = downloaded.rate
                if (downloaded.isSuccess && rate != null) {
                    _uiState.update {
                        it.copy(
                            isDownloadingRate = false,
                            rateText = ExchangeRateMath.formatRateForInput(rate),
                            showRateError = false,
                            downloadError = null,
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            isDownloadingRate = false,
                            downloadError = downloaded.errorMessage.orEmpty(),
                        )
                    }
                }
            } catch (ce: CancellationException) {
                _uiState.update { it.copy(isDownloadingRate = false) }
                throw ce
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isDownloadingRate = false,
                        downloadError = e.message.orEmpty(),
                    )
                }
            }
        }
    }

    fun clearDownloadError() {
        _uiState.update { it.copy(downloadError = null) }
    }

    fun save() {
        val current = _uiState.value
        if (current.isSaving || current.isLoading || current.isDownloadingRate) return
        val from = current.fromCurrency ?: return
        val to = current.toCurrency ?: return
        val rate = current.parsedRate

        if (rate == null) {
            _uiState.update { it.copy(showRateError = true) }
            return
        }

        _uiState.update { it.copy(isSaving = true, showRateError = false) }
        viewModelScope.launch {
            try {
                exchangeRateRepository.saveRate(
                    fromCurrencyId = from.id,
                    toCurrencyId = to.id,
                    rateDate = current.rateDate,
                    rate = rate,
                    originalDate = current.originalDate,
                )
                _uiState.update { it.copy(isSaving = false, isSaved = true) }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                _uiState.update { it.copy(isSaving = false) }
            }
        }
    }
}
