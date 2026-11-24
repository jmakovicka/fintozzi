package dev.jmakovicka.fintozzi.ui.entities.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.currency.CurrencyEditableFields
import dev.jmakovicka.fintozzi.data.currency.CurrencySeparator
import dev.jmakovicka.fintozzi.data.repository.CurrencyRepository
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.SymbolFormat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

internal data class CurrencyEditUiState(
    val isLoading: Boolean = true,
    val isEditing: Boolean = false,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    val title: String = "",
    val code: String = "",
    val symbol: String = "",
    val decimals: Int = Currency.MAX_DECIMALS,
    val decimalSeparator: CurrencySeparator = CurrencySeparator.defaultDecimal(),
    val groupSeparator: CurrencySeparator = CurrencySeparator.defaultGroup(),
    val symbolFormat: SymbolFormat = SymbolFormat.RIGHT_SPACE,
    val isDefault: Boolean = false,
    val isDefaultLocked: Boolean = false,
    val showTitleError: Boolean = false,
    val showCodeError: Boolean = false,
    val showSymbolError: Boolean = false,
) {
    fun toPreviewCurrency(): Currency = Currency(
        name = code.trim().uppercase(Locale.ROOT),
        title = title.trim(),
        symbol = symbol.trim(),
        isDefault = isDefault,
        decimals = Currency.clampDecimals(decimals),
        decimalSeparator = decimalSeparator.storedValue,
        groupSeparator = groupSeparator.storedValue,
        symbolFormat = symbolFormat,
    )
}

@HiltViewModel(assistedFactory = CurrencyEditViewModel.Factory::class)
internal class CurrencyEditViewModel @AssistedInject constructor(
    @Assisted private val currencyId: Long?,
    private val currencyRepository: CurrencyRepository,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(currencyId: Long?): CurrencyEditViewModel
    }

    private val _uiState = MutableStateFlow(CurrencyEditUiState(isEditing = currencyId != null))
    val uiState: StateFlow<CurrencyEditUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            if (currencyId != null) {
                val existing = currencyRepository.getCurrency(CurrencyId(currencyId))
                if (existing != null) {
                    val defaultDec = CurrencySeparator.defaultDecimal()
                    val defaultGrp = CurrencySeparator.defaultGroup()
                    val resolvedDec = CurrencySeparator.fromStored(existing.decimalSeparator, defaultDec)
                        .let { if (it == CurrencySeparator.NONE) defaultDec else it }
                    val resolvedGrp = CurrencySeparator.fromStored(existing.groupSeparator, defaultGrp)
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isEditing = true,
                            title = existing.title,
                            code = existing.name,
                            symbol = existing.symbol,
                            decimals = Currency.clampDecimals(existing.decimals),
                            decimalSeparator = resolvedDec,
                            groupSeparator = resolvedGrp,
                            symbolFormat = existing.symbolFormat,
                            isDefault = existing.isDefault,
                            isDefaultLocked = existing.isDefault,
                        )
                    }
                } else {
                    _uiState.update { it.copy(isLoading = false, isEditing = false) }
                }
            } else {
                val firstCurrency = currencyRepository.isEmpty()
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isEditing = false,
                        isDefault = firstCurrency,
                        isDefaultLocked = firstCurrency,
                    )
                }
            }
        }
    }

    fun onTitleChanged(value: String) {
        val limited = value.take(CurrencyEditableFields.MAX_TITLE_LENGTH)
        _uiState.update { it.copy(title = limited, showTitleError = false) }
    }

    fun onCodeChanged(value: String) {
        val limited = value
            .filterNot(Char::isWhitespace)
            .take(CurrencyEditableFields.MAX_CODE_LENGTH)
            .uppercase(Locale.ROOT)
        _uiState.update { it.copy(code = limited, showCodeError = false) }
    }

    fun onSymbolChanged(value: String) {
        val limited = value.take(CurrencyEditableFields.MAX_SYMBOL_LENGTH)
        _uiState.update { it.copy(symbol = limited, showSymbolError = false) }
    }

    fun onDecimalsSelected(decimals: Int) {
        _uiState.update { it.copy(decimals = Currency.clampDecimals(decimals)) }
    }

    fun onDecimalSeparatorSelected(separator: CurrencySeparator) {
        if (separator == CurrencySeparator.NONE) return
        _uiState.update { it.copy(decimalSeparator = separator) }
    }

    fun onGroupSeparatorSelected(separator: CurrencySeparator) {
        _uiState.update { it.copy(groupSeparator = separator) }
    }

    fun onSymbolFormatSelected(format: SymbolFormat) {
        _uiState.update { it.copy(symbolFormat = format) }
    }

    fun onIsDefaultChanged(isDefault: Boolean) {
        if (_uiState.value.isDefaultLocked) return
        _uiState.update { it.copy(isDefault = isDefault) }
    }

    fun save() {
        val current = _uiState.value
        if (current.isSaving || current.isLoading) return

        val titleInvalid = current.title.trim().isEmpty()
        val codeInvalid = current.code.trim().isEmpty()
        val symbolInvalid = current.symbol.trim().isEmpty()
        if (titleInvalid || codeInvalid || symbolInvalid) {
            _uiState.update {
                it.copy(
                    showTitleError = titleInvalid,
                    showCodeError = codeInvalid,
                    showSymbolError = symbolInvalid,
                )
            }
            return
        }

        val fields = CurrencyEditableFields(
            title = current.title,
            code = current.code,
            symbol = current.symbol,
            decimals = current.decimals,
            decimalSeparator = current.decimalSeparator,
            groupSeparator = current.groupSeparator,
            symbolFormat = current.symbolFormat,
            isDefault = current.isDefault,
        )

        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            try {
                if (currencyId != null && current.isEditing) {
                    currencyRepository.updateCurrency(CurrencyId(currencyId), fields)
                } else {
                    currencyRepository.createCurrency(fields)
                }
                _uiState.update { it.copy(isSaving = false, isSaved = true) }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                _uiState.update { it.copy(isSaving = false) }
            }
        }
    }
}
