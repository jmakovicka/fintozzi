package dev.jmakovicka.fintozzi.ui.reports.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterCriteria
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterUtils
import dev.jmakovicka.fintozzi.data.common.EntityFilterUtils
import dev.jmakovicka.fintozzi.data.reports.BarReportData
import dev.jmakovicka.fintozzi.data.reports.BarReportKind
import dev.jmakovicka.fintozzi.data.reports.ReportFilterStore
import dev.jmakovicka.fintozzi.data.reports.ReportIncomeExpenseMode
import dev.jmakovicka.fintozzi.data.reports.SavedReportFilterState
import dev.jmakovicka.fintozzi.data.repository.BlotterRepository
import dev.jmakovicka.fintozzi.data.repository.ReportRepository
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyExchangeRateDao
import dev.jmakovicka.fintozzi.db.dao.LocationDao
import dev.jmakovicka.fintozzi.db.dao.PayeeDao
import dev.jmakovicka.fintozzi.db.dao.ProjectDao
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.Location
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.Project
import dev.jmakovicka.fintozzi.ui.blotter.impl.AccountFilterOption
import dev.jmakovicka.fintozzi.ui.blotter.impl.BlotterFilterOptions
import dev.jmakovicka.fintozzi.ui.blotter.impl.CategoryFilterOption
import dev.jmakovicka.fintozzi.ui.blotter.impl.CurrencyFilterOption
import dev.jmakovicka.fintozzi.ui.blotter.impl.LocationFilterOption
import dev.jmakovicka.fintozzi.ui.blotter.impl.PayeeFilterOption
import dev.jmakovicka.fintozzi.ui.blotter.impl.ProjectFilterOption
import dev.jmakovicka.fintozzi.ui.reports.api.BarReportNavKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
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
    val projects: List<Project>,
    val locations: List<Location>,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel(assistedFactory = BarReportViewModel.Factory::class)
internal class BarReportViewModel @AssistedInject constructor(
    private val reportRepository: ReportRepository,
    private val reportFilterStore: ReportFilterStore,
    blotterRepository: BlotterRepository,
    accountDao: AccountDao,
    currencyDao: CurrencyDao,
    categoryDao: CategoryDao,
    payeeDao: PayeeDao,
    projectDao: ProjectDao,
    locationDao: LocationDao,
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

    init {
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
        projectDao.observeAll(),
        locationDao.observeAll(),
    ) { payees, projects, locations ->
        Triple(payees, projects, locations)
    }

    private val referenceEntities: Flow<ReportReferenceEntities> = combine(
        primaryReferenceEntities,
        secondaryReferenceEntities,
    ) { (accounts, currencies, categories), (payees, projects, locations) ->
        ReportReferenceEntities(
            accounts = accounts,
            currencies = currencies,
            categories = categories,
            payees = payees,
            projects = projects,
            locations = locations,
        )
    }

    val filterOptions: StateFlow<BlotterFilterOptions> = referenceEntities
        .mapLatest { refs ->
            withContext(Dispatchers.Default) {
                val currencyById = refs.currencies.associateBy { it.id }

                val accountOptions = refs.accounts
                    .sortedWith(EntityFilterUtils.ACCOUNT_COMPARATOR)
                    .map { account ->
                        AccountFilterOption(
                            id = account.id,
                            title = account.title,
                            currencySymbol = currencyById[account.currencyId]?.symbol.orEmpty(),
                            isActive = account.isActive,
                        )
                    }

                val currencyOptions = refs.currencies
                    .sortedWith(
                        compareByDescending<Currency> { it.isDefault }
                            .thenBy { it.name.lowercase() },
                    )
                    .map { currency ->
                        CurrencyFilterOption(
                            id = currency.id,
                            name = currency.name,
                            title = currency.title,
                            symbol = currency.symbol,
                        )
                    }

                val categoryOptions = BlotterFilterUtils.flattenCategoryTree(refs.categories)
                    .map { node ->
                        CategoryFilterOption(
                            id = node.category.id,
                            title = node.category.title,
                            depth = node.depth,
                            type = node.category.type,
                            isActive = node.category.isActive,
                        )
                    }

                val payeeOptions = refs.payees
                    .mapNotNull { payee ->
                        val title = payee.title?.trim()?.takeIf(String::isNotEmpty) ?: return@mapNotNull null
                        PayeeFilterOption(id = payee.id, title = title, isActive = payee.isActive)
                    }
                    .sortedWith(
                        compareByDescending<PayeeFilterOption> { it.isActive }
                            .thenBy { it.title.lowercase() },
                    )

                val projectOptions = refs.projects
                    .mapNotNull { project ->
                        val title = project.title?.trim()?.takeIf(String::isNotEmpty) ?: return@mapNotNull null
                        ProjectFilterOption(id = project.id, title = title, isActive = project.isActive)
                    }
                    .sortedWith(
                        compareByDescending<ProjectFilterOption> { it.isActive }
                            .thenBy { it.title.lowercase() },
                    )

                val locationOptions = refs.locations
                    .mapNotNull { location ->
                        val name = location.name.trim().takeIf(String::isNotEmpty) ?: return@mapNotNull null
                        LocationFilterOption(id = location.id, name = name, isActive = location.isActive)
                    }
                    .sortedWith(
                        compareByDescending<LocationFilterOption> { it.isActive }
                            .thenBy { it.name.lowercase() },
                    )

                BlotterFilterOptions(
                    accounts = accountOptions,
                    currencies = currencyOptions,
                    categories = categoryOptions,
                    payees = payeeOptions,
                    projects = projectOptions,
                    locations = locationOptions,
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
    ) { savedState, _, _ ->
        savedState
    }

    val uiState: StateFlow<BarReportUiState> = combine(
        reportInputs,
        referenceEntities,
    ) { savedState, refs ->
        savedState to refs
    }
        .mapLatest { (savedState, refs) ->
            withContext(Dispatchers.Default) {
                val criteria = savedState.filter
                val reportMode = savedState.mode
                val timeZone = TimeZone.currentSystemDefault()
                val today = Clock.System.now().toLocalDateTime(timeZone).date
                val resolvedParentTitle = parentCategoryTitle
                    ?: parentCategoryId?.let { id ->
                        refs.categories.firstOrNull { it.id == id }?.title
                    }

                val data = reportRepository.getBarReport(
                    kind = kind,
                    mode = reportMode,
                    criteria = criteria,
                    parentCategoryId = parentCategoryId,
                    categories = refs.categories,
                    currencies = refs.currencies.associateBy { it.id },
                    payees = refs.payees.associateBy { it.id },
                    locations = refs.locations.associateBy { it.id },
                    projects = refs.projects.associateBy { it.id },
                    today = today,
                    timeZone = timeZone,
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
