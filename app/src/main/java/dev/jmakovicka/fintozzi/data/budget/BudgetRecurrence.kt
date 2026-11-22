package dev.jmakovicka.fintozzi.data.budget

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

enum class BudgetRecurInterval {
    NO_RECUR,
    DAILY,
    EVERY_X_DAY,
    WEEKLY,
    SEMI_MONTHLY,
    MONTHLY,
    YEARLY;

    val isRecurring: Boolean
        get() = this != NO_RECUR
}

enum class BudgetRecurPeriod {
    STOPS_ON_DATE,
    EXACTLY_TIMES,
}

data class BudgetPeriodBounds(
    val startDate: Instant,
    val endDate: Instant,
)

/**
 * Pure-Kotlin port of Financisto's `RecurUtils.Recur` for Budgets.
 * Preserves wire-format compatibility with Financisto's `budget.recur` string so legacy `.backup`
 * files round-trip cleanly.
 */
data class BudgetRecurrence(
    val interval: BudgetRecurInterval,
    val startDate: LocalDate,
    val period: BudgetRecurPeriod,
    val stopsOnDate: LocalDate,
    val times: Int = 1,
    val everyXDays: Int = 1,
    val firstDay: Int = 15,
    val secondDay: Int = 30,
) {
    val isRecurring: Boolean
        get() = interval.isRecurring

    fun serialize(timeZone: TimeZone = TimeZone.currentSystemDefault()): String {
        val startMs = startDate.atStartOfDayIn(timeZone).toEpochMilliseconds()
        val effectivePeriod = if (interval == BudgetRecurInterval.NO_RECUR) {
            BudgetRecurPeriod.STOPS_ON_DATE
        } else {
            period
        }
        val periodParam = when (effectivePeriod) {
            BudgetRecurPeriod.STOPS_ON_DATE -> endOfDayInstant(stopsOnDate, timeZone).toEpochMilliseconds()
            BudgetRecurPeriod.EXACTLY_TIMES -> times.coerceAtLeast(1).toLong()
        }

        return buildString {
            append(interval.name).append(',')
            append("startDate=").append(startMs).append(',')
            append("period=").append(effectivePeriod.name).append(',')
            append("periodParam=").append(periodParam).append(',')
            when (interval) {
                BudgetRecurInterval.EVERY_X_DAY -> {
                    append("days=").append(everyXDays.coerceAtLeast(1))
                }
                BudgetRecurInterval.WEEKLY -> {
                    append("days=").append(startDate.dayOfWeek.toFinancistoToken())
                }
                BudgetRecurInterval.SEMI_MONTHLY -> {
                    append("firstDay=").append(firstDay.coerceIn(1, 31)).append(',')
                    append("secondDay=").append(secondDay.coerceIn(1, 31)).append(',')
                }
                else -> Unit
            }
        }
    }

    fun generatePeriods(timeZone: TimeZone = TimeZone.currentSystemDefault()): List<BudgetPeriodBounds> {
        if (interval == BudgetRecurInterval.NO_RECUR) {
            val end = if (stopsOnDate >= startDate) stopsOnDate else startDate
            return listOf(
                BudgetPeriodBounds(
                    startDate = startDate.atStartOfDayIn(timeZone),
                    endDate = endOfDayInstant(end, timeZone),
                ),
            )
        }

        val periods = ArrayList<BudgetPeriodBounds>()
        var currentStart = startDate

        when (period) {
            BudgetRecurPeriod.EXACTLY_TIMES -> {
                val count = times.coerceIn(1, MAX_GENERATED_PERIODS)
                repeat(count) {
                    val (nextStart, currentEnd) = advancePeriod(currentStart, interval, everyXDays)
                    periods.add(
                        BudgetPeriodBounds(
                            startDate = currentStart.atStartOfDayIn(timeZone),
                            endDate = endOfDayInstant(currentEnd, timeZone),
                        ),
                    )
                    currentStart = nextStart
                }
            }
            BudgetRecurPeriod.STOPS_ON_DATE -> {
                val stopEndInstant = endOfDayInstant(
                    if (stopsOnDate >= startDate) stopsOnDate else startDate,
                    timeZone,
                )
                var generated = 0
                while (generated < MAX_GENERATED_PERIODS) {
                    val (nextStart, currentEnd) = advancePeriod(currentStart, interval, everyXDays)
                    val bounds = BudgetPeriodBounds(
                        startDate = currentStart.atStartOfDayIn(timeZone),
                        endDate = endOfDayInstant(currentEnd, timeZone),
                    )
                    periods.add(bounds)
                    generated++
                    if (bounds.endDate >= stopEndInstant) {
                        break
                    }
                    currentStart = nextStart
                }
            }
        }

        return periods
    }

    companion object {
        const val MAX_GENERATED_PERIODS = 120

        fun createDefault(
            today: LocalDate = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date,
        ): BudgetRecurrence = BudgetRecurrence(
            interval = BudgetRecurInterval.NO_RECUR,
            startDate = today,
            period = BudgetRecurPeriod.STOPS_ON_DATE,
            stopsOnDate = today.plus(1, DateTimeUnit.MONTH),
            times = 1,
        )

        fun parse(
            raw: String?,
            fallbackStart: Instant? = null,
            fallbackEnd: Instant? = null,
            timeZone: TimeZone = TimeZone.currentSystemDefault(),
        ): BudgetRecurrence {
            val today = Clock.System.now().toLocalDateTime(timeZone).date
            val defaultStart = fallbackStart?.toLocalDateTime(timeZone)?.date ?: today
            val defaultEnd = fallbackEnd?.toLocalDateTime(timeZone)?.date
                ?: defaultStart.plus(1, DateTimeUnit.MONTH)

            if (raw.isNullOrBlank()) {
                return BudgetRecurrence(
                    interval = BudgetRecurInterval.NO_RECUR,
                    startDate = defaultStart,
                    period = BudgetRecurPeriod.STOPS_ON_DATE,
                    stopsOnDate = if (defaultEnd >= defaultStart) defaultEnd else defaultStart,
                    times = 1,
                )
            }

            val parts = raw.split(',').filter(String::isNotBlank)
            val interval = parts.firstOrNull()
                ?.let { token -> BudgetRecurInterval.entries.firstOrNull { it.name == token } }
                ?: BudgetRecurInterval.NO_RECUR

            val values = HashMap<String, String>()
            for (part in parts.drop(1)) {
                val eq = part.indexOf('=')
                if (eq > 0 && eq < part.lastIndex) {
                    values[part.substring(0, eq)] = part.substring(eq + 1)
                }
            }

            val startDate = values["startDate"]?.toLongOrNull()
                ?.takeIf { it > 0L }
                ?.let { Instant.fromEpochMilliseconds(it).toLocalDateTime(timeZone).date }
                ?: defaultStart

            val period = values["period"]
                ?.let { token -> BudgetRecurPeriod.entries.firstOrNull { it.name == token } }
                ?: BudgetRecurPeriod.STOPS_ON_DATE

            val periodParam = values["periodParam"]?.toLongOrNull()
            val stopsOnDate = when {
                period == BudgetRecurPeriod.STOPS_ON_DATE && periodParam != null && periodParam > 0L -> {
                    Instant.fromEpochMilliseconds(periodParam).toLocalDateTime(timeZone).date
                }
                fallbackEnd != null -> defaultEnd
                else -> startDate.plus(1, DateTimeUnit.MONTH)
            }

            val times = when {
                period == BudgetRecurPeriod.EXACTLY_TIMES && periodParam != null && periodParam > 0L -> {
                    periodParam.coerceAtMost(MAX_GENERATED_PERIODS.toLong()).toInt()
                }
                else -> 1
            }

            val everyXDays = values["days"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1
            val firstDay = values["firstDay"]?.toIntOrNull()?.coerceIn(1, 31) ?: 15
            val secondDay = values["secondDay"]?.toIntOrNull()?.coerceIn(1, 31) ?: 30

            return BudgetRecurrence(
                interval = interval,
                startDate = startDate,
                period = if (interval == BudgetRecurInterval.NO_RECUR) BudgetRecurPeriod.STOPS_ON_DATE else period,
                stopsOnDate = stopsOnDate,
                times = times,
                everyXDays = everyXDays,
                firstDay = firstDay,
                secondDay = secondDay,
            )
        }

        fun endOfDayInstant(date: LocalDate, timeZone: TimeZone): Instant =
            date.plus(1, DateTimeUnit.DAY).atStartOfDayIn(timeZone) - 1.milliseconds

        private fun advancePeriod(
            start: LocalDate,
            interval: BudgetRecurInterval,
            everyXDays: Int,
        ): Pair<LocalDate, LocalDate> {
            val nextStart = when (interval) {
                BudgetRecurInterval.NO_RECUR -> start.plus(1, DateTimeUnit.MONTH)
                BudgetRecurInterval.DAILY -> start.plus(1, DateTimeUnit.DAY)
                BudgetRecurInterval.EVERY_X_DAY -> start.plus(everyXDays.coerceAtLeast(1), DateTimeUnit.DAY)
                BudgetRecurInterval.WEEKLY -> start.plus(7, DateTimeUnit.DAY)
                BudgetRecurInterval.SEMI_MONTHLY -> start.plus(15, DateTimeUnit.DAY)
                BudgetRecurInterval.MONTHLY -> start.plus(1, DateTimeUnit.MONTH)
                BudgetRecurInterval.YEARLY -> start.plus(1, DateTimeUnit.YEAR)
            }
            val inclusiveEnd = nextStart.minus(1, DateTimeUnit.DAY)
            return nextStart to inclusiveEnd
        }

        private fun DayOfWeek.toFinancistoToken(): String = when (this) {
            DayOfWeek.SUNDAY -> "SUN"
            DayOfWeek.MONDAY -> "MON"
            DayOfWeek.TUESDAY -> "TUE"
            DayOfWeek.WEDNESDAY -> "WED"
            DayOfWeek.THURSDAY -> "THR"
            DayOfWeek.FRIDAY -> "FRI"
            DayOfWeek.SATURDAY -> "SAT"
        }
    }
}
