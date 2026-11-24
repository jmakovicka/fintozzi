package dev.jmakovicka.fintozzi.ui.planner.impl

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.blotter.BlotterFormatting
import dev.jmakovicka.fintozzi.data.format.MoneyFormatter
import dev.jmakovicka.fintozzi.data.planner.PlannedItemSource
import dev.jmakovicka.fintozzi.data.planner.PlannedTransaction
import dev.jmakovicka.fintozzi.data.planner.PlannerCalculator
import dev.jmakovicka.fintozzi.data.planner.PlannerFilterStore
import dev.jmakovicka.fintozzi.data.planner.PlannerPeriod
import dev.jmakovicka.fintozzi.data.repository.BlotterRepository
import dev.jmakovicka.fintozzi.data.totals.HomeTotalSummary
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyExchangeRateDao
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.ui.common.AmountSign
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDateRange
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import javax.inject.Inject
import kotlin.time.Clock
import kotlin.time.Instant

@Immutable
internal data class PlannerItemUiModel(
    val stableKey: String,
    val transactionId: TransactionId,
    val source: PlannedItemSource,
    val isRecurring: Boolean,
    val isTransfer: Boolean,
    val isSplit: Boolean,
    val accountTitle: String?,
    val title: String,
    val formattedAmount: String,
    val amountSign: AmountSign,
    val plannedDatetime: Instant,
    val status: TransactionStatus,
)

@Immutable
internal sealed interface PlannerTotalUiModel {
    @Immutable
    data class Value(
        val formattedAmount: String,
        val sign: AmountSign,
    ) : PlannerTotalUiModel

    @Immutable
    data object MissingRate : PlannerTotalUiModel
}

@Immutable
internal data class PlannerUiState(
    val isLoading: Boolean = true,
    val period: PlannerPeriod = PlannerPeriod.DEFAULT,
    val dateRange: LocalDateRange = period.toDateRange(
        Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date,
    ),
    val items: List<PlannerItemUiModel> = emptyList(),
    val total: PlannerTotalUiModel? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
internal class PlannerViewModel @Inject constructor(
    private val blotterRepository: BlotterRepository,
    private val plannerFilterStore: PlannerFilterStore,
    currencyDao: CurrencyDao,
    currencyExchangeRateDao: CurrencyExchangeRateDao,
) : ViewModel() {

    private val selectedPeriod = MutableStateFlow(plannerFilterStore.peek() ?: PlannerPeriod.DEFAULT)

    init {
        if (plannerFilterStore.peek() == null) {
            viewModelScope.launch {
                val loaded = plannerFilterStore.load()
                if (selectedPeriod.value != loaded) {
                    selectedPeriod.value = loaded
                }
            }
        }
    }

    val uiState: StateFlow<PlannerUiState> = selectedPeriod
        .flatMapLatest { period ->
            val now = Clock.System.now()
            val timeZone = TimeZone.currentSystemDefault()
            val window = period.resolveWindow(now = now, timeZone = timeZone)

            combine(
                blotterRepository.observeRegularTransactionsInRange(
                    startInclusive = window.startInclusive,
                    endInclusive = window.endInclusive,
                ),
                blotterRepository.observeScheduledTransactions(),
                currencyDao.observeAll(),
                currencyExchangeRateDao.observeAll(),
            ) { regularEntries, scheduledEntries, currencies, _ ->
                val currenciesById = currencies.associateBy { it.id }
                val planned = PlannerCalculator.buildPlannedTransactions(
                    regularTransactions = regularEntries,
                    scheduledTransactions = scheduledEntries,
                    windowStart = window.startInclusive,
                    windowEnd = window.endInclusive,
                    now = now,
                    timeZone = timeZone,
                )

                val projectedEntries = planned.map { it.toProjectedBlotterEntry() }
                val breakdown = blotterRepository.calculateEntriesTotalsBreakdown(
                    entries = projectedEntries,
                    currencies = currenciesById,
                )

                val totalUiModel = when (val home = breakdown.homeTotal) {
                    is HomeTotalSummary.Value -> PlannerTotalUiModel.Value(
                        formattedAmount = MoneyFormatter.formatAmount(
                            amountMinorUnits = home.amount,
                            currency = home.currency,
                            addPlus = true,
                        ),
                        sign = amountSignOf(home.amount),
                    )
                    is HomeTotalSummary.MissingExchangeRates -> PlannerTotalUiModel.MissingRate
                    HomeTotalSummary.Unavailable -> null
                }

                PlannerUiState(
                    isLoading = false,
                    period = period,
                    dateRange = window.dateRange,
                    items = planned.map { it.toUiModel(currenciesById) },
                    total = totalUiModel,
                )
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = PlannerUiState(period = selectedPeriod.value),
        )

    fun selectPeriod(period: PlannerPeriod) {
        selectedPeriod.value = period
        plannerFilterStore.save(period)
    }
}

private fun amountSignOf(amount: Long): AmountSign = when {
    amount > 0L -> AmountSign.POSITIVE
    amount < 0L -> AmountSign.NEGATIVE
    else -> AmountSign.ZERO
}

private fun PlannedTransaction.toUiModel(
    currenciesById: Map<CurrencyId, Currency>,
): PlannerItemUiModel {
    val tx = entry.transaction
    val isTransfer = entry.toAccount != null
    val isSplit = tx.isSplitParent && !isTransfer
    val fromCurrency = currenciesById[entry.fromAccount.currencyId]
    val toCurrency = entry.toAccount?.let { currenciesById[it.currencyId] }
    val origCurrency = tx.originalCurrencyId?.let { currenciesById[it] }

    val title = when {
        isTransfer -> BlotterFormatting.formatTransferTitle(entry.fromAccount.title, entry.toAccount.title)
        isSplit -> BlotterFormatting.formatSplitTitle(payeeTitle = entry.payeeTitle, note = tx.note)
        else -> BlotterFormatting.formatRegularTitle(
            categoryTitle = entry.category?.title,
            payeeTitle = entry.payeeTitle,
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

    return PlannerItemUiModel(
        stableKey = "${source.name}_${tx.id.value}_${plannedDatetime.toEpochMilliseconds()}_$occurrenceIndex",
        transactionId = tx.id,
        source = source,
        isRecurring = source == PlannedItemSource.SCHEDULED && !tx.recurrence.isNullOrBlank(),
        isTransfer = isTransfer,
        isSplit = isSplit,
        accountTitle = if (isTransfer) null else entry.fromAccount.title,
        title = title,
        formattedAmount = formattedAmount,
        amountSign = if (isTransfer) AmountSign.ZERO else amountSignOf(tx.fromAmount),
        plannedDatetime = plannedDatetime,
        status = tx.status,
    )
}
