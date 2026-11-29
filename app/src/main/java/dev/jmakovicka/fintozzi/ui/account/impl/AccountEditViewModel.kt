package dev.jmakovicka.fintozzi.ui.account.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.format.MoneyFormatter
import dev.jmakovicka.fintozzi.data.repository.AccountEditableFields
import dev.jmakovicka.fintozzi.data.repository.AccountRepository
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.AccountType
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class CurrencyOption(
    val id: CurrencyId,
    val name: String,
    val title: String,
    val symbol: String,
    val decimals: Int = Currency.DEFAULT_DECIMALS,
    val storageDecimals: Int = Currency.DEFAULT_DECIMALS,
    val isDefault: Boolean,
)

internal data class AccountEditUiState(
    val isEditMode: Boolean = false,
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    val accountNotFound: Boolean = false,
    val currencies: List<CurrencyOption> = emptyList(),
    val type: AccountType = AccountType.CASH,
    val title: String = "",
    val selectedCurrencyId: CurrencyId? = null,
    val issuer: String = "",
    val number: String = "",
    val limitAmountText: String = "",
    val openingAmountText: String = "",
    val isOpeningAmountNegative: Boolean = false,
    val note: String = "",
    val sortOrderText: String = "",
    val isIncludeIntoTotals: Boolean = true,
    val titleError: Boolean = false,
    val currencyError: Boolean = false,
    val limitAmountError: Boolean = false,
    val openingAmountError: Boolean = false,
    val sortOrderError: Boolean = false,
) {
    val selectedCurrency: CurrencyOption?
        get() = selectedCurrencyId?.let { id -> currencies.firstOrNull { it.id == id } }
}

internal sealed interface AccountValidationResult {
    data class Valid(
        val fields: AccountEditableFields,
        val openingAmount: Amount,
    ) : AccountValidationResult

    data class Invalid(
        val titleError: Boolean,
        val currencyError: Boolean,
        val limitAmountError: Boolean,
        val openingAmountError: Boolean,
        val sortOrderError: Boolean,
    ) : AccountValidationResult
}

internal fun validateAccountEditState(state: AccountEditUiState): AccountValidationResult {
    val trimmedTitle = state.title.trim()
    val titleError = trimmedTitle.isEmpty()

    val currencyId = state.selectedCurrencyId
    val currencyError = currencyId == null
    val storageDecimals = state.selectedCurrency?.storageDecimals ?: Currency.DEFAULT_DECIMALS

    val parsedLimit: Amount? = if (state.type.hasCreditLimit) {
        MoneyFormatter.parseAmountToMinorUnits(state.limitAmountText, storageDecimals)
            ?.takeIf { !it.isNegative }
    } else {
        Amount.ZERO
    }
    val limitAmountError = parsedLimit == null

    val parsedOpeningMagnitude: Amount? = if (!state.isEditMode) {
        MoneyFormatter.parseAmountToMinorUnits(state.openingAmountText, storageDecimals)
            ?.takeIf { !it.isNegative }
    } else {
        Amount.ZERO
    }
    val openingAmountError = parsedOpeningMagnitude == null

    val parsedSortOrder: Int? = if (state.sortOrderText.isBlank()) {
        0
    } else {
        state.sortOrderText.trim().toIntOrNull()?.takeIf { it in 0..999 }
    }
    val sortOrderError = parsedSortOrder == null

    if (titleError || currencyError || limitAmountError || openingAmountError || sortOrderError) {
        return AccountValidationResult.Invalid(
            titleError = titleError,
            currencyError = currencyError,
            limitAmountError = limitAmountError,
            openingAmountError = openingAmountError,
            sortOrderError = sortOrderError,
        )
    }

    val openingSigned = if (parsedOpeningMagnitude.isZero) {
        Amount.ZERO
    } else if (state.isOpeningAmountNegative) {
        -parsedOpeningMagnitude
    } else {
        parsedOpeningMagnitude
    }

    return AccountValidationResult.Valid(
        fields = AccountEditableFields(
            title = trimmedTitle,
            type = state.type,
            currencyId = currencyId,
            issuer = state.issuer,
            number = state.number,
            creditLimit = parsedLimit,
            note = state.note,
            sortOrder = parsedSortOrder,
            isIncludeIntoTotals = state.isIncludeIntoTotals,
        ).normalized(),
        openingAmount = openingSigned,
    )
}

@HiltViewModel(assistedFactory = AccountEditViewModel.Factory::class)
internal class AccountEditViewModel @AssistedInject constructor(
    private val accountRepository: AccountRepository,
    private val currencyDao: CurrencyDao,
    @Assisted private val editingAccountId: Long?,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(accountId: Long?): AccountEditViewModel
    }

    private val _uiState = MutableStateFlow(
        AccountEditUiState(isEditMode = editingAccountId != null),
    )
    val uiState: StateFlow<AccountEditUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val allCurrencies = currencyDao.getAll()
            val initialCurrencies = allCurrencies.toSortedOptions()
            val currencyById = allCurrencies.associateBy { it.id }

            if (editingAccountId != null) {
                val account = accountRepository.getAccount(AccountId(editingAccountId))
                if (account == null) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            accountNotFound = true,
                            currencies = initialCurrencies,
                        )
                    }
                } else {
                    val accountCurrency = currencyById[account.currencyId]
                    val limitText = if (!account.totalLimit.isZero) {
                        MoneyFormatter.formatEditableAmount(account.totalLimit.abs(), accountCurrency)
                    } else {
                        ""
                    }
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            currencies = initialCurrencies,
                            type = account.type,
                            title = account.title,
                            selectedCurrencyId = account.currencyId,
                            issuer = account.issuer.orEmpty(),
                            number = account.number.orEmpty(),
                            limitAmountText = limitText,
                            note = account.note.orEmpty(),
                            sortOrderText = if (account.sortOrder != 0) account.sortOrder.toString() else "",
                            isIncludeIntoTotals = account.isIncludeIntoTotals,
                        )
                    }
                }
            } else {
                val defaultCurrencyId = initialCurrencies.firstOrNull { it.isDefault }?.id
                    ?: initialCurrencies.firstOrNull()?.id
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        currencies = initialCurrencies,
                        selectedCurrencyId = defaultCurrencyId,
                    )
                }
            }

            currencyDao.observeAll().collect { currencies ->
                val options = currencies.toSortedOptions()
                _uiState.update { state ->
                    val fallbackCurrencyId = if (!state.isEditMode && state.selectedCurrencyId == null) {
                        options.firstOrNull { it.isDefault }?.id ?: options.firstOrNull()?.id
                    } else {
                        state.selectedCurrencyId
                    }
                    state.copy(
                        currencies = options,
                        selectedCurrencyId = fallbackCurrencyId,
                    )
                }
            }
        }
    }

    fun onTypeSelected(type: AccountType) {
        _uiState.update {
            it.copy(
                type = type,
                limitAmountError = if (type.hasCreditLimit) it.limitAmountError else false,
            )
        }
    }

    fun onTitleChanged(title: String) {
        _uiState.update { it.copy(title = title, titleError = false) }
    }

    fun onCurrencySelected(currencyId: CurrencyId) {
        _uiState.update { it.copy(selectedCurrencyId = currencyId, currencyError = false) }
    }

    fun onIssuerChanged(issuer: String) {
        _uiState.update { it.copy(issuer = issuer) }
    }

    fun onNumberChanged(number: String) {
        _uiState.update { it.copy(number = number) }
    }

    fun onLimitAmountChanged(amountText: String) {
        _uiState.update { it.copy(limitAmountText = amountText, limitAmountError = false) }
    }

    fun onOpeningAmountChanged(rawText: String) {
        var negative = _uiState.value.isOpeningAmountNegative
        val cleaned = buildString(rawText.length) {
            for (ch in rawText) {
                when (ch) {
                    '-', '\u2212' -> negative = true
                    '+' -> negative = false
                    else -> append(ch)
                }
            }
        }
        _uiState.update {
            it.copy(
                openingAmountText = cleaned,
                isOpeningAmountNegative = negative,
                openingAmountError = false,
            )
        }
    }

    fun onOpeningAmountSignChanged(isNegative: Boolean) {
        _uiState.update { it.copy(isOpeningAmountNegative = isNegative) }
    }

    fun onNoteChanged(note: String) {
        _uiState.update { it.copy(note = note) }
    }

    fun onSortOrderChanged(sortOrderText: String) {
        val digitsOnly = sortOrderText.filter(Char::isDigit).take(3)
        _uiState.update { it.copy(sortOrderText = digitsOnly, sortOrderError = false) }
    }

    fun onIncludeIntoTotalsChanged(included: Boolean) {
        _uiState.update { it.copy(isIncludeIntoTotals = included) }
    }

    fun save(openingAmountNoteForTitle: (String) -> String) {
        val current = _uiState.value
        if (current.isLoading || current.isSaving || current.isSaved) return

        when (val result = validateAccountEditState(current)) {
            is AccountValidationResult.Invalid -> {
                _uiState.update {
                    it.copy(
                        titleError = result.titleError,
                        currencyError = result.currencyError,
                        limitAmountError = result.limitAmountError,
                        openingAmountError = result.openingAmountError,
                        sortOrderError = result.sortOrderError,
                    )
                }
            }
            is AccountValidationResult.Valid -> {
                _uiState.update { it.copy(isSaving = true) }
                viewModelScope.launch {
                    try {
                        if (editingAccountId != null) {
                            accountRepository.updateAccount(
                                accountId = AccountId(editingAccountId),
                                fields = result.fields,
                            )
                        } else {
                            accountRepository.createAccount(
                                fields = result.fields,
                                openingAmount = result.openingAmount,
                                openingAmountNote = openingAmountNoteForTitle(result.fields.title),
                            )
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
    }
}

private fun List<Currency>.toSortedOptions(): List<CurrencyOption> =
    sortedWith(
        compareByDescending<Currency> { it.isDefault }
            .thenBy { it.name.lowercase() },
    ).map { currency ->
        CurrencyOption(
            id = currency.id,
            name = currency.name,
            title = currency.title,
            symbol = currency.symbol,
            decimals = currency.decimals,
            storageDecimals = currency.storageDecimals,
            isDefault = currency.isDefault,
        )
    }
