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
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterCriteria
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterUtils
import dev.jmakovicka.fintozzi.data.blotter.BlotterFormatting
import dev.jmakovicka.fintozzi.data.format.MoneyFormatter
import dev.jmakovicka.fintozzi.data.repository.BlotterRepository
import dev.jmakovicka.fintozzi.data.repository.BlotterTotalResult
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyExchangeRateDao
import dev.jmakovicka.fintozzi.db.dao.LocationDao
import dev.jmakovicka.fintozzi.db.dao.PayeeDao
import dev.jmakovicka.fintozzi.db.dao.ProjectDao
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Location
import dev.jmakovicka.fintozzi.db.entities.LocationId
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.Project
import dev.jmakovicka.fintozzi.db.entities.ProjectId
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.db.views.BlotterEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Clock
import kotlin.time.Instant

internal enum class BlotterEntryKind {
    INCOME,
    EXPENSE,
    TRANSFER,
    SPLIT,
    NEUTRAL,
}

internal enum class BlotterAmountTone {
    POSITIVE,
    NEGATIVE,
    ZERO,
    TRANSFER;

    companion object {
        fun ofAmount(amount: Long): BlotterAmountTone = when {
            amount > 0L -> POSITIVE
            amount < 0L -> NEGATIVE
            else -> ZERO
        }
    }
}

internal data class BlotterListItemUiModel(
    val id: TransactionId,
    val accountTitle: String?,
    val title: String,
    val kind: BlotterEntryKind,
    val status: TransactionStatus,
    val datetime: Instant,
    val formattedAmount: String,
    val amountTone: BlotterAmountTone,
    val formattedBalance: String?,
)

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
    val isActive: Boolean,
)

internal data class PayeeFilterOption(
    val id: PayeeId,
    val title: String,
    val isActive: Boolean,
)

internal data class ProjectFilterOption(
    val id: ProjectId,
    val title: String,
    val isActive: Boolean,
)

internal data class LocationFilterOption(
    val id: LocationId,
    val name: String,
    val isActive: Boolean,
)

internal data class BlotterFilterOptions(
    val accounts: List<AccountFilterOption> = emptyList(),
    val currencies: List<CurrencyFilterOption> = emptyList(),
    val categories: List<CategoryFilterOption> = emptyList(),
    val payees: List<PayeeFilterOption> = emptyList(),
    val projects: List<ProjectFilterOption> = emptyList(),
    val locations: List<LocationFilterOption> = emptyList(),
)

private data class ReferenceEntities(
    val accounts: List<Account>,
    val currencies: List<Currency>,
    val categories: List<dev.jmakovicka.fintozzi.db.entities.Category>,
    val payees: List<Payee>,
    val projects: List<Project>,
    val locations: List<Location>,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel(assistedFactory = BlotterViewModel.Factory::class)
internal class BlotterViewModel @AssistedInject constructor(
    private val blotterRepository: BlotterRepository,
    accountDao: AccountDao,
    private val currencyDao: CurrencyDao,
    private val categoryDao: CategoryDao,
    payeeDao: PayeeDao,
    projectDao: ProjectDao,
    locationDao: LocationDao,
    currencyExchangeRateDao: CurrencyExchangeRateDao,
    @Assisted fixedAccountId: Long?,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(fixedAccountId: Long?): BlotterViewModel
    }

    private val lockedAccountId: AccountId? = fixedAccountId?.let(::AccountId)
    val isFilterEditable: Boolean = lockedAccountId == null

    private val currentPagingSource = AtomicReference<BlotterPagingSource<BlotterListItemUiModel>?>(null)

    private val _filter = MutableStateFlow(
        lockedAccountId?.let { BlotterFilterCriteria(accountId = it) } ?: BlotterFilterCriteria.EMPTY,
    )
    val filter: StateFlow<BlotterFilterCriteria> = _filter.asStateFlow()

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
        projectDao.observeAll(),
        locationDao.observeAll(),
    ) { payees, projects, locations ->
        Triple(payees, projects, locations)
    }

    private val referenceEntities: Flow<ReferenceEntities> = combine(
        primaryReferenceEntities,
        secondaryReferenceEntities,
    ) { (accounts, currencies, categories), (payees, projects, locations) ->
        ReferenceEntities(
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
                    .sortedWith(
                        compareByDescending<Account> { it.isActive }
                            .thenByDescending { it.sortOrder }
                            .thenBy { it.title.lowercase() }
                    )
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
                            .thenBy { it.name.lowercase() }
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
                            .thenBy { it.title.lowercase() }
                    )

                val projectOptions = refs.projects
                    .mapNotNull { project ->
                        val title = project.title?.trim()?.takeIf(String::isNotEmpty) ?: return@mapNotNull null
                        ProjectFilterOption(id = project.id, title = title, isActive = project.isActive)
                    }
                    .sortedWith(
                        compareByDescending<ProjectFilterOption> { it.isActive }
                            .thenBy { it.title.lowercase() }
                    )

                val locationOptions = refs.locations
                    .mapNotNull { location ->
                        val name = location.name.trim().takeIf(String::isNotEmpty) ?: return@mapNotNull null
                        LocationFilterOption(id = location.id, name = name, isActive = location.isActive)
                    }
                    .sortedWith(
                        compareByDescending<LocationFilterOption> { it.isActive }
                            .thenBy { it.name.lowercase() }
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

    val items: Flow<PagingData<BlotterListItemUiModel>> = _filter
        .flatMapLatest { criteria ->
            Pager(
                config = PagingConfig(
                    pageSize = PAGE_SIZE,
                    initialLoadSize = PAGE_SIZE,
                    prefetchDistance = PREFETCH_DISTANCE,
                    enablePlaceholders = false,
                ),
                pagingSourceFactory = {
                    var cachedCurrencies: Map<CurrencyId, Currency>? = null
                    var cachedExpandedCategories: Set<CategoryId>? = null
                    val today = Clock.System.now()
                        .toLocalDateTime(TimeZone.currentSystemDefault())
                        .date

                    BlotterPagingSource { limit, offset ->
                        val currencies = cachedCurrencies ?: currencyDao.getAll()
                            .associateBy { it.id }
                            .also { cachedCurrencies = it }
                        val expandedCategoryIds = cachedExpandedCategories ?: run {
                            if (criteria.categoryIds.isEmpty()) {
                                emptySet()
                            } else {
                                BlotterFilterUtils.expandCategoryIds(
                                    selectedIds = criteria.categoryIds,
                                    allCategories = categoryDao.getAll(),
                                )
                            }
                        }.also { cachedExpandedCategories = it }

                        blotterRepository.getFilteredBlotterPage(
                            criteria = criteria,
                            expandedCategoryIds = expandedCategoryIds,
                            today = today,
                            limit = limit,
                            offset = offset,
                        ).map { entry -> entry.toBlotterListItemUiModel(currencies) }
                    }.also { currentPagingSource.set(it) }
                },
            ).flow
        }
        .cachedIn(viewModelScope)

    val total: StateFlow<BlotterTotalUiModel?> = combine(
        _filter,
        blotterRepository.observeGlobalBlotterCount(),
        primaryReferenceEntities,
        currencyExchangeRateDao.observeAll(),
    ) { criteria, _, (accounts, currencies, categories), _ ->
        Triple(criteria, accounts to currencies, categories)
    }
        .mapLatest { (criteria, accountsAndCurrencies, categories) ->
            withContext(Dispatchers.Default) {
                val (accounts, currencies) = accountsAndCurrencies
                val expandedCategoryIds = if (criteria.categoryIds.isEmpty()) {
                    emptySet()
                } else {
                    BlotterFilterUtils.expandCategoryIds(criteria.categoryIds, categories)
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
                    )
                ) {
                    BlotterTotalResult.Empty -> null
                    BlotterTotalResult.MissingExchangeRate -> BlotterTotalUiModel.MissingRate
                    is BlotterTotalResult.Value -> BlotterTotalUiModel.Value(
                        formattedAmount = MoneyFormatter.formatAmount(result.amount, result.currency),
                        tone = BlotterAmountTone.ofAmount(result.amount),
                    )
                }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null,
        )

    init {
        viewModelScope.launch {
            combine(
                blotterRepository.observeGlobalBlotterCount(),
                currencyDao.observeAll(),
            ) { _, _ -> }
                .drop(1)
                .collect {
                    currentPagingSource.get()?.invalidate()
                }
        }
    }

    fun applyFilter(criteria: BlotterFilterCriteria) {
        if (!isFilterEditable) return
        _filter.value = criteria.copy(noteQuery = criteria.normalizedNoteQuery)
    }

    fun clearFilter() {
        if (!isFilterEditable) return
        _filter.value = BlotterFilterCriteria.EMPTY
    }

    private companion object {
        const val PAGE_SIZE = 60
        const val PREFETCH_DISTANCE = 20
    }
}

internal fun BlotterEntry.toBlotterListItemUiModel(
    currencies: Map<CurrencyId, Currency>,
    locale: Locale = Locale.getDefault(),
): BlotterListItemUiModel {
    val tx = transaction
    val fromCurrency = currencies[fromAccount.currencyId]
    val toAccountRef = toAccount
    val isTransfer = tx.toAccountId != null && toAccountRef != null

    if (isTransfer) {
        val toCurrency = currencies[toAccountRef.currencyId]
        return BlotterListItemUiModel(
            id = tx.id,
            accountTitle = null,
            title = BlotterFormatting.formatTransferTitle(
                fromAccountTitle = fromAccount.title,
                toAccountTitle = toAccountRef.title,
            ),
            kind = BlotterEntryKind.TRANSFER,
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
        )
    }

    val originalCurrency = tx.originalCurrencyId?.let { currencies[it] }
    val kind = when {
        tx.isSplitParent -> BlotterEntryKind.SPLIT
        tx.fromAmount > 0L -> BlotterEntryKind.INCOME
        tx.fromAmount < 0L -> BlotterEntryKind.EXPENSE
        category?.type == CategoryType.INCOME -> BlotterEntryKind.INCOME
        category?.type == CategoryType.EXPENSE -> BlotterEntryKind.EXPENSE
        else -> BlotterEntryKind.NEUTRAL
    }

    val title = if (tx.isSplitParent) {
        BlotterFormatting.formatSplitTitle(
            payeeTitle = payeeTitle,
            locationName = locationName,
            note = tx.note,
        )
    } else {
        BlotterFormatting.formatRegularTitle(
            categoryTitle = category?.title,
            payeeTitle = payeeTitle,
            locationName = locationName,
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
    )
}
