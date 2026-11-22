package dev.jmakovicka.fintozzi.ui.account.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.account.AccountTotalCalculator
import dev.jmakovicka.fintozzi.data.account.AccountsTotalResult
import dev.jmakovicka.fintozzi.data.format.MoneyFormatter
import dev.jmakovicka.fintozzi.data.repository.AccountRepository
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyExchangeRateDao
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.AccountType
import dev.jmakovicka.fintozzi.db.entities.Currency
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.abs
import kotlin.time.Instant

internal enum class AmountSign {
    POSITIVE,
    NEGATIVE,
    ZERO;

    companion object {
        fun of(amount: Long): AmountSign = when {
            amount > 0L -> POSITIVE
            amount < 0L -> NEGATIVE
            else -> ZERO
        }
    }
}

internal data class AccountListItemUiModel(
    val id: AccountId,
    val title: String,
    val type: AccountType,
    val issuer: String?,
    val number: String?,
    val isActive: Boolean,
    val isIncludeIntoTotals: Boolean,
    val displayDate: Instant,
    val formattedPrimaryAmount: String,
    val primaryAmountSign: AmountSign,
    val formattedSecondaryAmount: String? = null,
    val secondaryAmountSign: AmountSign? = null,
    val creditLimitProgress: Float? = null,
    val currencyName: String? = null,
    val note: String? = null,
)

internal sealed interface AccountsTotalUiModel {
    data class Value(
        val formattedAmount: String,
        val sign: AmountSign,
    ) : AccountsTotalUiModel

    data class MissingRate(
        val homeCurrencyName: String,
        val missingCurrencyName: String,
    ) : AccountsTotalUiModel
}

internal data class AccountListUiState(
    val isLoading: Boolean = true,
    val accounts: List<AccountListItemUiModel> = emptyList(),
    val total: AccountsTotalUiModel? = null,
)

@HiltViewModel
internal class AccountViewModel @Inject constructor(
    private val accountRepository: AccountRepository,
    accountDao: AccountDao,
    currencyDao: CurrencyDao,
    currencyExchangeRateDao: CurrencyExchangeRateDao,
) : ViewModel() {

    val uiState: StateFlow<AccountListUiState> = combine(
        accountDao.observeAll(),
        currencyDao.observeAll(),
        currencyExchangeRateDao.observeAll(),
    ) { accounts, currencies, exchangeRates ->
        val currencyById = currencies.associateBy { it.id }

        val sortedAccounts = accounts.sortedWith(
            compareByDescending<Account> { it.isActive }
                .thenByDescending { it.sortOrder }
                .thenBy { it.title.lowercase() }
        )

        val items = sortedAccounts.map { account ->
            account.toUiModel(currencyById[account.currencyId])
        }

        val totalUiModel = when (
            val result = AccountTotalCalculator.calculateHomeTotal(
                accounts = accounts,
                currencies = currencyById,
                exchangeRates = exchangeRates,
            )
        ) {
            AccountsTotalResult.Empty -> null
            is AccountsTotalResult.Value -> AccountsTotalUiModel.Value(
                formattedAmount = MoneyFormatter.formatAmount(result.amount, result.currency),
                sign = AmountSign.of(result.amount),
            )
            is AccountsTotalResult.MissingExchangeRate -> AccountsTotalUiModel.MissingRate(
                homeCurrencyName = result.homeCurrency.name,
                missingCurrencyName = result.missingCurrency.name,
            )
        }

        AccountListUiState(
            isLoading = false,
            accounts = items,
            total = totalUiModel,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AccountListUiState(),
    )

    fun setAccountActive(accountId: AccountId, isActive: Boolean) {
        viewModelScope.launch {
            accountRepository.setAccountActive(
                accountId = accountId,
                isActive = isActive,
            )
        }
    }

    fun deleteAccount(accountId: AccountId) {
        viewModelScope.launch {
            accountRepository.deleteAccount(accountId)
        }
    }
}

internal fun Account.toUiModel(currency: Currency?): AccountListItemUiModel {
    val displayDate = lastTransactionDatetime ?: creationDatetime
    val hasCreditLimit = type == AccountType.CREDIT_CARD && totalLimit != 0L
    val currencyName = currency?.title?.trim()?.takeIf(String::isNotEmpty)
        ?: currency?.name?.trim()?.takeIf(String::isNotEmpty)
    val trimmedNote = note?.trim()?.takeIf(String::isNotEmpty)

    return if (hasCreditLimit) {
        val limitAmount = abs(totalLimit)
        val availableBalance = limitAmount + totalAmount
        val progress = (availableBalance.toFloat() / limitAmount.toFloat()).coerceIn(0f, 1f)
        AccountListItemUiModel(
            id = id,
            title = title,
            type = type,
            issuer = issuer,
            number = number,
            isActive = isActive,
            isIncludeIntoTotals = isIncludeIntoTotals,
            displayDate = displayDate,
            formattedPrimaryAmount = MoneyFormatter.formatAmount(availableBalance, currency),
            primaryAmountSign = AmountSign.of(availableBalance),
            formattedSecondaryAmount = MoneyFormatter.formatAmount(totalAmount, currency),
            secondaryAmountSign = AmountSign.of(totalAmount),
            creditLimitProgress = progress,
            currencyName = currencyName,
            note = trimmedNote,
        )
    } else {
        AccountListItemUiModel(
            id = id,
            title = title,
            type = type,
            issuer = issuer,
            number = number,
            isActive = isActive,
            isIncludeIntoTotals = isIncludeIntoTotals,
            displayDate = displayDate,
            formattedPrimaryAmount = MoneyFormatter.formatAmount(totalAmount, currency),
            primaryAmountSign = AmountSign.of(totalAmount),
            currencyName = currencyName,
            note = trimmedNote,
        )
    }
}
