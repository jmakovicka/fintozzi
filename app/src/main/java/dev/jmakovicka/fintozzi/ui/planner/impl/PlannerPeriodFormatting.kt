package dev.jmakovicka.fintozzi.ui.planner.impl

import android.content.res.Resources
import androidx.annotation.StringRes
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.planner.PlannerPeriod
import dev.jmakovicka.fintozzi.data.planner.PlannerPeriodPreset
import dev.jmakovicka.fintozzi.ui.common.formatLocalDate
import kotlinx.datetime.LocalDateRange
import java.time.format.DateTimeFormatter

@StringRes
internal fun PlannerPeriodPreset.labelRes(): Int = when (this) {
    PlannerPeriodPreset.TODAY -> R.string.blotter_filter_period_today
    PlannerPeriodPreset.TOMORROW -> R.string.planner_period_tomorrow
    PlannerPeriodPreset.THIS_WEEK -> R.string.blotter_filter_period_this_week
    PlannerPeriodPreset.NEXT_WEEK -> R.string.planner_period_next_week
    PlannerPeriodPreset.THIS_MONTH -> R.string.blotter_filter_period_this_month
    PlannerPeriodPreset.NEXT_MONTH -> R.string.planner_period_next_month
    PlannerPeriodPreset.THIS_AND_NEXT_MONTH -> R.string.planner_period_this_and_next_month
    PlannerPeriodPreset.NEXT_3_MONTHS -> R.string.planner_period_next_3_months
    PlannerPeriodPreset.CUSTOM -> R.string.blotter_filter_period_custom
}

internal fun formatPlannerDateRange(
    range: LocalDateRange,
    dateFormatter: DateTimeFormatter,
    resources: Resources,
): String {
    val startText = formatLocalDate(range.start, dateFormatter)
    return if (range.start == range.endInclusive) {
        startText
    } else {
        resources.getString(
            R.string.planner_period_range_format,
            startText,
            formatLocalDate(range.endInclusive, dateFormatter),
        )
    }
}

internal fun formatPlannerPeriodBanner(
    period: PlannerPeriod,
    range: LocalDateRange,
    dateFormatter: DateTimeFormatter,
    resources: Resources,
): String {
    val formattedRange = formatPlannerDateRange(range, dateFormatter, resources)
    return when (period) {
        is PlannerPeriod.Preset -> resources.getString(
            R.string.planner_period_chip_format,
            resources.getString(period.preset.labelRes()),
            formattedRange,
        )
        is PlannerPeriod.Custom -> formattedRange
    }
}
