package dev.jmakovicka.fintozzi.ui.entities.impl

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.currency.CurrencyEditableFields
import dev.jmakovicka.fintozzi.data.currency.CurrencySeparator
import dev.jmakovicka.fintozzi.data.repository.CurrencyRepository
import dev.jmakovicka.fintozzi.data.repository.CurrencyUpdateResult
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
    val decimals: Int = Currency.DEFAULT_DECIMALS,
    val initialDecimals: Int? = null,
    val isInUse: Boolean = false,
    val decimalSeparator: CurrencySeparator = CurrencySeparator.defaultDecimal(),
    val groupSeparator: CurrencySeparator = CurrencySeparator.defaultGroup(),
    val symbolFormat: SymbolFormat = SymbolFormat.RIGHT_SPACE,
    val isDefault: Boolean = false,
    val isDefaultLocked: Boolean = false,
    val showTitleError: Boolean = false,
    val showCodeError: Boolean = false,
    val showSymbolError: Boolean = false,
    val showPrecisionDecreaseConfirm: Boolean = false,
    @param:StringRes val saveErrorResId: Int? = null,
) {
    val isPrecisionDecreasedWhileInUse: Boolean
        get() = isEditing && isInUse && initialDecimals != null && decimals < initialDecimals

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
                val id = CurrencyId(currencyId)
                val existing = currencyRepository.getCurrency(id)
                if (existing != null) {
                    val isInUse = currencyRepository.isCurrencyInUse(id)
                    val defaultDec = CurrencySeparator.defaultDecimal()
                    val defaultGrp = CurrencySeparator.defaultGroup()
                    val resolvedDec = CurrencySeparator.fromStored(existing.decimalSeparator, defaultDec)
                        .let { if (it == CurrencySeparator.NONE) defaultDec else it }
                    val resolvedGrp = CurrencySeparator.fromStored(existing.groupSeparator, defaultGrp)
                    val clampedDecimals = existing.storageDecimals
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isEditing = true,
                            title = existing.title,
                            code = existing.name,
                            symbol = existing.symbol,
                            decimals = clampedDecimals,
                            initialDecimals = clampedDecimals,
                            isInUse = isInUse,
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
        _uiState.update { it.copy(title = limited, showTitleError = false, saveErrorResId = null) }
    }

    fun onCodeChanged(value: String) {
        val limited = value
            .filterNot(Char::isWhitespace)
            .take(CurrencyEditableFields.MAX_CODE_LENGTH)
            .uppercase(Locale.ROOT)
        _uiState.update { it.copy(code = limited, showCodeError = false, saveErrorResId = null) }
    }

    fun onSymbolChanged(value: String) {
        val limited = value.take(CurrencyEditableFields.MAX_SYMBOL_LENGTH)
        _uiState.update { it.copy(symbol = limited, showSymbolError = false, saveErrorResId = null) }
    }

    fun onDecimalsSelected(decimals: Int) {
        _uiState.update {
            it.copy(
                decimals = Currency.clampDecimals(decimals),
                saveErrorResId = null,
            )
        }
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

    fun onDismissPrecisionDecreaseConfirm() {
        _uiState.update { it.copy(showPrecisionDecreaseConfirm = false) }
    }

    fun onConfirmPrecisionDecrease() {
        save(confirmPrecisionDecrease = true)
    }

    fun save(confirmPrecisionDecrease: Boolean = false) {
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
                    showPrecisionDecreaseConfirm = false,
                )
            }
            return
        }

        if (!confirmPrecisionDecrease && current.isPrecisionDecreasedWhileInUse) {
            _uiState.update { it.copy(showPrecisionDecreaseConfirm = true) }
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

        _uiState.update {
            it.copy(
                isSaving = true,
                showPrecisionDecreaseConfirm = false,
                saveErrorResId = null,
            )
        }
        viewModelScope.launch {
            try {
                if (currencyId != null && current.isEditing) {
                    when (currencyRepository.updateCurrency(CurrencyId(currencyId), fields)) {
                        CurrencyUpdateResult.UPDATED,
                        CurrencyUpdateResult.NOT_FOUND,
                        -> _uiState.update { it.copy(isSaving = false, isSaved = true) }

                        CurrencyUpdateResult.OVERFLOW -> _uiState.update {
                            it.copy(
                                isSaving = false,
                                saveErrorResId = R.string.currency_edit_rescale_overflow_error,
                            )
                        }
                    }
                } else {
                    currencyRepository.createCurrency(fields)
                    _uiState.update { it.copy(isSaving = false, isSaved = true) }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                _uiState.update { it.copy(isSaving = false) }
            }
        }
    }
}
