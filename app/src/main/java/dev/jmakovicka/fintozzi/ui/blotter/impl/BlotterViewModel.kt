package dev.jmakovicka.fintozzi.ui.blotter.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.cachedIn
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.attribute.AttributeValueCodec
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterCriteria
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterUtils
import dev.jmakovicka.fintozzi.data.blotter.BlotterFormatting
import dev.jmakovicka.fintozzi.data.blotter.BlotterMassOperation
import dev.jmakovicka.fintozzi.data.blotter.BlotterMassSelectionState
import dev.jmakovicka.fintozzi.data.blotter.BlotterSubtotalCalculator
import dev.jmakovicka.fintozzi.data.blotter.BlotterSubtotalResult
import dev.jmakovicka.fintozzi.data.category.CategoryTreeHelper
import dev.jmakovicka.fintozzi.data.common.EntityFilterUtils
import dev.jmakovicka.fintozzi.data.format.MoneyFormatter
import dev.jmakovicka.fintozzi.data.preferences.AppPreferencesStore
import dev.jmakovicka.fintozzi.data.preferences.FirstDayOfWeek
import dev.jmakovicka.fintozzi.data.preferences.FiscalYearStart
import dev.jmakovicka.fintozzi.data.repository.BlotterRepository
import dev.jmakovicka.fintozzi.data.repository.BlotterTotalResult
import dev.jmakovicka.fintozzi.data.repository.BlotterTransactionDetails
import dev.jmakovicka.fintozzi.data.repository.TransactionRepository
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.observeRecentlyUsedCategoryIds
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyExchangeRateDao
import dev.jmakovicka.fintozzi.db.dao.PayeeDao
import dev.jmakovicka.fintozzi.db.dao.TagDao
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.AttributeType
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.searchableAliasText
import dev.jmakovicka.fintozzi.db.entities.Tag
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.db.views.BlotterEntry
import dev.jmakovicka.fintozzi.ui.common.TagBadgeUiModel
import dev.jmakovicka.fintozzi.ui.common.TransactionEntryKind
import dev.jmakovicka.fintozzi.ui.common.resolveTagBadges
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Clock
import kotlin.time.Instant

internal enum class BlotterAmountTone {
    POSITIVE,
    NEGATIVE,
    ZERO,
    TRANSFER;

    companion object {
        fun ofAmount(amount: Amount): BlotterAmountTone = when {
            amount.isPositive -> POSITIVE
            amount.isNegative -> NEGATIVE
            else -> ZERO
        }
    }
}

internal data class BlotterListItemUiModel(
    val id: TransactionId,
    val accountTitle: String?,
    val title: String,
    val kind: TransactionEntryKind,
    val status: TransactionStatus,
    val datetime: Instant,
    val formattedAmount: String,
    val amountTone: BlotterAmountTone,
    val formattedBalance: String?,
    val tags: List<TagBadgeUiModel> = emptyList(),
    val categoryTitle: String? = null,
    val payeeTitle: String? = null,
    val note: String? = null,
)

internal sealed interface AttributeDisplayValue {
    data class Text(val text: String) : AttributeDisplayValue
    data class BooleanFlag(val checked: Boolean) : AttributeDisplayValue
}

internal data class BlotterTransactionAttributeUiModel(
    val name: String,
    val value: AttributeDisplayValue,
)

internal data class BlotterSplitInfoUiModel(
    val id: TransactionId,
    val label: String?,
    val formattedAmount: String,
    val amountTone: BlotterAmountTone,
)

internal data class BlotterTransactionInfoUiModel(
    val id: TransactionId,
    val kind: TransactionEntryKind,
    val status: TransactionStatus,
    val datetime: Instant,
    val headerTitle: String?,
    val formattedPrimaryAmount: String,
    val amountTone: BlotterAmountTone,
    val formattedOriginalAmount: String? = null,
    val fromAccountTitle: String? = null,
    val formattedFromAmount: String? = null,
    val toAccountTitle: String? = null,
    val formattedToAmount: String? = null,
    val payeeTitle: String? = null,
    val categoryTitle: String? = null,
    val tags: List<TagBadgeUiModel> = emptyList(),
    val note: String? = null,
    val splits: List<BlotterSplitInfoUiModel> = emptyList(),
    val attributes: List<BlotterTransactionAttributeUiModel> = emptyList(),
)

internal data class BlotterTemplateUiModel(
    val id: TransactionId,
    val name: String,
    val subtitle: String?,
    val kind: TransactionEntryKind,
    val formattedAmount: String,
    val amountTone: BlotterAmountTone,
    val isZeroAmount: Boolean,
    val searchMetadata: String?,
)

internal sealed interface BlotterUiEvent {
    data class TransactionDuplicated(val transactionId: TransactionId) : BlotterUiEvent
    data class SavedAsTemplate(val templateId: TransactionId) : BlotterUiEvent
    data class CreatedFromTemplate(val transactionId: TransactionId) : BlotterUiEvent
    data class OpenTransactionEditor(val transactionId: TransactionId) : BlotterUiEvent
    data class MassOperationCompleted(
        val operation: BlotterMassOperation,
        val affectedCount: Int,
    ) : BlotterUiEvent

    data object MassOperationFailed : BlotterUiEvent
}

internal sealed interface BlotterTotalUiModel {
    data class Value(
        val formattedAmount: String,
        val tone: BlotterAmountTone,
    ) : BlotterTotalUiModel

    data object MissingRate : BlotterTotalUiModel
}

internal data class AccountFilterOption(
    val id: AccountId,
    val title: String,
    val currencySymbol: String,
    val isActive: Boolean,
)

internal data class CurrencyFilterOption(
    val id: CurrencyId,
    val name: String,
    val title: String,
    val symbol: String,
)

internal data class CategoryFilterOption(
    val id: CategoryId,
    val title: String,
    val depth: Int,
    val type: CategoryType,
    val displayTitle: String = title,
    val hasChildren: Boolean = false,
)

internal data class PayeeFilterOption(
    val id: PayeeId,
    val title: String,
    val isActive: Boolean,
    val searchKeywords: String? = null,
)

internal data class TagFilterOption(
    val id: TagId,
    val title: String,
    val color: Int?,
    val isActive: Boolean,
)

internal data class BlotterFilterOptions(
    val accounts: List<AccountFilterOption> = emptyList(),
    val currencies: List<CurrencyFilterOption> = emptyList(),
    val categories: List<CategoryFilterOption> = emptyList(),
    val recentCategoryIds: List<CategoryId> = emptyList(),
    val payees: List<PayeeFilterOption> = emptyList(),
    val tags: List<TagFilterOption> = emptyList(),
)

internal fun buildBlotterFilterOptions(
    accounts: List<Account>,
    currencies: List<Currency>,
    categories: List<dev.jmakovicka.fintozzi.db.entities.Category>,
    payees: List<Payee>,
    tags: List<Tag>,
    recentCategoryIds: List<CategoryId> = emptyList(),
): BlotterFilterOptions {
    val currencyById = currencies.associateBy { it.id }

    val accountOptions = accounts
        .sortedWith(EntityFilterUtils.ACCOUNT_COMPARATOR)
        .map { account ->
            AccountFilterOption(
                id = account.id,
                title = account.title,
                currencySymbol = currencyById[account.currencyId]?.symbol.orEmpty(),
                isActive = account.isActive,
            )
        }

    val currencyOptions = currencies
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

    val parentIdsWithChildren = categories.mapNotNullTo(HashSet()) { it.parentId }
    val categoryOptions = BlotterFilterUtils.flattenCategoryTree(categories)
        .map { node ->
            CategoryFilterOption(
                id = node.category.id,
                title = node.category.title,
                depth = node.depth,
                type = node.category.type,
                displayTitle = node.displayTitle,
                hasChildren = node.category.id in parentIdsWithChildren,
            )
        }

    val payeeOptions = payees
        .mapNotNull { payee ->
            val title = payee.title?.trim()?.takeIf(String::isNotEmpty) ?: return@mapNotNull null
            PayeeFilterOption(
                id = payee.id,
                title = title,
                isActive = payee.isActive,
                searchKeywords = payee.searchableAliasText(),
            )
        }
        .sortedWith(
            compareByDescending<PayeeFilterOption> { it.isActive }
                .thenBy { it.title.lowercase() },
        )

    val tagOptions = tags
        .mapNotNull { tag ->
            val title = tag.title?.trim()?.takeIf(String::isNotEmpty) ?: return@mapNotNull null
            TagFilterOption(id = tag.id, title = title, color = tag.color, isActive = tag.isActive)
        }
        .sortedWith(
            compareByDescending<TagFilterOption> { it.isActive }
                .thenBy { it.title.lowercase() },
        )

    return BlotterFilterOptions(
        accounts = accountOptions,
        currencies = currencyOptions,
        categories = categoryOptions,
        recentCategoryIds = recentCategoryIds,
        payees = payeeOptions,
        tags = tagOptions,
    )
}

private data class ReferenceEntities(
    val accounts: List<Account>,
    val currencies: List<Currency>,
    val categories: List<dev.jmakovicka.fintozzi.db.entities.Category>,
    val payees: List<Payee>,
    val tags: List<Tag>,
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel(assistedFactory = BlotterViewModel.Factory::class)
internal class BlotterViewModel @AssistedInject constructor(
    private val blotterRepository: BlotterRepository,
    private val transactionRepository: TransactionRepository,
    private val appPreferencesStore: AppPreferencesStore,
    accountDao: AccountDao,
    private val currencyDao: CurrencyDao,
    private val categoryDao: CategoryDao,
    payeeDao: PayeeDao,
    private val tagDao: TagDao,
    currencyExchangeRateDao: CurrencyExchangeRateDao,
    @Assisted fixedAccountId: Long?,
    @Assisted initialFilter: BlotterFilterCriteria,
    @Assisted val isMassOperationsMode: Boolean,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(
            fixedAccountId: Long?,
            initialFilter: BlotterFilterCriteria = BlotterFilterCriteria.EMPTY,
            isMassOperationsMode: Boolean = false,
        ): BlotterViewModel
    }

    private val lockedAccountId: AccountId? = fixedAccountId?.let(::AccountId)
    val isFilterEditable: Boolean = lockedAccountId == null

    private val currentPagingSource = AtomicReference<BlotterPagingSource<BlotterListItemUiModel>?>(null)
    private var detailsLoadJob: Job? = null

    private val _selectedTransactionInfo = MutableStateFlow<BlotterTransactionInfoUiModel?>(null)
    val selectedTransactionInfo: StateFlow<BlotterTransactionInfoUiModel?> = _selectedTransactionInfo.asStateFlow()

    private val _selection = MutableStateFlow(BlotterMassSelectionState.EMPTY)
    val selection: StateFlow<BlotterMassSelectionState> = _selection.asStateFlow()

    private val _isExecutingMassOp = MutableStateFlow(false)
    val isExecutingMassOp: StateFlow<Boolean> = _isExecutingMassOp.asStateFlow()

    private val _isSubtotalMode = MutableStateFlow(false)
    val isSubtotalMode: StateFlow<Boolean> = _isSubtotalMode.asStateFlow()

    private val _subtotalSelectedIds = MutableStateFlow<Set<TransactionId>>(emptySet())
    val subtotalSelectedIds: StateFlow<Set<TransactionId>> = _subtotalSelectedIds.asStateFlow()

    private val _subtotalFallbackCurrencyId = MutableStateFlow<CurrencyId?>(null)

    private val _uiEvents = MutableSharedFlow<BlotterUiEvent>(extraBufferCapacity = 1)
    val uiEvents: SharedFlow<BlotterUiEvent> = _uiEvents.asSharedFlow()

    private val _filter = MutableStateFlow(
        lockedAccountId?.let { BlotterFilterCriteria(accountId = it) } ?: initialFilter,
    )
    val filter: StateFlow<BlotterFilterCriteria> = _filter.asStateFlow()

    val firstDayOfWeek: StateFlow<FirstDayOfWeek> = appPreferencesStore.firstDayOfWeek
    val fiscalYearStart: StateFlow<FiscalYearStart> = appPreferencesStore.fiscalYearStart

    private val _isSearchVisible = MutableStateFlow(false)
    val isSearchVisible: StateFlow<Boolean> = _isSearchVisible.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val effectiveSearchQuery: Flow<String?> = _searchQuery
        .map { it.trim().takeIf(String::isNotEmpty) }
        .distinctUntilChanged()
        .debounce { query -> if (query == null) 0L else SEARCH_DEBOUNCE_MS }
        .distinctUntilChanged()

    val selectedAccountTitle: StateFlow<String?> = combine(
        _filter,
        accountDao.observeAll(),
    ) { criteria, accounts ->
        criteria.accountId?.let { id ->
            accounts.firstOrNull { it.id == id }?.title
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = null,
    )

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

    private val referenceEntities: Flow<ReferenceEntities> = combine(
        primaryReferenceEntities,
        secondaryReferenceEntities,
    ) { (accounts, currencies, categories), (payees, tags) ->
        ReferenceEntities(
            accounts = accounts,
            currencies = currencies,
            categories = categories,
            payees = payees,
            tags = tags,
        )
    }

    private val recentCategoryIds: Flow<List<CategoryId>> = _filter
        .map { it.accountId }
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
                    accounts = refs.accounts,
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

    private val calendarPrefs = combine(
        appPreferencesStore.firstDayOfWeek,
        appPreferencesStore.fiscalYearStart,
    ) { firstDayOfWeek, fiscalYearStart ->
        firstDayOfWeek to fiscalYearStart
    }

    val items: Flow<PagingData<BlotterListItemUiModel>> = combine(
        _filter,
        effectiveSearchQuery,
        calendarPrefs,
    ) { criteria, searchQuery, (firstDayOfWeek, fiscalYearStart) ->
        Triple(criteria, searchQuery, firstDayOfWeek to fiscalYearStart)
    }
        .flatMapLatest { (criteria, searchQuery, prefs) ->
            val (firstDayOfWeek, fiscalYearStart) = prefs
            val resolvedFirstDayOfWeek = firstDayOfWeek.resolveDayOfWeek()
            Pager(
                config = PagingConfig(
                    pageSize = PAGE_SIZE,
                    initialLoadSize = PAGE_SIZE,
                    prefetchDistance = PREFETCH_DISTANCE,
                    enablePlaceholders = true,
                    jumpThreshold = PAGE_SIZE * 2,
                ),
                pagingSourceFactory = {
                    var cachedCurrencies: Map<CurrencyId, Currency>? = null
                    var cachedAllCategories: List<dev.jmakovicka.fintozzi.db.entities.Category>? = null
                    var cachedCategoryDisplayNames: Map<CategoryId, String>? = null
                    var cachedExpandedCategories: Set<CategoryId>? = null
                    var cachedTagsById: Map<TagId, Tag>? = null
                    val today = Clock.System.now()
                        .toLocalDateTime(TimeZone.currentSystemDefault())
                        .date

                    suspend fun allCategories(): List<dev.jmakovicka.fintozzi.db.entities.Category> =
                        cachedAllCategories ?: categoryDao.getAll().also { cachedAllCategories = it }

                    suspend fun categoryDisplayNames(): Map<CategoryId, String> =
                        cachedCategoryDisplayNames ?: CategoryTreeHelper.buildDisambiguatedNames(allCategories())
                            .also { cachedCategoryDisplayNames = it }

                    suspend fun expandedCategoryIds(): Set<CategoryId> =
                        cachedExpandedCategories ?: run {
                            if (criteria.categoryIds.isEmpty()) {
                                emptySet()
                            } else {
                                BlotterFilterUtils.expandCategoryIds(
                                    selectedIds = criteria.categoryIds,
                                    allCategories = allCategories(),
                                    includeSubCategories = criteria.includeSubCategories,
                                )
                            }
                        }.also { cachedExpandedCategories = it }

                    BlotterPagingSource(
                        loadCount = {
                            blotterRepository.getFilteredBlotterCount(
                                criteria = criteria,
                                expandedCategoryIds = expandedCategoryIds(),
                                today = today,
                                searchQuery = searchQuery,
                                firstDayOfWeek = resolvedFirstDayOfWeek,
                                fiscalYearStart = fiscalYearStart,
                            )
                        },
                        loadPage = { limit, offset ->
                            val currencies = cachedCurrencies ?: currencyDao.getAll()
                                .associateBy { it.id }
                                .also { cachedCurrencies = it }
                            val displayNames = categoryDisplayNames()
                            val tagsById = cachedTagsById ?: tagDao.getAll()
                                .associateBy { it.id }
                                .also { cachedTagsById = it }

                            blotterRepository.getFilteredBlotterPage(
                                criteria = criteria,
                                expandedCategoryIds = expandedCategoryIds(),
                                today = today,
                                limit = limit,
                                offset = offset,
                                searchQuery = searchQuery,
                                firstDayOfWeek = resolvedFirstDayOfWeek,
                                fiscalYearStart = fiscalYearStart,
                            ).map { entry ->
                                entry.toBlotterListItemUiModel(
                                    currencies = currencies,
                                    categoryDisplayNames = displayNames,
                                    tagsById = tagsById,
                                    viewedAccountId = lockedAccountId,
                                )
                            }
                        },
                    ).also { currentPagingSource.set(it) }
                },
            ).flow
        }
        .cachedIn(viewModelScope)

    val total: StateFlow<BlotterTotalUiModel?> = if (isMassOperationsMode) {
        MutableStateFlow<BlotterTotalUiModel?>(null).asStateFlow()
    } else {
        combine(
            combine(_filter, effectiveSearchQuery, calendarPrefs) { criteria, query, prefs ->
                Triple(criteria, query, prefs)
            },
            blotterRepository.observeGlobalBlotterCount(),
            primaryReferenceEntities,
            currencyExchangeRateDao.observeAll(),
        ) { criteriaAndPrefs, _, (accounts, currencies, categories), _ ->
            Triple(criteriaAndPrefs, accounts to currencies, categories)
        }
            .mapLatest { (criteriaAndPrefs, accountsAndCurrencies, categories) ->
                val (criteria, searchQuery, prefs) = criteriaAndPrefs
                val (firstDayOfWeek, fiscalYearStart) = prefs
                withContext(Dispatchers.Default) {
                    val (accounts, currencies) = accountsAndCurrencies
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
                    when (
                        val result = blotterRepository.getFilteredBlotterTotal(
                            criteria = criteria,
                            expandedCategoryIds = expandedCategoryIds,
                            accounts = accounts.associateBy { it.id },
                            currencies = currencies.associateBy { it.id },
                            today = today,
                            searchQuery = searchQuery,
                            firstDayOfWeek = firstDayOfWeek.resolveDayOfWeek(),
                            fiscalYearStart = fiscalYearStart,
                        )
                    ) {
                        BlotterTotalResult.Empty -> null
                        BlotterTotalResult.MissingExchangeRate -> BlotterTotalUiModel.MissingRate
                        is BlotterTotalResult.Value -> BlotterTotalUiModel.Value(
                            formattedAmount = MoneyFormatter.formatAmount(result.money),
                            tone = BlotterAmountTone.ofAmount(result.money.amount),
                        )
                    }
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = null,
            )
    }

    val subtotal: StateFlow<BlotterTotalUiModel?> = if (isMassOperationsMode) {
        MutableStateFlow<BlotterTotalUiModel?>(null).asStateFlow()
    } else {
        combine(
            _isSubtotalMode,
            _subtotalSelectedIds,
            _subtotalFallbackCurrencyId,
            blotterRepository.observeGlobalBlotterCount(),
            combine(currencyDao.observeAll(), currencyExchangeRateDao.observeAll()) { currencies, rates ->
                currencies to rates
            },
        ) { active, selectedIds, fallbackCurrencyId, _, (currencies, exchangeRates) ->
            if (!active) {
                null
            } else {
                withContext(Dispatchers.Default) {
                    val entries = blotterRepository.getBlotterEntriesByIds(selectedIds)
                    if (entries.size < selectedIds.size) {
                        val existingIds = entries.mapTo(HashSet()) { it.transaction.id }
                        val pruned = selectedIds.filterTo(LinkedHashSet()) { it in existingIds }
                        if (pruned.size != selectedIds.size) {
                            _subtotalSelectedIds.value = pruned
                        }
                    }
                    val viewedAccountId = lockedAccountId ?: _filter.value.accountId
                    val lastTappedId = selectedIds.lastOrNull()
                    val resolvedFallback = (
                        entries.firstOrNull { it.transaction.id == lastTappedId }
                            ?: entries.firstOrNull()
                        )?.let { entry ->
                            BlotterSubtotalCalculator.resolveEntryAmount(entry, viewedAccountId).first
                        } ?: fallbackCurrencyId
                    if (resolvedFallback != null && resolvedFallback != _subtotalFallbackCurrencyId.value) {
                        _subtotalFallbackCurrencyId.value = resolvedFallback
                    }
                    when (
                        val result = BlotterSubtotalCalculator.calculate(
                            entries = entries,
                            currencies = currencies.associateBy { it.id },
                            exchangeRates = exchangeRates,
                            viewedAccountId = viewedAccountId,
                            fallbackCurrencyId = resolvedFallback,
                        )
                    ) {
                        BlotterSubtotalResult.Empty -> null
                        BlotterSubtotalResult.MissingExchangeRate -> BlotterTotalUiModel.MissingRate
                        is BlotterSubtotalResult.Value -> BlotterTotalUiModel.Value(
                            formattedAmount = MoneyFormatter.formatAmount(result.money),
                            tone = BlotterAmountTone.ofAmount(result.money.amount),
                        )
                    }
                }
            }
        }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = null,
            )
    }

    val itemsBeforeTodayCount: StateFlow<Int> = if (isMassOperationsMode) {
        MutableStateFlow(0).asStateFlow()
    } else {
        combine(
            combine(_filter, effectiveSearchQuery, calendarPrefs) { criteria, query, prefs ->
                Triple(criteria, query, prefs)
            },
            blotterRepository.observeGlobalBlotterCount(),
            categoryDao.observeAll(),
        ) { criteriaAndPrefs, _, categories ->
            criteriaAndPrefs to categories
        }
            .mapLatest { (criteriaAndPrefs, categories) ->
                val (criteria, searchQuery, prefs) = criteriaAndPrefs
                val (firstDayOfWeek, fiscalYearStart) = prefs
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
                    val timeZone = TimeZone.currentSystemDefault()
                    val today = Clock.System.now().toLocalDateTime(timeZone).date
                    val startOfToday = today.atStartOfDayIn(timeZone)
                    val endOfTodayExclusive = today.plus(1, DateTimeUnit.DAY).atStartOfDayIn(timeZone)
                    blotterRepository.getFilteredBlotterCount(
                        criteria = criteria,
                        expandedCategoryIds = expandedCategoryIds,
                        today = today,
                        searchQuery = searchQuery,
                        firstDayOfWeek = firstDayOfWeek.resolveDayOfWeek(),
                        fiscalYearStart = fiscalYearStart,
                        minDatetimeInclusive = if (criteria.isSortAscending) null else endOfTodayExclusive,
                        maxDatetimeExclusive = if (criteria.isSortAscending) startOfToday else null,
                    )
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = 0,
            )
    }

    val templates: StateFlow<List<BlotterTemplateUiModel>> = combine(
        blotterRepository.observeTemplates(),
        currencyDao.observeAll(),
        categoryDao.observeAll(),
        tagDao.observeAll(),
    ) { entries, currencies, categories, tags ->
        withContext(Dispatchers.Default) {
            val currencyById = currencies.associateBy { it.id }
            val categoryDisplayNames = CategoryTreeHelper.buildDisambiguatedNames(categories)
            val tagsById = tags.associateBy { it.id }
            entries.map { entry ->
                entry.toBlotterTemplateUiModel(
                    currencies = currencyById,
                    categoryDisplayNames = categoryDisplayNames,
                    tagsById = tagsById,
                )
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    init {
        viewModelScope.launch {
            appPreferencesStore.loadFirstDayOfWeek()
        }
        viewModelScope.launch {
            appPreferencesStore.loadFiscalYearStart()
        }
        viewModelScope.launch {
            combine(
                blotterRepository.observeGlobalBlotterCount(),
                currencyDao.observeAll(),
                categoryDao.observeAll(),
            ) { _, _, _ -> }
                .drop(1)
                .collect {
                    currentPagingSource.get()?.invalidate()
                }
        }
    }

    fun toggleSearch() {
        val nextVisible = !_isSearchVisible.value
        _isSearchVisible.value = nextVisible
        if (!nextVisible) {
            _searchQuery.value = ""
        }
    }

    fun closeSearch() {
        _isSearchVisible.value = false
        _searchQuery.value = ""
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun clearSearch() {
        _searchQuery.value = ""
    }

    fun applyFilter(criteria: BlotterFilterCriteria) {
        if (!isFilterEditable) return
        _filter.value = criteria.copy(
            noteQuery = criteria.normalizedNoteQuery,
            reportsOnly = _filter.value.reportsOnly,
        )
        if (isMassOperationsMode) {
            _selection.value = BlotterMassSelectionState.EMPTY
        }
    }

    fun clearFilter() {
        if (!isFilterEditable) return
        _filter.value = BlotterFilterCriteria.EMPTY.copy(reportsOnly = _filter.value.reportsOnly)
        if (isMassOperationsMode) {
            _selection.value = BlotterMassSelectionState.EMPTY
        }
    }

    fun toggleSelection(transactionId: TransactionId) {
        if (!isMassOperationsMode || _isExecutingMassOp.value) return
        _selection.value = _selection.value.toggle(transactionId)
    }

    fun selectAll() {
        if (!isMassOperationsMode || _isExecutingMassOp.value) return
        _selection.value = _selection.value.selectAll()
    }

    fun clearSelection() {
        if (!isMassOperationsMode || _isExecutingMassOp.value) return
        _selection.value = BlotterMassSelectionState.EMPTY
    }

    fun enterSubtotalMode(initialTransactionId: TransactionId) {
        if (isMassOperationsMode) return
        _isSubtotalMode.value = true
        _subtotalSelectedIds.value = linkedSetOf(initialTransactionId)
    }

    fun toggleSubtotalSelection(transactionId: TransactionId) {
        if (isMassOperationsMode || !_isSubtotalMode.value) return
        val current = _subtotalSelectedIds.value
        val updated = LinkedHashSet(current)
        if (!updated.remove(transactionId)) {
            updated.add(transactionId)
        }
        _subtotalSelectedIds.value = updated
    }

    fun clearSubtotalSelection() {
        if (isMassOperationsMode || !_isSubtotalMode.value) return
        _subtotalSelectedIds.value = emptySet()
    }

    fun exitSubtotalMode() {
        _isSubtotalMode.value = false
        _subtotalSelectedIds.value = emptySet()
        _subtotalFallbackCurrencyId.value = null
    }

    fun executeMassOperation(operation: BlotterMassOperation) {
        if (!isMassOperationsMode || _isExecutingMassOp.value) return
        val currentSelection = _selection.value
        if (!currentSelection.allSelected && currentSelection.toggledIds.isEmpty()) return
        val criteria = _filter.value

        _isExecutingMassOp.value = true
        viewModelScope.launch {
            try {
                val targetIds = if (currentSelection.allSelected) {
                    val expandedCategoryIds = if (criteria.categoryIds.isEmpty()) {
                        emptySet()
                    } else {
                        BlotterFilterUtils.expandCategoryIds(
                            selectedIds = criteria.categoryIds,
                            allCategories = categoryDao.getAll(),
                            includeSubCategories = criteria.includeSubCategories,
                        )
                    }
                    val today = Clock.System.now()
                        .toLocalDateTime(TimeZone.currentSystemDefault())
                        .date
                    val firstDayOfWeek = appPreferencesStore.loadFirstDayOfWeek().resolveDayOfWeek()
                    val fiscalYearStart = appPreferencesStore.loadFiscalYearStart()
                    val allMatchingIds = blotterRepository.getFilteredBlotterTransactionIds(
                        criteria = criteria,
                        expandedCategoryIds = expandedCategoryIds,
                        today = today,
                        firstDayOfWeek = firstDayOfWeek,
                        fiscalYearStart = fiscalYearStart,
                    )
                    currentSelection.resolveSelectedIds(allMatchingIds)
                } else {
                    currentSelection.toggledIds.toList()
                }

                val affectedCount = if (targetIds.isEmpty()) {
                    0
                } else {
                    when (operation) {
                        BlotterMassOperation.CLEAR -> transactionRepository.massUpdateTransactionStatus(
                            transactionIds = targetIds,
                            status = TransactionStatus.CLEARED,
                        )
                        BlotterMassOperation.RECONCILE -> transactionRepository.massUpdateTransactionStatus(
                            transactionIds = targetIds,
                            status = TransactionStatus.RECONCILED,
                        )
                        BlotterMassOperation.DELETE -> transactionRepository.massDeleteTransactions(
                            transactionIds = targetIds,
                        )
                    }
                }

                _selection.value = BlotterMassSelectionState.EMPTY
                currentPagingSource.get()?.invalidate()
                if (affectedCount > 0) {
                    _uiEvents.tryEmit(
                        BlotterUiEvent.MassOperationCompleted(
                            operation = operation,
                            affectedCount = affectedCount,
                        ),
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                _uiEvents.tryEmit(BlotterUiEvent.MassOperationFailed)
            } finally {
                _isExecutingMassOp.value = false
            }
        }
    }

    fun selectTransaction(item: BlotterListItemUiModel) {
        detailsLoadJob?.cancel()
        _selectedTransactionInfo.value = item.toPlaceholderTransactionInfoUiModel()
        detailsLoadJob = viewModelScope.launch {
            val details = withContext(Dispatchers.Default) {
                val txDetails = blotterRepository.getTransactionDetails(item.id) ?: return@withContext null
                val currencies = currencyDao.getAll().associateBy { it.id }
                val categoryDisplayNames = CategoryTreeHelper.buildDisambiguatedNames(categoryDao.getAll())
                val tagsById = tagDao.getAll().associateBy { it.id }
                txDetails.toTransactionInfoUiModel(
                    currencies = currencies,
                    categoryDisplayNames = categoryDisplayNames,
                    tagsById = tagsById,
                )
            }
            if (details != null) {
                _selectedTransactionInfo.value = details
            }
        }
    }

    fun dismissTransactionActions() {
        detailsLoadJob?.cancel()
        detailsLoadJob = null
        _selectedTransactionInfo.value = null
    }

    fun deleteTransaction(transactionId: TransactionId) {
        viewModelScope.launch {
            transactionRepository.deleteTransaction(transactionId)
        }
    }

    fun duplicateTransaction(transactionId: TransactionId) {
        viewModelScope.launch {
            val duplicatedId = transactionRepository.duplicateTransaction(transactionId)
            if (duplicatedId != null) {
                _uiEvents.tryEmit(BlotterUiEvent.TransactionDuplicated(duplicatedId))
            }
        }
    }

    fun saveAsTemplate(transactionId: TransactionId, templateName: String) {
        viewModelScope.launch {
            val templateId = transactionRepository.saveAsTemplate(
                transactionId = transactionId,
                templateName = templateName,
            )
            if (templateId != null) {
                _uiEvents.tryEmit(BlotterUiEvent.SavedAsTemplate(templateId))
            }
        }
    }

    fun createFromTemplate(
        templateId: TransactionId,
        editAfterCreation: Boolean = false,
    ) {
        viewModelScope.launch {
            val created = transactionRepository.createTransactionFromTemplate(templateId)
            if (created != null) {
                val event = if (editAfterCreation || created.isZeroAmount) {
                    BlotterUiEvent.OpenTransactionEditor(created.transactionId)
                } else {
                    BlotterUiEvent.CreatedFromTemplate(created.transactionId)
                }
                _uiEvents.tryEmit(event)
            }
        }
    }

    fun clearTransaction(transactionId: TransactionId) {
        viewModelScope.launch {
            transactionRepository.updateTransactionStatus(
                transactionId = transactionId,
                status = TransactionStatus.CLEARED,
            )
        }
    }

    fun reconcileTransaction(transactionId: TransactionId) {
        viewModelScope.launch {
            transactionRepository.updateTransactionStatus(
                transactionId = transactionId,
                status = TransactionStatus.RECONCILED,
            )
        }
    }

    private companion object {
        const val PAGE_SIZE = 60
        const val PREFETCH_DISTANCE = 20
        const val SEARCH_DEBOUNCE_MS = 250L
    }
}

internal fun BlotterEntry.toBlotterListItemUiModel(
    currencies: Map<CurrencyId, Currency>,
    locale: Locale = Locale.getDefault(),
    categoryDisplayNames: Map<CategoryId, String> = emptyMap(),
    tagsById: Map<TagId, Tag> = emptyMap(),
    viewedAccountId: AccountId? = null,
): BlotterListItemUiModel {
    val tx = transaction
    val fromCurrency = currencies[fromAccount.currencyId]
    val toAccountId = tx.toAccountId
    val toAccountRef = toAccount
    val isTransfer = toAccountId != null && toAccountRef != null
    val resolvedTags = resolveTagBadges(tagIds, tagsById)

    if (isTransfer) {
        val toCurrency = currencies[toAccountRef.currencyId]
        return BlotterListItemUiModel(
            id = tx.id,
            accountTitle = null,
            title = BlotterFormatting.formatTransferTitle(
                fromAccountId = tx.fromAccountId,
                fromAccountTitle = fromAccount.title,
                toAccountId = toAccountId,
                toAccountTitle = toAccountRef.title,
                viewedAccountId = viewedAccountId,
            ),
            kind = TransactionEntryKind.TRANSFER,
            status = tx.status,
            datetime = tx.datetime,
            formattedAmount = BlotterFormatting.formatTransferAmount(
                fromAmount = tx.fromAmount,
                fromCurrency = fromCurrency,
                toAmount = tx.toAmount,
                toCurrency = toCurrency,
                locale = locale,
            ),
            amountTone = BlotterAmountTone.TRANSFER,
            formattedBalance = BlotterFormatting.formatTransferBalance(
                fromBalance = fromAccountBalance,
                fromCurrency = fromCurrency,
                toBalance = toAccountBalance,
                toCurrency = toCurrency,
                locale = locale,
            ),
            tags = resolvedTags,
        )
    }

    val originalCurrency = tx.originalCurrencyId?.let { currencies[it] }
    val kind = TransactionEntryKind.of(
        isTransfer = false,
        isSplitParent = tx.isSplitParent,
        fromAmount = tx.fromAmount,
        categoryType = category?.type,
    )
    val resolvedCategoryTitle = tx.categoryId?.let { categoryDisplayNames[it] } ?: category?.title

    val title = if (tx.isSplitParent) {
        BlotterFormatting.formatSplitTitle(
            payeeTitle = payeeTitle,
            note = tx.note,
        )
    } else {
        BlotterFormatting.formatRegularTitle(
            categoryTitle = resolvedCategoryTitle,
            payeeTitle = payeeTitle,
            note = tx.note,
        )
    }

    return BlotterListItemUiModel(
        id = tx.id,
        accountTitle = fromAccount.title,
        title = title,
        kind = kind,
        status = tx.status,
        datetime = tx.datetime,
        formattedAmount = BlotterFormatting.formatRegularAmount(
            fromAmount = tx.fromAmount,
            fromCurrency = fromCurrency,
            originalFromAmount = tx.originalFromAmount,
            originalCurrency = originalCurrency,
            locale = locale,
        ),
        amountTone = BlotterAmountTone.ofAmount(tx.fromAmount),
        formattedBalance = fromAccountBalance?.let { balance ->
            MoneyFormatter.formatAmount(balance, fromCurrency, addPlus = false, locale = locale)
        },
        tags = resolvedTags,
        categoryTitle = if (tx.isSplitParent) null else resolvedCategoryTitle?.trim()?.takeIf(String::isNotEmpty),
        payeeTitle = payeeTitle?.trim()?.takeIf(String::isNotEmpty),
        note = tx.note?.trim()?.takeIf(String::isNotEmpty),
    )
}

internal fun BlotterListItemUiModel.toPlaceholderTransactionInfoUiModel(): BlotterTransactionInfoUiModel =
    BlotterTransactionInfoUiModel(
        id = id,
        kind = kind,
        status = status,
        datetime = datetime,
        headerTitle = when (kind) {
            TransactionEntryKind.TRANSFER, TransactionEntryKind.SPLIT -> null
            else -> title.takeIf(String::isNotEmpty)
        },
        formattedPrimaryAmount = formattedAmount,
        amountTone = amountTone,
        fromAccountTitle = accountTitle,
        tags = tags,
    )

internal fun BlotterTransactionDetails.toTransactionInfoUiModel(
    currencies: Map<CurrencyId, Currency>,
    locale: Locale = Locale.getDefault(),
    categoryDisplayNames: Map<CategoryId, String> = emptyMap(),
    tagsById: Map<TagId, Tag> = emptyMap(),
): BlotterTransactionInfoUiModel {
    val tx = entry.transaction
    val fromCurrency = currencies[entry.fromAccount.currencyId]
    val toAccountRef = entry.toAccount
    val isTransfer = tx.toAccountId != null && toAccountRef != null

    val trimmedPayee = entry.payeeTitle?.trim()?.takeIf(String::isNotEmpty)
    val resolvedCategory = tx.categoryId?.let { categoryDisplayNames[it] } ?: entry.category?.title
    val trimmedCategory = resolvedCategory?.trim()?.takeIf(String::isNotEmpty)
    val resolvedTags = resolveTagBadges(
        tagIds = if (tx.isSplitParent && entry.tagIds.isEmpty()) {
            splits.flatMap { it.tagIds }
        } else {
            entry.tagIds
        },
        tagsById = tagsById,
    )
    val trimmedNote = tx.note?.trim()?.takeIf(String::isNotEmpty)

    val mappedAttributes = attributes.mapNotNull { attr ->
        val name = attr.name?.trim()?.takeIf(String::isNotEmpty) ?: return@mapNotNull null
        val displayValue: AttributeDisplayValue? = when (attr.type) {
            AttributeType.CHECKBOX -> {
                val checked = AttributeValueCodec.parseCheckboxDefault(attr.value)
                val (checkedLabel, uncheckedLabel) =
                    AttributeValueCodec.parseCheckboxLabels(attr.listValues)
                if (checkedLabel.isNotEmpty() && uncheckedLabel.isNotEmpty()) {
                    AttributeDisplayValue.Text(if (checked) checkedLabel else uncheckedLabel)
                } else {
                    AttributeDisplayValue.BooleanFlag(checked)
                }
            }
            else -> attr.value?.trim()?.takeIf(String::isNotEmpty)?.let(AttributeDisplayValue::Text)
        }
        displayValue?.let { BlotterTransactionAttributeUiModel(name = name, value = it) }
    }

    if (isTransfer) {
        val toCurrency = currencies[toAccountRef.currencyId]
        return BlotterTransactionInfoUiModel(
            id = tx.id,
            kind = TransactionEntryKind.TRANSFER,
            status = tx.status,
            datetime = tx.datetime,
            headerTitle = null,
            formattedPrimaryAmount = BlotterFormatting.formatTransferAmount(
                fromAmount = tx.fromAmount,
                fromCurrency = fromCurrency,
                toAmount = tx.toAmount,
                toCurrency = toCurrency,
                locale = locale,
            ),
            amountTone = BlotterAmountTone.TRANSFER,
            fromAccountTitle = entry.fromAccount.title,
            formattedFromAmount = MoneyFormatter.formatAmount(
                amount = tx.fromAmount,
                currency = fromCurrency,
                addPlus = true,
                locale = locale,
            ),
            toAccountTitle = toAccountRef.title,
            formattedToAmount = MoneyFormatter.formatAmount(
                amount = tx.toAmount,
                currency = toCurrency,
                addPlus = true,
                locale = locale,
            ),
            payeeTitle = trimmedPayee,
            categoryTitle = trimmedCategory,
            tags = resolvedTags,
            note = trimmedNote,
            attributes = mappedAttributes,
        )
    }

    val originalCurrency = tx.originalCurrencyId?.let { currencies[it] }
    val kind = TransactionEntryKind.of(
        isTransfer = false,
        isSplitParent = tx.isSplitParent,
        fromAmount = tx.fromAmount,
        categoryType = entry.category?.type,
    )

    val mappedSplits = splits.map { splitEntry ->
        val splitTx = splitEntry.transaction
        val splitFromCurrency = currencies[splitEntry.fromAccount.currencyId]
        val splitToAccount = splitEntry.toAccount
        val splitNote = splitTx.note?.trim()?.takeIf(String::isNotEmpty)

        if (splitTx.toAccountId != null && splitToAccount != null) {
            val splitToCurrency = currencies[splitToAccount.currencyId]
            val baseLabel = BlotterFormatting.formatTransferTitle(
                fromAccountTitle = splitEntry.fromAccount.title,
                toAccountTitle = splitToAccount.title,
            )
            val label = if (splitNote != null) "$baseLabel ($splitNote)" else baseLabel
            BlotterSplitInfoUiModel(
                id = splitTx.id,
                label = label,
                formattedAmount = BlotterFormatting.formatTransferAmount(
                    fromAmount = splitTx.fromAmount,
                    fromCurrency = splitFromCurrency,
                    toAmount = splitTx.toAmount,
                    toCurrency = splitToCurrency,
                    locale = locale,
                ),
                amountTone = BlotterAmountTone.TRANSFER,
            )
        } else {
            val resolvedSplitCategory = splitTx.categoryId?.let { categoryDisplayNames[it] }
                ?: splitEntry.category?.title
            val splitCategory = resolvedSplitCategory?.trim()?.takeIf(String::isNotEmpty)
            val label = when {
                splitCategory != null && splitNote != null -> "$splitCategory ($splitNote)"
                splitCategory != null -> splitCategory
                splitNote != null -> splitNote
                else -> null
            }
            BlotterSplitInfoUiModel(
                id = splitTx.id,
                label = label,
                formattedAmount = MoneyFormatter.formatAmount(
                    amount = splitTx.fromAmount,
                    currency = splitFromCurrency,
                    addPlus = true,
                    locale = locale,
                ),
                amountTone = BlotterAmountTone.ofAmount(splitTx.fromAmount),
            )
        }
    }

    return BlotterTransactionInfoUiModel(
        id = tx.id,
        kind = kind,
        status = tx.status,
        datetime = tx.datetime,
        headerTitle = if (tx.isSplitParent) null else trimmedCategory,
        formattedPrimaryAmount = MoneyFormatter.formatAmount(
            amount = tx.fromAmount,
            currency = fromCurrency,
            addPlus = true,
            locale = locale,
        ),
        amountTone = BlotterAmountTone.ofAmount(tx.fromAmount),
        formattedOriginalAmount = originalCurrency?.let { currency ->
            MoneyFormatter.formatAmount(
                amount = tx.originalFromAmount,
                currency = currency,
                addPlus = true,
                locale = locale,
            )
        },
        fromAccountTitle = entry.fromAccount.title,
        payeeTitle = trimmedPayee,
        tags = resolvedTags,
        note = trimmedNote,
        splits = mappedSplits,
        attributes = mappedAttributes,
    )
}

internal fun BlotterEntry.toBlotterTemplateUiModel(
    currencies: Map<CurrencyId, Currency>,
    locale: Locale = Locale.getDefault(),
    categoryDisplayNames: Map<CategoryId, String> = emptyMap(),
    tagsById: Map<TagId, Tag> = emptyMap(),
): BlotterTemplateUiModel {
    val listItem = toBlotterListItemUiModel(currencies, locale, categoryDisplayNames, tagsById)
    val tx = transaction
    val explicitName = tx.templateName?.trim()?.takeIf(String::isNotEmpty)
    val displayName = explicitName ?: listItem.title
    val resolvedCategoryTitle = tx.categoryId?.let { categoryDisplayNames[it] } ?: category?.title

    val toAccountRef = toAccount
    val isTransfer = tx.toAccountId != null && toAccountRef != null
    val subtitleParts = buildList {
        if (isTransfer) {
            add(
                BlotterFormatting.formatTransferTitle(
                    fromAccountTitle = fromAccount.title,
                    toAccountTitle = toAccountRef.title,
                ),
            )
        } else {
            add(fromAccount.title)
        }
        resolvedCategoryTitle?.trim()?.takeIf(String::isNotEmpty)?.let(::add)
        payeeTitle?.trim()?.takeIf(String::isNotEmpty)?.let(::add)
        tx.note?.trim()?.takeIf(String::isNotEmpty)?.let(::add)
    }.distinct()
        .filterNot { it.equals(displayName, ignoreCase = true) }

    val searchMetadata = (listOfNotNull(
        fromAccount.title,
        toAccountRef?.title,
        resolvedCategoryTitle,
        payeeTitle,
        tx.note,
    ) + listItem.tags.map { it.title })
        .map { it.trim() }
        .filter(String::isNotEmpty)
        .distinct()
        .joinToString(" ")
        .ifBlank { null }

    return BlotterTemplateUiModel(
        id = tx.id,
        name = displayName,
        subtitle = subtitleParts.joinToString(" · ").ifBlank { null },
        kind = listItem.kind,
        formattedAmount = listItem.formattedAmount,
        amountTone = listItem.amountTone,
        isZeroAmount = tx.fromAmount.isZero,
        searchMetadata = searchMetadata,
    )
}
