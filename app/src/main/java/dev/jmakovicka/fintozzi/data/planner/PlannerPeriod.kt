package dev.jmakovicka.fintozzi.data.planner

import dev.jmakovicka.fintozzi.data.blotter.startOfWeek
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateRange
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/**
 * Future forecast period presets matching Financisto's `PeriodType.allPlanner()`.
 */
enum class PlannerPeriodPreset {
    TODAY,
    TOMORROW,
    THIS_WEEK,
    NEXT_WEEK,
    THIS_MONTH,
    NEXT_MONTH,
    THIS_AND_NEXT_MONTH,
    NEXT_3_MONTHS,
    CUSTOM,
}

sealed interface PlannerPeriod {
    data class Preset(val preset: PlannerPeriodPreset) : PlannerPeriod {
        init {
            require(preset != PlannerPeriodPreset.CUSTOM) {
                "Use PlannerPeriod.Custom for custom date ranges"
            }
        }
    }

    data class Custom(
        val startDate: LocalDate,
        val endDate: LocalDate,
    ) : PlannerPeriod

    fun toDateRange(
        today: LocalDate,
        firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
    ): LocalDateRange = when (this) {
        is Custom -> if (startDate <= endDate) startDate..endDate else endDate..startDate
        is Preset -> preset.resolveDateRange(today, firstDayOfWeek = firstDayOfWeek)
    }

    /**
     * Resolves the effective `[startInclusive, endInclusive]` instant window for [now] in [timeZone].
     *
     * Matches Financisto's `PlannerActivity.applyDateTimeCriteria`: the lower bound is clamped to
     * at least [now] so the planner always forecasts from the current moment onward.
     */
    fun resolveWindow(
        now: Instant,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
        firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
    ): PlannerWindow {
        val today = now.toLocalDateTime(timeZone).date
        val range = toDateRange(today, firstDayOfWeek = firstDayOfWeek)
        val rawStart = range.start.atStartOfDayIn(timeZone)
        val endExclusive = range.endInclusive.plus(1, DateTimeUnit.DAY).atStartOfDayIn(timeZone)
        val endInclusive = Instant.fromEpochMilliseconds(endExclusive.toEpochMilliseconds() - 1L)
        val clampedStart = if (rawStart < now) now else rawStart
        return PlannerWindow(
            dateRange = range,
            startInclusive = clampedStart,
            endInclusive = endInclusive,
        )
    }

    companion object {
        val DEFAULT: PlannerPeriod = Preset(PlannerPeriodPreset.THIS_MONTH)
    }
}

data class PlannerWindow(
    val dateRange: LocalDateRange,
    val startInclusive: Instant,
    val endInclusive: Instant,
) {
    val isEmpty: Boolean
        get() = endInclusive < startInclusive
}

fun PlannerPeriodPreset.resolveDateRange(
    today: LocalDate,
    firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
): LocalDateRange = when (this) {
    PlannerPeriodPreset.TODAY -> today..today
    PlannerPeriodPreset.TOMORROW -> {
        val tomorrow = today.plus(1, DateTimeUnit.DAY)
        tomorrow..tomorrow
    }
    PlannerPeriodPreset.THIS_WEEK -> {
        val weekStart = today.startOfWeek(firstDayOfWeek)
        weekStart..weekStart.plus(6, DateTimeUnit.DAY)
    }
    PlannerPeriodPreset.NEXT_WEEK -> {
        val nextWeekStart = today.startOfWeek(firstDayOfWeek).plus(7, DateTimeUnit.DAY)
        nextWeekStart..nextWeekStart.plus(6, DateTimeUnit.DAY)
    }
    PlannerPeriodPreset.THIS_MONTH -> {
        val monthStart = LocalDate(today.year, today.month, 1)
        val monthEnd = monthStart.plus(1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY)
        monthStart..monthEnd
    }
    PlannerPeriodPreset.NEXT_MONTH -> {
        val nextMonthStart = LocalDate(today.year, today.month, 1).plus(1, DateTimeUnit.MONTH)
        val nextMonthEnd = nextMonthStart.plus(1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY)
        nextMonthStart..nextMonthEnd
    }
    PlannerPeriodPreset.THIS_AND_NEXT_MONTH -> {
        val start = LocalDate(today.year, today.month, 1)
        val end = start.plus(2, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY)
        start..end
    }
    PlannerPeriodPreset.NEXT_3_MONTHS -> {
        val start = LocalDate(today.year, today.month, 1)
        val end = start.plus(3, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY)
        start..end
    }
    PlannerPeriodPreset.CUSTOM -> today..today
}
