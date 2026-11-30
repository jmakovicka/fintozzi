package dev.jmakovicka.fintozzi.ui.blotter.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterCriteria
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterUtils
import dev.jmakovicka.fintozzi.data.preferences.AppPreferencesStore
import dev.jmakovicka.fintozzi.data.repository.BlotterRepository
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyExchangeRateDao
import dev.jmakovicka.fintozzi.ui.blotter.api.BlotterTotalsNavKey
import dev.jmakovicka.fintozzi.ui.common.TotalsBreakdownUiState
import dev.jmakovicka.fintozzi.ui.common.toUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel(assistedFactory = BlotterTotalsViewModel.Factory::class)
internal class BlotterTotalsViewModel @AssistedInject constructor(
    private val blotterRepository: BlotterRepository,
    private val appPreferencesStore: AppPreferencesStore,
    accountDao: AccountDao,
    currencyDao: CurrencyDao,
    categoryDao: CategoryDao,
    currencyExchangeRateDao: CurrencyExchangeRateDao,
    @Assisted private val navKey: BlotterTotalsNavKey,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(navKey: BlotterTotalsNavKey): BlotterTotalsViewModel
    }

    init {
        viewModelScope.launch {
            appPreferencesStore.loadFirstDayOfWeek()
        }
        viewModelScope.launch {
            appPreferencesStore.loadFiscalYearStart()
        }
    }

    val criteria: BlotterFilterCriteria = navKey.toFilterCriteria()

    val accountTitle: StateFlow<String?> = accountDao.observeAll()
        .map { accounts ->
            criteria.accountId?.let { id ->
                accounts.firstOrNull { it.id == id }?.title
            } ?: navKey.accountTitle
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = navKey.accountTitle,
        )

    private val referenceData = combine(
        blotterRepository.observeGlobalBlotterCount(),
        accountDao.observeAll(),
        currencyDao.observeAll(),
        categoryDao.observeAll(),
        currencyExchangeRateDao.observeAll(),
    ) { _, accounts, currencies, categories, _ ->
        Triple(accounts, currencies, categories)
    }

    val uiState: StateFlow<TotalsBreakdownUiState> = combine(
        referenceData,
        appPreferencesStore.firstDayOfWeek,
        appPreferencesStore.fiscalYearStart,
    ) { refs, firstDayOfWeek, fiscalYearStart ->
        Triple(refs, firstDayOfWeek, fiscalYearStart)
    }
        .mapLatest { (refs, firstDayOfWeek, fiscalYearStart) ->
            val (accounts, currencies, categories) = refs
            withContext(Dispatchers.Default) {
                val expandedCategoryIds = if (criteria.categoryIds.isEmpty()) {
                    emptySet()
                } else {
                    BlotterFilterUtils.expandCategoryIds(
                        selectedIds = criteria.categoryIds,
                        allCategories = categories,
                        includeSubCategories = criteria.includeSubCategories,
                    )
                }
                val today = Clock.System.now()
                    .toLocalDateTime(TimeZone.currentSystemDefault())
                    .date
                blotterRepository.getFilteredBlotterTotalsBreakdown(
                    criteria = criteria,
                    expandedCategoryIds = expandedCategoryIds,
                    accounts = accounts.associateBy { it.id },
                    currencies = currencies.associateBy { it.id },
                    today = today,
                    searchQuery = navKey.searchQuery,
                    firstDayOfWeek = firstDayOfWeek.resolveDayOfWeek(),
                    fiscalYearStart = fiscalYearStart,
                ).toUiState()
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = TotalsBreakdownUiState(),
        )
}
