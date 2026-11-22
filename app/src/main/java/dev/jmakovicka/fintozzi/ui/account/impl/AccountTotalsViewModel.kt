package dev.jmakovicka.fintozzi.ui.account.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.account.AccountTotalCalculator
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyExchangeRateDao
import dev.jmakovicka.fintozzi.ui.common.TotalsBreakdownUiState
import dev.jmakovicka.fintozzi.ui.common.toUiState
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
internal class AccountTotalsViewModel @Inject constructor(
    accountDao: AccountDao,
    currencyDao: CurrencyDao,
    currencyExchangeRateDao: CurrencyExchangeRateDao,
) : ViewModel() {

    val uiState: StateFlow<TotalsBreakdownUiState> = combine(
        accountDao.observeAll(),
        currencyDao.observeAll(),
        currencyExchangeRateDao.observeAll(),
    ) { accounts, currencies, exchangeRates ->
        AccountTotalCalculator.calculateTotalsBreakdown(
            accounts = accounts,
            currencies = currencies.associateBy { it.id },
            exchangeRates = exchangeRates,
        ).toUiState()
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = TotalsBreakdownUiState(),
    )
}
