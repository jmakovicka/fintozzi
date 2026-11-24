package dev.jmakovicka.fintozzi.ui.planner.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.planner.PlannerPeriod
import dev.jmakovicka.fintozzi.data.repository.PlannerRepository
import dev.jmakovicka.fintozzi.ui.common.TotalsBreakdownUiState
import dev.jmakovicka.fintozzi.ui.common.toUiState
import dev.jmakovicka.fintozzi.ui.planner.api.PlannerTotalsNavKey
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.datetime.LocalDateRange
import kotlinx.datetime.TimeZone
import kotlin.time.Clock

@HiltViewModel(assistedFactory = PlannerTotalsViewModel.Factory::class)
internal class PlannerTotalsViewModel @AssistedInject constructor(
    @Assisted navKey: PlannerTotalsNavKey,
    plannerRepository: PlannerRepository,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(navKey: PlannerTotalsNavKey): PlannerTotalsViewModel
    }

    val period: PlannerPeriod = navKey.toPlannerPeriod()

    private val initialNow = Clock.System.now()
    private val timeZone = TimeZone.currentSystemDefault()

    val dateRange: LocalDateRange = period.resolveWindow(now = initialNow, timeZone = timeZone).dateRange

    val uiState: StateFlow<TotalsBreakdownUiState> = plannerRepository
        .observeForecast(
            period = period,
            now = initialNow,
            timeZone = timeZone,
        )
        .map { forecast -> forecast.totalsBreakdown.toUiState() }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = TotalsBreakdownUiState(),
        )
}
