package dev.jmakovicka.fintozzi.ui.reports.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterCriteria
import dev.jmakovicka.fintozzi.data.category.CategoryTreeHelper
import dev.jmakovicka.fintozzi.data.preferences.AppPreferencesStore
import dev.jmakovicka.fintozzi.data.preferences.FirstDayOfWeek
import dev.jmakovicka.fintozzi.data.preferences.FiscalYearStart
import dev.jmakovicka.fintozzi.data.reports.BarReportData
import dev.jmakovicka.fintozzi.data.reports.BarReportKind
import dev.jmakovicka.fintozzi.data.reports.ReportFilterStore
import dev.jmakovicka.fintozzi.data.reports.ReportIncomeExpenseMode
import dev.jmakovicka.fintozzi.data.reports.SavedReportFilterState
import dev.jmakovicka.fintozzi.data.repository.BlotterRepository
import dev.jmakovicka.fintozzi.data.repository.ReportRepository
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.observeRecentlyUsedCategoryIds
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyExchangeRateDao
import dev.jmakovicka.fintozzi.db.dao.PayeeDao
import dev.jmakovicka.fintozzi.db.dao.TagDao
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.Tag
import dev.jmakovicka.fintozzi.ui.blotter.impl.BlotterFilterOptions
import dev.jmakovicka.fintozzi.ui.blotter.impl.buildBlotterFilterOptions
import dev.jmakovicka.fintozzi.ui.reports.api.BarReportNavKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

internal data class BarReportUiState(
    val kind: BarReportKind,
    val mode: ReportIncomeExpenseMode,
    val parentCategoryId: CategoryId? = null,
    val parentCategoryTitle: String? = null,
    val filter: BlotterFilterCriteria = BlotterFilterCriteria.EMPTY,
    val data: BarReportData = BarReportData.empty(kind = kind, mode = mode),
    val isLoading: Boolean = true,
)

private data class ReportReferenceEntities(
    val accounts: List<Account>,
    val currencies: List<Currency>,
    val categories: List<Category>,
    val payees: List<Payee>,
    val tags: List<Tag>,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel(assistedFactory = BarReportViewModel.Factory::class)
internal class BarReportViewModel @AssistedInject constructor(
    private val reportRepository: ReportRepository,
    private val reportFilterStore: ReportFilterStore,
    private val appPreferencesStore: AppPreferencesStore,
    blotterRepository: BlotterRepository,
    accountDao: AccountDao,
    currencyDao: CurrencyDao,
    categoryDao: CategoryDao,
    payeeDao: PayeeDao,
    tagDao: TagDao,
    currencyExchangeRateDao: CurrencyExchangeRateDao,
    @Assisted private val navKey: BarReportNavKey,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(navKey: BarReportNavKey): BarReportViewModel
    }

    val kind: BarReportKind = navKey.kind
    val parentCategoryId: CategoryId? = navKey.parentCategoryId?.let(::CategoryId)
    val parentCategoryTitle: String? = navKey.parentCategoryTitle
    private val shouldPersistFilter: Boolean = parentCategoryId == null

    private fun sanitizeFilter(criteria: BlotterFilterCriteria): BlotterFilterCriteria =
        if (kind == BarReportKind.BY_PERIOD) criteria.copy(period = null) else criteria

    private val initialFilterState: SavedReportFilterState? = if (shouldPersistFilter) {
        reportFilterStore.peek(kind)
    } else {
        SavedReportFilterState(
            filter = sanitizeFilter(navKey.toFilterCriteria()),
            mode = navKey.initialMode,
        )
    }

    private val _filterState = MutableStateFlow(initialFilterState)

    val firstDayOfWeek: StateFlow<FirstDayOfWeek> = appPreferencesStore.firstDayOfWeek
    val fiscalYearStart: StateFlow<FiscalYearStart> = appPreferencesStore.fiscalYearStart

    init {
        viewModelScope.launch {
            appPreferencesStore.loadFirstDayOfWeek()
        }
        viewModelScope.launch {
            appPreferencesStore.loadFiscalYearStart()
        }
        if (shouldPersistFilter && _filterState.value == null) {
            viewModelScope.launch {
                val loaded = reportFilterStore.load(kind)
                _filterState.compareAndSet(null, loaded)
            }
        }
    }

    private val primaryReferenceEntities = combine(
        accountDao.observeAll(),
        currencyDao.observeAll(),
        categoryDao.observeAll(),
    ) { accounts, currencies, categories ->
        Triple(accounts, currencies, categories)
    }

    private val secondaryReferenceEntities = combine(
        payeeDao.observeAll(),
        tagDao.observeAll(),
    ) { payees, tags ->
        payees to tags
    }

    private val referenceEntities: Flow<ReportReferenceEntities> = combine(
        primaryReferenceEntities,
        secondaryReferenceEntities,
    ) { (accounts, currencies, categories), (payees, tags) ->
        ReportReferenceEntities(
            accounts = accounts,
            currencies = currencies,
            categories = categories,
            payees = payees,
            tags = tags,
        )
    }

    private val recentCategoryIds: Flow<List<CategoryId>> = _filterState
        .map { it?.filter?.accountId }
        .distinctUntilChanged()
        .flatMapLatest { accountId ->
            categoryDao.observeRecentlyUsedCategoryIds(accountId)
        }

    val filterOptions: StateFlow<BlotterFilterOptions> = combine(
        referenceEntities,
        recentCategoryIds,
    ) { refs, recentIds ->
        refs to recentIds
    }
        .mapLatest { (refs, recentIds) ->
            withContext(Dispatchers.Default) {
                buildBlotterFilterOptions(
                    accounts = refs.accounts.filter { it.isIncludeIntoReports },
                    currencies = refs.currencies,
                    categories = refs.categories,
                    payees = refs.payees,
                    tags = refs.tags,
                    recentCategoryIds = recentIds,
                )
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = BlotterFilterOptions(),
        )

    private val reportInputs = combine(
        _filterState.filterNotNull(),
        blotterRepository.observeGlobalBlotterCount(),
        currencyExchangeRateDao.observeAll(),
        appPreferencesStore.firstDayOfWeek,
        appPreferencesStore.fiscalYearStart,
    ) { savedState, _, _, firstDayOfWeek, fiscalYearStart ->
        Triple(savedState, firstDayOfWeek, fiscalYearStart)
    }

    val uiState: StateFlow<BarReportUiState> = combine(
        reportInputs,
        referenceEntities,
    ) { inputs, refs ->
        inputs to refs
    }
        .mapLatest { (inputs, refs) ->
            val (savedState, firstDayOfWeek, fiscalYearStart) = inputs
            withContext(Dispatchers.Default) {
                val criteria = savedState.filter
                val reportMode = savedState.mode
                val timeZone = TimeZone.currentSystemDefault()
                val today = Clock.System.now().toLocalDateTime(timeZone).date
                val resolvedParentTitle = parentCategoryId?.let { id ->
                    CategoryTreeHelper.buildDisambiguatedNames(refs.categories)[id]
                        ?: refs.categories.firstOrNull { it.id == id }?.title
                } ?: parentCategoryTitle

                val data = reportRepository.getBarReport(
                    kind = kind,
                    mode = reportMode,
                    criteria = criteria,
                    parentCategoryId = parentCategoryId,
                    categories = refs.categories,
                    currencies = refs.currencies.associateBy { it.id },
                    payees = refs.payees.associateBy { it.id },
                    tags = refs.tags.associateBy { it.id },
                    today = today,
                    timeZone = timeZone,
                    firstDayOfWeek = firstDayOfWeek.resolveDayOfWeek(),
                    fiscalYearStart = fiscalYearStart,
                )

                BarReportUiState(
                    kind = kind,
                    mode = reportMode,
                    parentCategoryId = parentCategoryId,
                    parentCategoryTitle = resolvedParentTitle,
                    filter = criteria,
                    data = data,
                    isLoading = false,
                )
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = BarReportUiState(
                kind = kind,
                mode = initialFilterState?.mode ?: navKey.initialMode,
                parentCategoryId = parentCategoryId,
                parentCategoryTitle = parentCategoryTitle,
                filter = initialFilterState?.filter ?: BlotterFilterCriteria.EMPTY,
                isLoading = true,
            ),
        )

    fun setMode(mode: ReportIncomeExpenseMode) {
        updateFilterState { current -> current.copy(mode = mode) }
    }

    fun applyFilter(criteria: BlotterFilterCriteria) {
        val sanitized = sanitizeFilter(criteria)
        updateFilterState { current -> current.copy(filter = sanitized) }
    }

    fun clearFilter() {
        updateFilterState { current -> current.copy(filter = BlotterFilterCriteria.EMPTY) }
    }

    private fun updateFilterState(
        transform: (SavedReportFilterState) -> SavedReportFilterState,
    ) {
        val current = _filterState.value ?: SavedReportFilterState(mode = navKey.initialMode)
        val updated = transform(current)
        _filterState.value = updated
        if (shouldPersistFilter) {
            reportFilterStore.save(kind, updated)
        }
    }
}
