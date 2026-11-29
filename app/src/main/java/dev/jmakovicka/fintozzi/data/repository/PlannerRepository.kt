package dev.jmakovicka.fintozzi.data.repository

import dev.jmakovicka.fintozzi.data.category.CategoryTreeHelper
import dev.jmakovicka.fintozzi.data.planner.PlannedTransaction
import dev.jmakovicka.fintozzi.data.planner.PlannerCalculator
import dev.jmakovicka.fintozzi.data.planner.PlannerPeriod
import dev.jmakovicka.fintozzi.data.planner.PlannerWindow
import dev.jmakovicka.fintozzi.data.totals.CurrencyTotalsBreakdown
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyExchangeRateDao
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.TimeZone
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Instant

data class PlannerForecast(
    val window: PlannerWindow,
    val plannedTransactions: List<PlannedTransaction>,
    val currenciesById: Map<CurrencyId, Currency>,
    val totalsBreakdown: CurrencyTotalsBreakdown,
    val categoryDisplayNames: Map<CategoryId, String> = emptyMap(),
)

@Singleton
class PlannerRepository @Inject constructor(
    private val blotterRepository: BlotterRepository,
    private val currencyDao: CurrencyDao,
    private val currencyExchangeRateDao: CurrencyExchangeRateDao,
    private val categoryDao: CategoryDao,
) {
    fun observeForecast(
        period: PlannerPeriod,
        now: Instant,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
        firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
    ): Flow<PlannerForecast> {
        val window = period.resolveWindow(
            now = now,
            timeZone = timeZone,
            firstDayOfWeek = firstDayOfWeek,
        )
        return combine(
            blotterRepository.observeRegularTransactionsInRange(
                startInclusive = window.startInclusive,
                endInclusive = window.endInclusive,
            ),
            blotterRepository.observeScheduledTransactions(),
            currencyDao.observeAll(),
            currencyExchangeRateDao.observeAll(),
            categoryDao.observeAll(),
        ) { regularEntries, scheduledEntries, currencies, _, categories ->
            val currenciesById = currencies.associateBy { it.id }
            val categoryDisplayNames = CategoryTreeHelper.buildDisambiguatedNames(categories)
            val planned = PlannerCalculator.buildPlannedTransactions(
                regularTransactions = regularEntries,
                scheduledTransactions = scheduledEntries,
                windowStart = window.startInclusive,
                windowEnd = window.endInclusive,
                now = now,
                timeZone = timeZone,
            )
            val breakdown = blotterRepository.calculateEntriesTotalsBreakdown(
                entries = planned.map { it.toProjectedBlotterEntry() },
                currencies = currenciesById,
            )
            PlannerForecast(
                window = window,
                plannedTransactions = planned,
                currenciesById = currenciesById,
                totalsBreakdown = breakdown,
                categoryDisplayNames = categoryDisplayNames,
            )
        }
    }
}
