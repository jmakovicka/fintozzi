package dev.jmakovicka.fintozzi.ui.planner.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.planner.PlannerCalculator
import dev.jmakovicka.fintozzi.data.planner.PlannerPeriod
import dev.jmakovicka.fintozzi.data.repository.BlotterRepository
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyExchangeRateDao
import dev.jmakovicka.fintozzi.ui.common.TotalsBreakdownUiState
import dev.jmakovicka.fintozzi.ui.common.toUiState
import dev.jmakovicka.fintozzi.ui.planner.api.PlannerTotalsNavKey
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.datetime.LocalDateRange
import kotlinx.datetime.TimeZone
import kotlin.time.Clock

@HiltViewModel(assistedFactory = PlannerTotalsViewModel.Factory::class)
internal class PlannerTotalsViewModel @AssistedInject constructor(
    @Assisted navKey: PlannerTotalsNavKey,
    private val blotterRepository: BlotterRepository,
    currencyDao: CurrencyDao,
    currencyExchangeRateDao: CurrencyExchangeRateDao,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(navKey: PlannerTotalsNavKey): PlannerTotalsViewModel
    }

    val period: PlannerPeriod = navKey.toPlannerPeriod()

    private val initialNow = Clock.System.now()
    private val timeZone = TimeZone.currentSystemDefault()
    private val window = period.resolveWindow(now = initialNow, timeZone = timeZone)

    val dateRange: LocalDateRange = window.dateRange

    val uiState: StateFlow<TotalsBreakdownUiState> = combine(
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
            now = initialNow,
            timeZone = timeZone,
        )
        blotterRepository.calculateEntriesTotalsBreakdown(
            entries = planned.map { it.toProjectedBlotterEntry() },
            currencies = currenciesById,
        ).toUiState()
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = TotalsBreakdownUiState(),
    )
}
