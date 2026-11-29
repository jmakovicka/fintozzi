package dev.jmakovicka.fintozzi.ui.planner.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.planner.PlannerPeriod
import dev.jmakovicka.fintozzi.data.preferences.AppPreferencesStore
import dev.jmakovicka.fintozzi.data.repository.PlannerRepository
import dev.jmakovicka.fintozzi.ui.common.TotalsBreakdownUiState
import dev.jmakovicka.fintozzi.ui.common.toUiState
import dev.jmakovicka.fintozzi.ui.planner.api.PlannerTotalsNavKey
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDateRange
import kotlinx.datetime.TimeZone
import kotlin.time.Clock

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel(assistedFactory = PlannerTotalsViewModel.Factory::class)
internal class PlannerTotalsViewModel @AssistedInject constructor(
    @Assisted navKey: PlannerTotalsNavKey,
    plannerRepository: PlannerRepository,
    private val appPreferencesStore: AppPreferencesStore,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(navKey: PlannerTotalsNavKey): PlannerTotalsViewModel
    }

    init {
        viewModelScope.launch {
            appPreferencesStore.loadFirstDayOfWeek()
        }
    }

    val period: PlannerPeriod = navKey.toPlannerPeriod()

    private val initialNow = Clock.System.now()
    private val timeZone = TimeZone.currentSystemDefault()

    val dateRange: StateFlow<LocalDateRange> = appPreferencesStore.firstDayOfWeek
        .map { firstDayOfWeek ->
            period.resolveWindow(
                now = initialNow,
                timeZone = timeZone,
                firstDayOfWeek = firstDayOfWeek.resolveDayOfWeek(),
            ).dateRange
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = period.resolveWindow(
                now = initialNow,
                timeZone = timeZone,
                firstDayOfWeek = appPreferencesStore.firstDayOfWeek.value.resolveDayOfWeek(),
            ).dateRange,
        )

    val uiState: StateFlow<TotalsBreakdownUiState> = appPreferencesStore.firstDayOfWeek
        .flatMapLatest { firstDayOfWeek ->
            plannerRepository.observeForecast(
                period = period,
                now = initialNow,
                timeZone = timeZone,
                firstDayOfWeek = firstDayOfWeek.resolveDayOfWeek(),
            )
        }
        .map { forecast -> forecast.totalsBreakdown.toUiState() }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = TotalsBreakdownUiState(),
        )
}
