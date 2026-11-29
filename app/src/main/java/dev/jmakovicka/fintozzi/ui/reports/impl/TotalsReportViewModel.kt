package dev.jmakovicka.fintozzi.ui.reports.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.account.AccountTotalCalculator
import dev.jmakovicka.fintozzi.data.account.AccountsTotalResult
import dev.jmakovicka.fintozzi.data.common.EntityFilterUtils
import dev.jmakovicka.fintozzi.data.reports.ReportFilterStore
import dev.jmakovicka.fintozzi.data.reports.TotalsAccountOption
import dev.jmakovicka.fintozzi.data.reports.TotalsChartData
import dev.jmakovicka.fintozzi.data.reports.TotalsSeriesSelection
import dev.jmakovicka.fintozzi.data.reports.TotalsTimeRange
import dev.jmakovicka.fintozzi.data.reports.TotalsTimeSeriesCalculator
import dev.jmakovicka.fintozzi.data.repository.BlotterRepository
import dev.jmakovicka.fintozzi.data.repository.ReportRepository
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyExchangeRateDao
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import javax.inject.Inject
import kotlin.time.Clock

internal data class TotalsReportUiState(
    val isLoading: Boolean = true,
    val selection: TotalsSeriesSelection = TotalsSeriesSelection.TotalNetWorth,
    val range: TotalsTimeRange = TotalsTimeRange.ONE_YEAR,
    val chartData: TotalsChartData = TotalsChartData.empty(),
    val netWorthAmount: Amount? = null,
    val netWorthCurrency: Currency? = null,
    val includedActiveAccountCount: Int = 0,
    val accounts: List<TotalsAccountOption> = emptyList(),
)

private data class TotalsSourceSnapshot(
    val selection: TotalsSeriesSelection,
    val range: TotalsTimeRange,
    val accounts: List<Account>,
    val currencies: List<Currency>,
    val exchangeRates: List<CurrencyExchangeRate>,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
internal class TotalsReportViewModel @Inject constructor(
    private val reportRepository: ReportRepository,
    private val reportFilterStore: ReportFilterStore,
    blotterRepository: BlotterRepository,
    accountDao: AccountDao,
    currencyDao: CurrencyDao,
    currencyExchangeRateDao: CurrencyExchangeRateDao,
) : ViewModel() {

    private val _selection = MutableStateFlow<TotalsSeriesSelection>(TotalsSeriesSelection.TotalNetWorth)
    private val initialRange = reportFilterStore.peekTotalsRange()
    private val _range = MutableStateFlow(initialRange)

    init {
        if (_range.value == null) {
            viewModelScope.launch {
                val loaded = reportFilterStore.loadTotalsRange()
                _range.compareAndSet(null, loaded)
            }
        }
    }

    private val dataSnapshot = combine(
        accountDao.observeAll(),
        currencyDao.observeAll(),
        currencyExchangeRateDao.observeAll(),
        blotterRepository.observeGlobalBlotterCount(),
    ) { accounts, currencies, exchangeRates, _ ->
        Triple(accounts, currencies, exchangeRates)
    }

    val uiState: StateFlow<TotalsReportUiState> = combine(
        _selection,
        _range.filterNotNull(),
        dataSnapshot,
    ) { selection, range, (accounts, currencies, exchangeRates) ->
        TotalsSourceSnapshot(
            selection = selection,
            range = range,
            accounts = accounts,
            currencies = currencies,
            exchangeRates = exchangeRates,
        )
    }
        .mapLatest { snapshot ->
            withContext(Dispatchers.Default) {
                val currencyMap = snapshot.currencies.associateBy { it.id }
                val reportAccounts = snapshot.accounts
                    .filter { it.isIncludeIntoReports }
                    .sortedWith(EntityFilterUtils.ACCOUNT_COMPARATOR)
                val accountOptions = reportAccounts.map { account ->
                    TotalsAccountOption(
                        account = account,
                        currency = currencyMap[account.currencyId],
                        includedInNetWorth = TotalsTimeSeriesCalculator.isIncludedInNetWorth(account),
                    )
                }

                // If the currently selected account was deleted or excluded from reports, fall back to Total Net Worth.
                val effectiveSelection = when (val sel = snapshot.selection) {
                    TotalsSeriesSelection.TotalNetWorth -> sel
                    is TotalsSeriesSelection.SingleAccount -> {
                        if (reportAccounts.any { it.id == sel.accountId }) {
                            sel
                        } else {
                            TotalsSeriesSelection.TotalNetWorth
                        }
                    }
                }

                val timeZone = TimeZone.currentSystemDefault()
                val today = Clock.System.now().toLocalDateTime(timeZone).date

                val chartData = reportRepository.getTotalsTimeSeries(
                    selection = effectiveSelection,
                    range = snapshot.range,
                    accounts = reportAccounts,
                    currencies = currencyMap,
                    exchangeRates = snapshot.exchangeRates,
                    today = today,
                    timeZone = timeZone,
                )

                val homeTotal = AccountTotalCalculator.calculateHomeTotal(
                    accounts = reportAccounts,
                    currencies = currencyMap,
                    exchangeRates = snapshot.exchangeRates,
                )
                val (netWorthAmount, netWorthCurrency) = when (homeTotal) {
                    is AccountsTotalResult.Value -> homeTotal.amount to homeTotal.currency
                    is AccountsTotalResult.MissingExchangeRate -> null to homeTotal.homeCurrency
                    AccountsTotalResult.Empty -> null to null
                }

                TotalsReportUiState(
                    isLoading = false,
                    selection = effectiveSelection,
                    range = snapshot.range,
                    chartData = chartData,
                    netWorthAmount = netWorthAmount,
                    netWorthCurrency = netWorthCurrency,
                    includedActiveAccountCount = reportAccounts.count { it.isActive && it.isIncludeIntoTotals },
                    accounts = accountOptions,
                )
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = TotalsReportUiState(
                isLoading = true,
                range = initialRange ?: TotalsTimeRange.ONE_YEAR,
            ),
        )

    fun selectTotalNetWorth() {
        _selection.value = TotalsSeriesSelection.TotalNetWorth
    }

    fun selectAccount(accountId: AccountId) {
        _selection.value = TotalsSeriesSelection.SingleAccount(accountId)
    }

    fun selectRange(range: TotalsTimeRange) {
        _range.value = range
        reportFilterStore.saveTotalsRange(range)
    }
}
