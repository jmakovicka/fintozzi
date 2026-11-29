package dev.jmakovicka.fintozzi.ui.planner.impl

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.blotter.BlotterFormatting
import dev.jmakovicka.fintozzi.data.format.MoneyFormatter
import dev.jmakovicka.fintozzi.data.planner.PlannedItemSource
import dev.jmakovicka.fintozzi.data.planner.PlannedTransaction
import dev.jmakovicka.fintozzi.data.planner.PlannerFilterStore
import dev.jmakovicka.fintozzi.data.planner.PlannerPeriod
import dev.jmakovicka.fintozzi.data.preferences.AppPreferencesStore
import dev.jmakovicka.fintozzi.data.preferences.FirstDayOfWeek
import dev.jmakovicka.fintozzi.data.repository.PlannerRepository
import dev.jmakovicka.fintozzi.data.totals.HomeTotalSummary
import dev.jmakovicka.fintozzi.db.entities.CategoryId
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.DayOfWeek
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
    val firstDayOfWeek: DayOfWeek = FirstDayOfWeek.DEFAULT.resolveDayOfWeek(),
    val dateRange: LocalDateRange = period.toDateRange(
        today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date,
        firstDayOfWeek = firstDayOfWeek,
    ),
    val items: List<PlannerItemUiModel> = emptyList(),
    val total: PlannerTotalUiModel? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
internal class PlannerViewModel @Inject constructor(
    private val plannerRepository: PlannerRepository,
    private val plannerFilterStore: PlannerFilterStore,
    private val appPreferencesStore: AppPreferencesStore,
) : ViewModel() {

    private val selectedPeriod = MutableStateFlow(plannerFilterStore.peek() ?: PlannerPeriod.DEFAULT)

    init {
        viewModelScope.launch {
            appPreferencesStore.loadFirstDayOfWeek()
        }
        if (plannerFilterStore.peek() == null) {
            viewModelScope.launch {
                val loaded = plannerFilterStore.load()
                if (selectedPeriod.value != loaded) {
                    selectedPeriod.value = loaded
                }
            }
        }
    }

    val uiState: StateFlow<PlannerUiState> = combine(
        selectedPeriod,
        appPreferencesStore.firstDayOfWeek,
    ) { period, firstDayOfWeek ->
        period to firstDayOfWeek.resolveDayOfWeek()
    }
        .flatMapLatest { (period, firstDayOfWeek) ->
            plannerRepository.observeForecast(
                period = period,
                now = Clock.System.now(),
                timeZone = TimeZone.currentSystemDefault(),
                firstDayOfWeek = firstDayOfWeek,
            ).map { forecast ->
                val totalUiModel = when (val home = forecast.totalsBreakdown.homeTotal) {
                    is HomeTotalSummary.Value -> PlannerTotalUiModel.Value(
                        formattedAmount = MoneyFormatter.formatAmount(
                            amount = home.amount,
                            currency = home.currency,
                            addPlus = true,
                        ),
                        sign = AmountSign.of(home.amount),
                    )
                    is HomeTotalSummary.MissingExchangeRates -> PlannerTotalUiModel.MissingRate
                    HomeTotalSummary.Unavailable -> null
                }

                PlannerUiState(
                    isLoading = false,
                    period = period,
                    firstDayOfWeek = firstDayOfWeek,
                    dateRange = forecast.window.dateRange,
                    items = forecast.plannedTransactions.map {
                        it.toUiModel(forecast.currenciesById, forecast.categoryDisplayNames)
                    },
                    total = totalUiModel,
                )
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = PlannerUiState(
                period = selectedPeriod.value,
                firstDayOfWeek = appPreferencesStore.firstDayOfWeek.value.resolveDayOfWeek(),
            ),
        )

    fun selectPeriod(period: PlannerPeriod) {
        selectedPeriod.value = period
        plannerFilterStore.save(period)
    }
}

private fun PlannedTransaction.toUiModel(
    currenciesById: Map<CurrencyId, Currency>,
    categoryDisplayNames: Map<CategoryId, String> = emptyMap(),
): PlannerItemUiModel {
    val tx = entry.transaction
    val isTransfer = entry.toAccount != null
    val isSplit = tx.isSplitParent && !isTransfer
    val fromCurrency = currenciesById[entry.fromAccount.currencyId]
    val toCurrency = entry.toAccount?.let { currenciesById[it.currencyId] }
    val origCurrency = tx.originalCurrencyId?.let { currenciesById[it] }
    val resolvedCategoryTitle = tx.categoryId?.let { categoryDisplayNames[it] } ?: entry.category?.title

    val title = when {
        isTransfer -> BlotterFormatting.formatTransferTitle(entry.fromAccount.title, entry.toAccount.title)
        isSplit -> BlotterFormatting.formatSplitTitle(payeeTitle = entry.payeeTitle, note = tx.note)
        else -> BlotterFormatting.formatRegularTitle(
            categoryTitle = resolvedCategoryTitle,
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
        amountSign = if (isTransfer) AmountSign.ZERO else AmountSign.of(tx.fromAmount),
        plannedDatetime = plannedDatetime,
        status = tx.status,
    )
}
