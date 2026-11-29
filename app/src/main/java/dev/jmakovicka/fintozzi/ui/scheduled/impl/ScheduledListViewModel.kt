package dev.jmakovicka.fintozzi.ui.scheduled.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.blotter.BlotterFormatting
import dev.jmakovicka.fintozzi.data.category.CategoryTreeHelper
import dev.jmakovicka.fintozzi.data.format.MoneyFormatter
import dev.jmakovicka.fintozzi.data.repository.BlotterRepository
import dev.jmakovicka.fintozzi.data.repository.TransactionRepository
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledExecutionMode
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledNotificationOptions
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledRecurrence
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledTransactionScheduler
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.TagDao
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Tag
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.db.views.BlotterEntry
import dev.jmakovicka.fintozzi.ui.common.AmountSign
import dev.jmakovicka.fintozzi.ui.common.TagBadgeUiModel
import dev.jmakovicka.fintozzi.ui.common.TransactionEntryKind
import dev.jmakovicka.fintozzi.ui.common.resolveTagBadges
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Clock
import kotlin.time.Instant

internal data class ScheduledListItemUiModel(
    val id: TransactionId,
    val kind: TransactionEntryKind,
    val accountTitle: String?,
    val title: String,
    val formattedAmount: String,
    val amountSign: AmountSign,
    val isTransfer: Boolean,
    val datetime: Instant,
    val nextOccurrence: Instant?,
    val isUpcoming: Boolean,
    val recurrence: ScheduledRecurrence?,
    val isNotificationsEnabled: Boolean,
    val status: TransactionStatus,
    val searchMetadata: String,
)

internal data class ScheduledSplitInfoUiModel(
    val id: TransactionId,
    val title: String,
    val formattedAmount: String,
    val amountSign: AmountSign,
    val isTransfer: Boolean,
)

internal data class ScheduledTransactionDetailsUiModel(
    val id: TransactionId,
    val kind: TransactionEntryKind,
    val headerTitle: String?,
    val formattedPrimaryAmount: String,
    val amountSign: AmountSign,
    val isTransfer: Boolean,
    val datetime: Instant,
    val nextOccurrence: Instant?,
    val isUpcoming: Boolean,
    val recurrence: ScheduledRecurrence?,
    val isNotificationsEnabled: Boolean,
    val status: TransactionStatus,
    val fromAccountTitle: String?,
    val formattedFromAmount: String?,
    val toAccountTitle: String?,
    val formattedToAmount: String?,
    val formattedOriginalAmount: String?,
    val categoryTitle: String?,
    val payeeTitle: String?,
    val tags: List<TagBadgeUiModel>,
    val note: String?,
    val splits: List<ScheduledSplitInfoUiModel>,
)

internal data class ScheduledListUiState(
    val isLoading: Boolean = true,
    val items: List<ScheduledListItemUiModel> = emptyList(),
    val searchQuery: String = "",
    val isSearchVisible: Boolean = false,
    val selectedDetails: ScheduledTransactionDetailsUiModel? = null,
    val isMutating: Boolean = false,
)

internal sealed interface ScheduledUiEvent {
    data object TransactionPostedNow : ScheduledUiEvent
    data object ActionFailed : ScheduledUiEvent
}

@HiltViewModel
internal class ScheduledListViewModel @Inject constructor(
    private val blotterRepository: BlotterRepository,
    private val transactionRepository: TransactionRepository,
    private val scheduledTransactionScheduler: ScheduledTransactionScheduler,
    private val currencyDao: CurrencyDao,
    private val categoryDao: CategoryDao,
    private val tagDao: TagDao,
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val isSearchVisible = MutableStateFlow(false)
    private val selectedDetails = MutableStateFlow<ScheduledTransactionDetailsUiModel?>(null)
    private val isMutating = MutableStateFlow(false)

    private val _events = Channel<ScheduledUiEvent>(Channel.BUFFERED)
    val events: Flow<ScheduledUiEvent> = _events.receiveAsFlow()

    val uiState: StateFlow<ScheduledListUiState> = combine(
        blotterRepository.observeScheduledTransactions(),
        combine(
            currencyDao.observeAll(),
            categoryDao.observeAll(),
            tagDao.observeAll(),
        ) { currencies, categories, tags ->
            Triple(currencies, categories, tags)
        },
        searchQuery,
        isSearchVisible,
        combine(selectedDetails, isMutating) { details, mutating -> details to mutating },
    ) { entries, (currencies, categories, tags), query, searchOpen, (details, mutating) ->
        val currencyMap = currencies.associateBy { it.id }
        val categoryDisplayNames = CategoryTreeHelper.buildDisambiguatedNames(categories)
        val tagsById = tags.associateBy { it.id }
        val now = Clock.System.now()
        val mapped = entries.map { entry ->
            entry.toScheduledListItem(currencyMap, now, categoryDisplayNames, tagsById)
        }
            .sortedWith(
                compareBy<ScheduledListItemUiModel> { !it.isUpcoming }
                    .thenBy { if (it.isUpcoming) it.nextOccurrence else Instant.DISTANT_FUTURE }
                    .thenByDescending { it.datetime }
                    .thenByDescending { it.id.value },
            )

        ScheduledListUiState(
            isLoading = false,
            items = mapped,
            searchQuery = query,
            isSearchVisible = searchOpen,
            selectedDetails = details,
            isMutating = mutating,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ScheduledListUiState(),
    )

    fun toggleSearch() {
        val next = !isSearchVisible.value
        isSearchVisible.value = next
        if (!next) {
            searchQuery.value = ""
        }
    }

    fun onSearchQueryChanged(query: String) {
        searchQuery.value = query
    }

    fun onRowClick(transactionId: TransactionId) {
        viewModelScope.launch {
            try {
                val details = blotterRepository.getTransactionDetails(transactionId) ?: return@launch
                val currencyMap = currencyDao.getAll().associateBy { it.id }
                val categoryDisplayNames = CategoryTreeHelper.buildDisambiguatedNames(categoryDao.getAll())
                val tagsById = tagDao.getAll().associateBy { it.id }
                val now = Clock.System.now()
                selectedDetails.value = details.toDetailsUiModel(
                    currencyMap,
                    now,
                    categoryDisplayNames,
                    tagsById,
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                _events.trySend(ScheduledUiEvent.ActionFailed)
            }
        }
    }

    fun dismissDetails() {
        selectedDetails.value = null
    }

    fun postTransactionNow(transactionId: TransactionId) {
        if (isMutating.value) return
        isMutating.update { true }
        viewModelScope.launch {
            try {
                val created = transactionRepository.duplicateTransaction(transactionId)
                selectedDetails.value = null
                if (created != null) {
                    _events.trySend(ScheduledUiEvent.TransactionPostedNow)
                } else {
                    _events.trySend(ScheduledUiEvent.ActionFailed)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                _events.trySend(ScheduledUiEvent.ActionFailed)
            } finally {
                isMutating.update { false }
            }
        }
    }

    fun deleteScheduledTransaction(transactionId: TransactionId) {
        if (isMutating.value) return
        isMutating.update { true }
        viewModelScope.launch {
            try {
                val deleted = transactionRepository.deleteTransaction(transactionId)
                selectedDetails.value = null
                if (deleted) {
                    scheduledTransactionScheduler.enqueueImmediateSync(ScheduledExecutionMode.NORMAL)
                } else {
                    _events.trySend(ScheduledUiEvent.ActionFailed)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                _events.trySend(ScheduledUiEvent.ActionFailed)
            } finally {
                isMutating.update { false }
            }
        }
    }
}

private fun BlotterEntry.toScheduledListItem(
    currenciesById: Map<CurrencyId, Currency>,
    now: Instant,
    categoryDisplayNames: Map<CategoryId, String> = emptyMap(),
    tagsById: Map<TagId, Tag> = emptyMap(),
): ScheduledListItemUiModel {
    val tx = transaction
    val isTransfer = toAccount != null
    val isSplit = tx.isSplitParent && !isTransfer
    val fromCurrency = currenciesById[fromAccount.currencyId]
    val toCurrency = toAccount?.let { currenciesById[it.currencyId] }
    val origCurrency = tx.originalCurrencyId?.let { currenciesById[it] }
    val resolvedCategoryTitle = tx.categoryId?.let { categoryDisplayNames[it] } ?: category?.title

    val kind = TransactionEntryKind.of(
        isTransfer = isTransfer,
        isSplitParent = isSplit,
        fromAmount = tx.fromAmount,
    )
    val amountSign = AmountSign.of(tx.fromAmount)

    val title = when {
        isTransfer -> BlotterFormatting.formatTransferTitle(fromAccount.title, toAccount.title)
        isSplit -> BlotterFormatting.formatSplitTitle(payeeTitle = payeeTitle, note = tx.note)
        else -> BlotterFormatting.formatRegularTitle(
            categoryTitle = resolvedCategoryTitle,
            payeeTitle = payeeTitle,
            note = tx.note,
        )
    }

    val formattedAmount = if (isTransfer) {
        BlotterFormatting.formatTransferAmount(
            fromAmount = tx.fromAmount,
            fromCurrency = fromCurrency,
            toAmount = tx.toAmount,
            toCurrency = toCurrency,
        )
    } else {
        BlotterFormatting.formatRegularAmount(
            fromAmount = tx.fromAmount,
            fromCurrency = fromCurrency,
            originalFromAmount = tx.originalFromAmount,
            originalCurrency = origCurrency,
        )
    }

    val parsedRecurrence = ScheduledRecurrence.parse(tx.recurrence)?.takeIf { it.isRecurring }
    val nextOccurrence = ScheduledRecurrence.computeNextScheduledOccurrence(
        datetime = tx.datetime,
        recurrenceRaw = tx.recurrence,
        lastRecurrenceMillis = tx.lastRecurrence,
        now = now,
    )
    val isUpcoming = nextOccurrence != null && nextOccurrence >= now

    val resolvedTagTitles = resolveTagBadges(tagIds, tagsById).map { it.title }
    val searchMetadata = (listOfNotNull(
        fromAccount.title,
        toAccount?.title,
        resolvedCategoryTitle,
        payeeTitle,
        tx.note,
    ) + resolvedTagTitles).joinToString(separator = " ")

    return ScheduledListItemUiModel(
        id = tx.id,
        kind = kind,
        accountTitle = if (isTransfer) null else fromAccount.title,
        title = title,
        formattedAmount = formattedAmount,
        amountSign = amountSign,
        isTransfer = isTransfer,
        datetime = tx.datetime,
        nextOccurrence = nextOccurrence,
        isUpcoming = isUpcoming,
        recurrence = parsedRecurrence,
        isNotificationsEnabled = ScheduledNotificationOptions.isEnabled(tx.notificationOptions),
        status = tx.status,
        searchMetadata = searchMetadata,
    )
}

private fun dev.jmakovicka.fintozzi.data.repository.BlotterTransactionDetails.toDetailsUiModel(
    currenciesById: Map<CurrencyId, Currency>,
    now: Instant,
    categoryDisplayNames: Map<CategoryId, String> = emptyMap(),
    tagsById: Map<TagId, Tag> = emptyMap(),
): ScheduledTransactionDetailsUiModel {
    val tx = entry.transaction
    val isTransfer = entry.toAccount != null
    val isSplit = tx.isSplitParent && !isTransfer
    val fromCurrency = currenciesById[entry.fromAccount.currencyId]
    val toCurrency = entry.toAccount?.let { currenciesById[it.currencyId] }
    val origCurrency = tx.originalCurrencyId?.let { currenciesById[it] }
    val resolvedCategoryTitle = tx.categoryId?.let { categoryDisplayNames[it] } ?: entry.category?.title

    val kind = TransactionEntryKind.of(
        isTransfer = isTransfer,
        isSplitParent = isSplit,
        fromAmount = tx.fromAmount,
    )
    val amountSign = AmountSign.of(tx.fromAmount)

    val headerTitle = when {
        isTransfer -> BlotterFormatting.formatTransferTitle(entry.fromAccount.title, entry.toAccount.title)
        isSplit -> BlotterFormatting.formatSplitTitle(payeeTitle = entry.payeeTitle, note = tx.note)
        else -> resolvedCategoryTitle ?: entry.payeeTitle ?: tx.note
    }

    val formattedPrimaryAmount = if (isTransfer) {
        BlotterFormatting.formatTransferAmount(
            fromAmount = tx.fromAmount,
            fromCurrency = fromCurrency,
            toAmount = tx.toAmount,
            toCurrency = toCurrency,
        )
    } else {
        MoneyFormatter.formatAmount(
            amount = tx.fromAmount,
            currency = fromCurrency,
            addPlus = true,
        )
    }

    val parsedRecurrence = ScheduledRecurrence.parse(tx.recurrence)?.takeIf { it.isRecurring }
    val nextOccurrence = ScheduledRecurrence.computeNextScheduledOccurrence(
        datetime = tx.datetime,
        recurrenceRaw = tx.recurrence,
        lastRecurrenceMillis = tx.lastRecurrence,
        now = now,
    )
    val isUpcoming = nextOccurrence != null && nextOccurrence >= now

    val splitModels = splits.map { splitEntry ->
        val splitTx = splitEntry.transaction
        val splitIsTransfer = splitEntry.toAccount != null
        val splitFromCurrency = currenciesById[splitEntry.fromAccount.currencyId]
        val splitToCurrency = splitEntry.toAccount?.let { currenciesById[it.currencyId] }
        val resolvedSplitCategoryTitle = splitTx.categoryId?.let { categoryDisplayNames[it] }
            ?: splitEntry.category?.title
        val splitTitle = if (splitIsTransfer) {
            BlotterFormatting.formatTransferTitle(splitEntry.fromAccount.title, splitEntry.toAccount.title)
        } else {
            BlotterFormatting.formatRegularTitle(
                categoryTitle = resolvedSplitCategoryTitle,
                payeeTitle = null,
                note = splitTx.note,
            )
        }
        val splitAmount = if (splitIsTransfer) {
            BlotterFormatting.formatTransferAmount(
                fromAmount = splitTx.fromAmount,
                fromCurrency = splitFromCurrency,
                toAmount = splitTx.toAmount,
                toCurrency = splitToCurrency,
            )
        } else {
            MoneyFormatter.formatAmount(
                amount = splitTx.fromAmount,
                currency = splitFromCurrency,
                addPlus = true,
            )
        }
        ScheduledSplitInfoUiModel(
            id = splitTx.id,
            title = splitTitle,
            formattedAmount = splitAmount,
            amountSign = AmountSign.of(splitTx.fromAmount),
            isTransfer = splitIsTransfer,
        )
    }

    return ScheduledTransactionDetailsUiModel(
        id = tx.id,
        kind = kind,
        headerTitle = headerTitle,
        formattedPrimaryAmount = formattedPrimaryAmount,
        amountSign = amountSign,
        isTransfer = isTransfer,
        datetime = tx.datetime,
        nextOccurrence = nextOccurrence,
        isUpcoming = isUpcoming,
        recurrence = parsedRecurrence,
        isNotificationsEnabled = ScheduledNotificationOptions.isEnabled(tx.notificationOptions),
        status = tx.status,
        fromAccountTitle = entry.fromAccount.title,
        formattedFromAmount = if (isTransfer) {
            MoneyFormatter.formatAmount(tx.fromAmount.abs(), fromCurrency, addPlus = false)
        } else {
            null
        },
        toAccountTitle = entry.toAccount?.title,
        formattedToAmount = if (isTransfer) {
            MoneyFormatter.formatAmount(tx.toAmount.abs(), toCurrency, addPlus = false)
        } else {
            null
        },
        formattedOriginalAmount = if (!isTransfer && origCurrency != null) {
            MoneyFormatter.formatAmount(tx.originalFromAmount, origCurrency, addPlus = true)
        } else {
            null
        },
        categoryTitle = if (isSplit) null else resolvedCategoryTitle,
        payeeTitle = entry.payeeTitle,
        tags = resolveTagBadges(
            tagIds = if (tx.isSplitParent && entry.tagIds.isEmpty()) {
                splits.flatMap { it.tagIds }
            } else {
                entry.tagIds
            },
            tagsById = tagsById,
        ),
        note = tx.note?.takeIf(String::isNotBlank),
        splits = splitModels,
    )
}
