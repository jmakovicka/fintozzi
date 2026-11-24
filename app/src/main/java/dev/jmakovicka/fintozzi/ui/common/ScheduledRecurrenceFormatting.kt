package dev.jmakovicka.fintozzi.ui.common

import android.content.res.Resources
import androidx.annotation.StringRes
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledDayOfWeek
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledFrequency
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledMonthlyPattern
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledRecurrence
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledUntil
import dev.jmakovicka.fintozzi.data.scheduled.SpecificDayPostfix
import dev.jmakovicka.fintozzi.data.scheduled.SpecificDayPrefix
import kotlinx.datetime.toKotlinTimeZone
import java.time.Instant as JavaInstant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@StringRes
fun ScheduledDayOfWeek.shortLabelRes(): Int = when (this) {
    ScheduledDayOfWeek.MON -> R.string.scheduled_day_mon_short
    ScheduledDayOfWeek.TUE -> R.string.scheduled_day_tue_short
    ScheduledDayOfWeek.WED -> R.string.scheduled_day_wed_short
    ScheduledDayOfWeek.THR -> R.string.scheduled_day_thu_short
    ScheduledDayOfWeek.FRI -> R.string.scheduled_day_fri_short
    ScheduledDayOfWeek.SAT -> R.string.scheduled_day_sat_short
    ScheduledDayOfWeek.SUN -> R.string.scheduled_day_sun_short
}

@StringRes
fun SpecificDayPrefix.labelRes(): Int = when (this) {
    SpecificDayPrefix.FIRST -> R.string.scheduled_ordinal_first
    SpecificDayPrefix.SECOND -> R.string.scheduled_ordinal_second
    SpecificDayPrefix.THIRD -> R.string.scheduled_ordinal_third
    SpecificDayPrefix.FOURTH -> R.string.scheduled_ordinal_fourth
    SpecificDayPrefix.LAST -> R.string.scheduled_ordinal_last
}

@StringRes
fun SpecificDayPostfix.labelRes(): Int = when (this) {
    SpecificDayPostfix.DAY -> R.string.scheduled_day_kind_day
    SpecificDayPostfix.WEEKDAY -> R.string.scheduled_day_kind_weekday
    SpecificDayPostfix.WEEKEND_DAY -> R.string.scheduled_day_kind_weekend
    SpecificDayPostfix.SUNDAY -> R.string.scheduled_day_kind_sunday
    SpecificDayPostfix.MONDAY -> R.string.scheduled_day_kind_monday
    SpecificDayPostfix.TUESDAY -> R.string.scheduled_day_kind_tuesday
    SpecificDayPostfix.WEDNESDAY -> R.string.scheduled_day_kind_wednesday
    SpecificDayPostfix.THURSDAY -> R.string.scheduled_day_kind_thursday
    SpecificDayPostfix.FRIDAY -> R.string.scheduled_day_kind_friday
    SpecificDayPostfix.SATURDAY -> R.string.scheduled_day_kind_saturday
}

fun formatScheduledRecurrenceShort(
    recurrence: ScheduledRecurrence?,
    resources: Resources,
    locale: Locale,
): String {
    if (recurrence == null || !recurrence.isRecurring) {
        return resources.getString(R.string.scheduled_recurrence_none)
    }
    return when (recurrence.frequency) {
        ScheduledFrequency.NO_RECUR -> resources.getString(R.string.scheduled_recurrence_none)
        ScheduledFrequency.DAILY -> {
            val interval = recurrence.interval.coerceAtLeast(1)
            resources.getQuantityString(R.plurals.scheduled_summary_every_n_days, interval, interval)
        }
        ScheduledFrequency.WEEKLY -> {
            val interval = recurrence.interval.coerceAtLeast(1)
            val base = resources.getQuantityString(R.plurals.scheduled_summary_every_n_weeks, interval, interval)
            val daysText = ScheduledDayOfWeek.entries
                .filter { it in recurrence.weeklyDays }
                .joinToString(separator = ", ") { resources.getString(it.shortLabelRes()) }
            if (daysText.isNotEmpty()) {
                resources.getString(R.string.scheduled_summary_weekly_days, base, daysText)
            } else {
                base
            }
        }
        ScheduledFrequency.MONTHLY -> {
            val interval = recurrence.interval.coerceAtLeast(1)
            val base = resources.getQuantityString(R.plurals.scheduled_summary_every_n_months, interval, interval)
            when (recurrence.monthlyPattern) {
                ScheduledMonthlyPattern.EVERY_NTH_DAY -> resources.getString(
                    R.string.scheduled_summary_monthly_day,
                    base,
                    recurrence.monthlyDayOfMonth.coerceIn(1, 31),
                )
                ScheduledMonthlyPattern.SPECIFIC_DAY -> resources.getString(
                    R.string.scheduled_summary_monthly_specific,
                    base,
                    resources.getString(recurrence.specificDayPrefix.labelRes()),
                    resources.getString(recurrence.specificDayPostfix.labelRes()).lowercase(locale),
                )
            }
        }
        ScheduledFrequency.GEEKY -> resources.getString(R.string.scheduled_summary_custom)
    }
}

fun formatScheduledRecurrenceFull(
    recurrence: ScheduledRecurrence?,
    resources: Resources,
    locale: Locale,
    zoneId: ZoneId = ZoneId.systemDefault(),
): String {
    if (recurrence == null || !recurrence.isRecurring) {
        return resources.getString(R.string.scheduled_recurrence_none)
    }
    val patternText = formatScheduledRecurrenceShort(recurrence, resources, locale)
    val dtFormatter = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
        .withLocale(locale)
        .withZone(zoneId)
    val startInstant = recurrence.startInstant(zoneId.toKotlinTimeZone())
    val formattedStart = dtFormatter.format(JavaInstant.ofEpochMilli(startInstant.toEpochMilliseconds()))
    val startsPart = resources.getString(R.string.scheduled_summary_starts_on, formattedStart)

    val parts = buildList {
        add(patternText)
        add(startsPart)
        if (recurrence.frequency != ScheduledFrequency.GEEKY) {
            when (recurrence.until) {
                ScheduledUntil.INDEFINITELY -> Unit
                ScheduledUntil.EXACTLY_TIMES -> {
                    val count = recurrence.exactCount.coerceAtLeast(1)
                    add(resources.getQuantityString(R.plurals.scheduled_summary_times, count, count))
                }
                ScheduledUntil.STOPS_ON_DATE -> {
                    val dateFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
                        .withLocale(locale)
                    val endText = formatLocalDate(recurrence.stopsOnDate, dateFormatter)
                    add(resources.getString(R.string.scheduled_summary_until_date, endText))
                }
            }
        }
    }
    return parts.joinToString(separator = " \u2022 ")
}
