package dev.jmakovicka.fintozzi.data.scheduled

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import java.util.Locale
import kotlin.time.Clock
import kotlin.time.Instant

enum class ScheduledFrequency {
    NO_RECUR,
    DAILY,
    WEEKLY,
    MONTHLY,
    GEEKY;

    val isRecurring: Boolean
        get() = this != NO_RECUR
}

enum class ScheduledDayOfWeek(
    val wireName: String,
    val isoDayOfWeek: DayOfWeek,
) {
    MON("MON", DayOfWeek.MONDAY),
    TUE("TUE", DayOfWeek.TUESDAY),
    WED("WED", DayOfWeek.WEDNESDAY),
    THR("THR", DayOfWeek.THURSDAY),
    FRI("FRI", DayOfWeek.FRIDAY),
    SAT("SAT", DayOfWeek.SATURDAY),
    SUN("SUN", DayOfWeek.SUNDAY);

    companion object {
        val WEEKDAYS: Set<ScheduledDayOfWeek> = setOf(MON, TUE, WED, THR, FRI)

        fun fromWireName(raw: String): ScheduledDayOfWeek? = when (raw.trim().uppercase(Locale.ROOT)) {
            "MON", "MO" -> MON
            "TUE", "TU" -> TUE
            "WED", "WE" -> WED
            "THR", "THU", "TH" -> THR
            "FRI", "FR" -> FRI
            "SAT", "SA" -> SAT
            "SUN", "SU" -> SUN
            else -> null
        }

        fun fromDayOfWeek(day: DayOfWeek): ScheduledDayOfWeek = when (day) {
            DayOfWeek.MONDAY -> MON
            DayOfWeek.TUESDAY -> TUE
            DayOfWeek.WEDNESDAY -> WED
            DayOfWeek.THURSDAY -> THR
            DayOfWeek.FRIDAY -> FRI
            DayOfWeek.SATURDAY -> SAT
            DayOfWeek.SUNDAY -> SUN
        }
    }
}

enum class ScheduledMonthlyPattern {
    EVERY_NTH_DAY,
    SPECIFIC_DAY,
}

enum class SpecificDayPrefix(val ordinalPosition: Int) {
    FIRST(1),
    SECOND(2),
    THIRD(3),
    FOURTH(4),
    LAST(-1);

    companion object {
        fun fromWireName(raw: String): SpecificDayPrefix? =
            entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) }
    }
}

enum class SpecificDayPostfix {
    DAY,
    WEEKDAY,
    WEEKEND_DAY,
    SUNDAY,
    MONDAY,
    TUESDAY,
    WEDNESDAY,
    THURSDAY,
    FRIDAY,
    SATURDAY;

    companion object {
        fun fromWireName(raw: String): SpecificDayPostfix? =
            entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) }
    }
}

enum class ScheduledUntil(val wireName: String) {
    /** Financisto uses the legacy spelling `INDEFINETELY` in its serialized string. */
    INDEFINITELY("INDEFINETELY"),
    EXACTLY_TIMES("EXACTLY_TIMES"),
    STOPS_ON_DATE("STOPS_ON_DATE");

    companion object {
        fun fromWireName(raw: String): ScheduledUntil? = when (raw.trim().uppercase(Locale.ROOT)) {
            "INDEFINETELY", "INDEFINITELY" -> INDEFINITELY
            "EXACTLY_TIMES" -> EXACTLY_TIMES
            "STOPS_ON_DATE" -> STOPS_ON_DATE
            else -> null
        }
    }
}

/**
 * Pure-Kotlin representation and wire-format codec for Financisto's scheduled transaction
 * `Transaction.recurrence` string (`<yyyy-MM-ddTHH:mm:ss>~<pattern>~<period>`).
 */
data class ScheduledRecurrence(
    val frequency: ScheduledFrequency = ScheduledFrequency.NO_RECUR,
    val startDate: LocalDate,
    val startTime: LocalTime = LocalTime(hour = 9, minute = 0),
    val interval: Int = 1,
    val weeklyDays: Set<ScheduledDayOfWeek> = ScheduledDayOfWeek.WEEKDAYS,
    val monthlyPattern: ScheduledMonthlyPattern = ScheduledMonthlyPattern.EVERY_NTH_DAY,
    val monthlyDayOfMonth: Int = startDate.day,
    val specificDayPrefix: SpecificDayPrefix = SpecificDayPrefix.FIRST,
    val specificDayPostfix: SpecificDayPostfix = SpecificDayPostfix.DAY,
    val geekyRRule: String = DEFAULT_GEEKY_RRULE,
    val until: ScheduledUntil = ScheduledUntil.INDEFINITELY,
    val exactCount: Int = DEFAULT_EXACT_COUNT,
    val stopsOnDate: LocalDate = startDate.plus(6, DateTimeUnit.MONTH),
) {
    val isRecurring: Boolean
        get() = frequency.isRecurring

    val canExpire: Boolean
        get() = when {
            !isRecurring -> true
            frequency == ScheduledFrequency.GEEKY -> {
                val parsed = parseGeekyRRule(geekyRRule)
                parsed != null && (parsed.count != null || parsed.untilDate != null)
            }
            else -> until != ScheduledUntil.INDEFINITELY
        }

    val startDateTime: LocalDateTime
        get() = LocalDateTime(startDate, LocalTime(startTime.hour, startTime.minute, 0))

    fun startInstant(timeZone: TimeZone = TimeZone.currentSystemDefault()): Instant =
        startDateTime.toInstant(timeZone)

    /**
     * Serializes to Financisto's wire format, or `null` when [frequency] is [ScheduledFrequency.NO_RECUR]
     * (matching Financisto where one-time schedules store `recurrence = null` and use `Transaction.datetime`).
     */
    fun toWireStringOrNull(): String? {
        if (!isRecurring) return null
        return serialize()
    }

    fun serialize(): String {
        val startIso = formatIsoDateTime(startDate, startTime)
        val patternPart = when (frequency) {
            ScheduledFrequency.NO_RECUR -> "NO_RECUR:null"
            ScheduledFrequency.DAILY -> "DAILY:$P_INTERVAL@${interval.coerceAtLeast(1)}#"
            ScheduledFrequency.WEEKLY -> {
                val orderedDays = ScheduledDayOfWeek.entries
                    .filter { it in weeklyDays }
                    .ifEmpty { listOf(ScheduledDayOfWeek.fromDayOfWeek(startDate.dayOfWeek)) }
                    .joinToString(separator = ",") { it.wireName }
                "WEEKLY:$P_INTERVAL@${interval.coerceAtLeast(1)}#$P_DAYS@$orderedDays#"
            }
            ScheduledFrequency.MONTHLY -> {
                val patternParam = when (monthlyPattern) {
                    ScheduledMonthlyPattern.EVERY_NTH_DAY -> monthlyDayOfMonth.coerceIn(1, 31).toString()
                    ScheduledMonthlyPattern.SPECIFIC_DAY -> "${specificDayPrefix.name}-${specificDayPostfix.name}"
                }
                buildString {
                    append("MONTHLY:")
                    append(P_INTERVAL).append('@').append(interval.coerceAtLeast(1)).append('#')
                    append(P_COUNT).append("@1#")
                    append(P_MONTHLY_PATTERN).append("_0@").append(monthlyPattern.name).append('#')
                    append(P_MONTHLY_PATTERN_PARAMS).append("_0@").append(patternParam).append('#')
                }
            }
            ScheduledFrequency.GEEKY -> {
                val normalized = geekyRRule.trim()
                    .removePrefix("RRULE:")
                    .removePrefix("rrule:")
                    .uppercase(Locale.ROOT)
                "GEEKY:$P_INTERVAL@$normalized#"
            }
        }
        val periodPart = if (frequency == ScheduledFrequency.NO_RECUR || frequency == ScheduledFrequency.GEEKY) {
            "${ScheduledUntil.INDEFINITELY.wireName}:null"
        } else {
            when (until) {
                ScheduledUntil.INDEFINITELY -> "${ScheduledUntil.INDEFINITELY.wireName}:null"
                ScheduledUntil.EXACTLY_TIMES ->
                    "${ScheduledUntil.EXACTLY_TIMES.wireName}:$P_COUNT@${exactCount.coerceAtLeast(1)}#"
                ScheduledUntil.STOPS_ON_DATE ->
                    "${ScheduledUntil.STOPS_ON_DATE.wireName}:$P_DATE@${formatRfc2445Date(stopsOnDate)}#"
            }
        }
        return "$startIso~$patternPart~$periodPart"
    }

    /**
     * Generates up to [maxCount] scheduled occurrences at or after [afterInclusive] (and optionally
     * at or before [beforeInclusive]).
     *
     * Respects [startDateTime], [until] (`EXACTLY_TIMES` counts from [startDateTime]), and
     * `STOPS_ON_DATE` (inclusive through [stopsOnDate] at [startTime]).
     */
    fun generateOccurrences(
        afterInclusive: Instant,
        maxCount: Int = 5,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
        beforeInclusive: Instant? = null,
    ): List<Instant> {
        if (maxCount <= 0 || !isRecurring) return emptyList()
        if (beforeInclusive != null && beforeInclusive < afterInclusive) return emptyList()

        val startDt = startDateTime
        val startInst = startDt.toInstant(timeZone)
        val normalizedTime = LocalTime(startTime.hour, startTime.minute, 0)

        if (frequency == ScheduledFrequency.GEEKY) {
            return generateGeekyOccurrences(
                rawRule = geekyRRule,
                startDt = startDt,
                afterInclusive = afterInclusive,
                maxCount = maxCount,
                timeZone = timeZone,
                beforeInclusive = beforeInclusive,
            )
        }

        val countLimit = if (until == ScheduledUntil.EXACTLY_TIMES) exactCount.coerceAtLeast(1) else null
        val ruleUntilInstant = if (until == ScheduledUntil.STOPS_ON_DATE) {
            LocalDateTime(stopsOnDate, normalizedTime).toInstant(timeZone)
        } else {
            null
        }
        val untilInstant = minInstant(ruleUntilInstant, beforeInclusive)
        if (untilInstant != null && untilInstant < startInst) return emptyList()

        val results = ArrayList<Instant>(maxCount.coerceAtMost(32))
        var emittedTotal = 0

        fun emitCandidate(date: LocalDate): Boolean {
            val candidateInst = LocalDateTime(date, normalizedTime).toInstant(timeZone)
            if (candidateInst < startInst) return true
            if (untilInstant != null && candidateInst > untilInstant) return false
            emittedTotal++
            if (candidateInst >= afterInclusive) {
                results.add(candidateInst)
                if (results.size >= maxCount) return false
            }
            if (countLimit != null && emittedTotal >= countLimit) return false
            return true
        }

        val step = interval.coerceAtLeast(1)
        when (frequency) {
            ScheduledFrequency.DAILY -> {
                var date = startDate
                // Fast-forward when unbounded by count and well before afterInclusive
                if (countLimit == null && afterInclusive > startInst) {
                    val afterDate = afterInclusive.toLocalDateTime(timeZone).date
                    val daysBetween = (afterDate.toEpochDays() - startDate.toEpochDays()).toInt()
                    if (daysBetween > step) {
                        val skippedSteps = (daysBetween / step) - 1
                        if (skippedSteps > 0) {
                            date = startDate.plus(skippedSteps * step, DateTimeUnit.DAY)
                        }
                    }
                }
                var guard = 0
                while (guard++ < MAX_SEARCH_STEPS) {
                    if (!emitCandidate(date)) break
                    date = date.plus(step, DateTimeUnit.DAY)
                }
            }
            ScheduledFrequency.WEEKLY -> {
                val activeDays = ScheduledDayOfWeek.entries
                    .filter { it in weeklyDays }
                    .ifEmpty { return emptyList() }
                val mondayOfStartWeek = startDate.plus(-(startDate.dayOfWeek.isoDayNumber - 1), DateTimeUnit.DAY)
                var weekStart = mondayOfStartWeek
                if (countLimit == null && afterInclusive > startInst) {
                    val afterDate = afterInclusive.toLocalDateTime(timeZone).date
                    val daysBetween = (afterDate.toEpochDays() - mondayOfStartWeek.toEpochDays()).toInt()
                    val stepDays = step * 7
                    if (daysBetween > stepDays) {
                        val skippedWeeks = (daysBetween / stepDays) - 1
                        if (skippedWeeks > 0) {
                            weekStart = mondayOfStartWeek.plus(skippedWeeks * stepDays, DateTimeUnit.DAY)
                        }
                    }
                }
                var guard = 0
                outer@ while (guard++ < MAX_SEARCH_STEPS) {
                    for (day in activeDays) {
                        val date = weekStart.plus(day.isoDayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY)
                        if (!emitCandidate(date)) break@outer
                    }
                    weekStart = weekStart.plus(step * 7, DateTimeUnit.DAY)
                }
            }
            ScheduledFrequency.MONTHLY -> {
                var year = startDate.year
                var monthNumber = startDate.month.number
                var guard = 0
                while (guard++ < MAX_SEARCH_STEPS) {
                    val candidateDate = resolveMonthlyDate(year, monthNumber)
                    if (candidateDate != null) {
                        if (!emitCandidate(candidateDate)) break
                    } else if (untilInstant != null) {
                        val firstOfMonth = LocalDateTime(LocalDate(year, monthNumber, 1), normalizedTime)
                            .toInstant(timeZone)
                        if (firstOfMonth > untilInstant) break
                    }
                    val totalMonths = (year * 12 + (monthNumber - 1)) + step
                    year = totalMonths / 12
                    monthNumber = (totalMonths % 12) + 1
                }
            }
            else -> Unit
        }
        return results
    }

    fun generateOccurrencesInRange(
        startInclusive: Instant,
        endInclusive: Instant,
        maxCount: Int = DEFAULT_RANGE_MAX_OCCURRENCES,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
    ): List<Instant> {
        if (endInclusive < startInclusive || maxCount <= 0) return emptyList()
        return generateOccurrences(
            afterInclusive = startInclusive,
            maxCount = maxCount,
            timeZone = timeZone,
            beforeInclusive = endInclusive,
        )
    }

    fun nextOccurrence(
        afterInclusive: Instant,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
    ): Instant? = generateOccurrences(afterInclusive, maxCount = 1, timeZone = timeZone).firstOrNull()

    private fun resolveMonthlyDate(year: Int, monthNumber: Int): LocalDate? {
        val monthLen = YearMonth(year, monthNumber).numberOfDays
        return when (monthlyPattern) {
            ScheduledMonthlyPattern.EVERY_NTH_DAY -> {
                val targetDay = monthlyDayOfMonth
                if (targetDay in 1..monthLen) LocalDate(year, monthNumber, targetDay) else null
            }
            ScheduledMonthlyPattern.SPECIFIC_DAY -> {
                resolveSpecificDayInMonth(year, monthNumber, specificDayPrefix, specificDayPostfix)
            }
        }
    }

    companion object {
        const val DEFAULT_EXACT_COUNT = 10
        const val DEFAULT_RANGE_MAX_OCCURRENCES = 2_000
        const val DEFAULT_GEEKY_RRULE = "FREQ=MONTHLY;BYDAY=FR;BYMONTHDAY=13"

        private const val MAX_SEARCH_STEPS = 50_000
        private const val P_INTERVAL = "interval"
        private const val P_DAYS = "days"
        private const val P_COUNT = "count"
        private const val P_DATE = "date"
        private const val P_MONTHLY_PATTERN = "monthly_pattern"
        private const val P_MONTHLY_PATTERN_PARAMS = "monthly_pattern_params"

        fun createDefault(
            anchorInstant: Instant = Clock.System.now(),
            frequency: ScheduledFrequency = ScheduledFrequency.MONTHLY,
            timeZone: TimeZone = TimeZone.currentSystemDefault(),
        ): ScheduledRecurrence {
            val ldt = anchorInstant.toLocalDateTime(timeZone)
            val date = ldt.date
            val time = LocalTime(ldt.hour, ldt.minute, 0)
            return ScheduledRecurrence(
                frequency = frequency,
                startDate = date,
                startTime = time,
                interval = 1,
                weeklyDays = setOf(ScheduledDayOfWeek.fromDayOfWeek(date.dayOfWeek)),
                monthlyPattern = ScheduledMonthlyPattern.EVERY_NTH_DAY,
                monthlyDayOfMonth = date.day,
                specificDayPrefix = SpecificDayPrefix.FIRST,
                specificDayPostfix = SpecificDayPostfix.DAY,
                geekyRRule = DEFAULT_GEEKY_RRULE,
                until = ScheduledUntil.INDEFINITELY,
                exactCount = DEFAULT_EXACT_COUNT,
                stopsOnDate = date.plus(6, DateTimeUnit.MONTH),
            )
        }

        fun parse(raw: String?): ScheduledRecurrence? {
            if (raw.isNullOrBlank()) return null
            val parts = raw.split('~')
            if (parts.size < 3) return null

            val startDt = parseIsoDateTime(parts[0]) ?: return null
            val patternColon = parts[1].indexOf(':')
            if (patternColon <= 0) return null
            val freqName = parts[1].substring(0, patternColon).trim().uppercase(Locale.ROOT)
            val freq = ScheduledFrequency.entries.firstOrNull { it.name == freqName } ?: return null
            val patternParamsRaw = parts[1].substring(patternColon + 1)
            val patternMap = parseStateMap(patternParamsRaw)

            val periodColon = parts[2].indexOf(':')
            val until = if (periodColon > 0) {
                ScheduledUntil.fromWireName(parts[2].substring(0, periodColon)) ?: ScheduledUntil.INDEFINITELY
            } else {
                ScheduledUntil.INDEFINITELY
            }
            val periodMap = if (periodColon > 0) {
                parseStateMap(parts[2].substring(periodColon + 1))
            } else {
                emptyMap()
            }

            var interval = 1
            var weeklyDays = setOf(ScheduledDayOfWeek.fromDayOfWeek(startDt.date.dayOfWeek))
            var monthlyPattern = ScheduledMonthlyPattern.EVERY_NTH_DAY
            var monthlyDayOfMonth = startDt.date.day
            var specificPrefix = SpecificDayPrefix.FIRST
            var specificPostfix = SpecificDayPostfix.DAY
            var geekyRule = DEFAULT_GEEKY_RRULE

            when (freq) {
                ScheduledFrequency.NO_RECUR -> Unit
                ScheduledFrequency.DAILY -> {
                    interval = patternMap[P_INTERVAL]?.toIntOrNull()?.coerceAtLeast(1) ?: 1
                }
                ScheduledFrequency.WEEKLY -> {
                    interval = patternMap[P_INTERVAL]?.toIntOrNull()?.coerceAtLeast(1) ?: 1
                    val parsedDays = patternMap[P_DAYS]
                        ?.split(',')
                        ?.mapNotNull(ScheduledDayOfWeek::fromWireName)
                        ?.toSet()
                        .orEmpty()
                    if (parsedDays.isNotEmpty()) {
                        weeklyDays = parsedDays
                    }
                }
                ScheduledFrequency.MONTHLY -> {
                    interval = patternMap[P_INTERVAL]?.toIntOrNull()?.coerceAtLeast(1) ?: 1
                    val mpRaw = patternMap["${P_MONTHLY_PATTERN}_0"]
                    monthlyPattern = ScheduledMonthlyPattern.entries
                        .firstOrNull { it.name.equals(mpRaw, ignoreCase = true) }
                        ?: ScheduledMonthlyPattern.EVERY_NTH_DAY
                    val mpParam = patternMap["${P_MONTHLY_PATTERN_PARAMS}_0"].orEmpty()
                    when (monthlyPattern) {
                        ScheduledMonthlyPattern.EVERY_NTH_DAY -> {
                            monthlyDayOfMonth = mpParam.toIntOrNull()?.coerceIn(1, 31) ?: startDt.date.day
                        }
                        ScheduledMonthlyPattern.SPECIFIC_DAY -> {
                            val dashIdx = mpParam.indexOf('-')
                            if (dashIdx > 0) {
                                specificPrefix = SpecificDayPrefix.fromWireName(mpParam.substring(0, dashIdx))
                                    ?: SpecificDayPrefix.FIRST
                                specificPostfix = SpecificDayPostfix.fromWireName(mpParam.substring(dashIdx + 1))
                                    ?: SpecificDayPostfix.DAY
                            }
                        }
                    }
                }
                ScheduledFrequency.GEEKY -> {
                    geekyRule = patternMap[P_INTERVAL]?.trim()?.ifEmpty { DEFAULT_GEEKY_RRULE }
                        ?: DEFAULT_GEEKY_RRULE
                }
            }

            val exactCount = periodMap[P_COUNT]?.toIntOrNull()?.coerceAtLeast(1) ?: DEFAULT_EXACT_COUNT
            val stopsOnDate = periodMap[P_DATE]?.let(::parseRfc2445Date)
                ?: startDt.date.plus(6, DateTimeUnit.MONTH)

            return ScheduledRecurrence(
                frequency = freq,
                startDate = startDt.date,
                startTime = LocalTime(startDt.hour, startDt.minute, 0),
                interval = interval,
                weeklyDays = weeklyDays,
                monthlyPattern = monthlyPattern,
                monthlyDayOfMonth = monthlyDayOfMonth,
                specificDayPrefix = specificPrefix,
                specificDayPostfix = specificPostfix,
                geekyRRule = geekyRule,
                until = until,
                exactCount = exactCount,
                stopsOnDate = stopsOnDate,
            )
        }

        /**
         * Computes the next scheduled execution [Instant] for a [TransactionType.SCHEDULED] row.
         *
         * - For recurring transactions: returns the first occurrence at or after [now] (and strictly
         *   after [lastRecurrenceMillis] if present), or `null` if the recurrence has expired.
         * - For one-time scheduled transactions (`recurrenceRaw == null` or `NO_RECUR`): returns
         *   [datetime] if not yet executed (`lastRecurrenceMillis == null` or earlier than
         *   [datetime], e.g. legacy Financisto backups or rescheduled items), else `null`.
         */
        fun computeNextScheduledOccurrence(
            datetime: Instant,
            recurrenceRaw: String?,
            lastRecurrenceMillis: Long?,
            now: Instant = Clock.System.now(),
            timeZone: TimeZone = TimeZone.currentSystemDefault(),
        ): Instant? {
            val parsed = parse(recurrenceRaw)
            if (parsed == null || !parsed.isRecurring) {
                val alreadyExecuted = lastRecurrenceMillis != null &&
                    lastRecurrenceMillis >= datetime.toEpochMilliseconds()
                return if (alreadyExecuted) null else datetime
            }
            val lowerBound = if (lastRecurrenceMillis != null) {
                val afterLast = Instant.fromEpochMilliseconds(lastRecurrenceMillis + 1L)
                if (afterLast > now) afterLast else now
            } else {
                now
            }
            return parsed.nextOccurrence(afterInclusive = lowerBound, timeZone = timeZone)
        }

        /**
         * Validates a custom RFC 2445 RRULE string (for [ScheduledFrequency.GEEKY]).
         */
        fun isValidGeekyRRule(rawRule: String): Boolean = parseGeekyRRule(rawRule) != null

        private fun parseStateMap(raw: String): Map<String, String> {
            if (raw.isBlank() || raw.equals("null", ignoreCase = true)) return emptyMap()
            val result = LinkedHashMap<String, String>()
            for (entry in raw.split('#')) {
                if (entry.isBlank()) continue
                val at = entry.indexOf('@')
                if (at > 0) {
                    result[entry.substring(0, at)] = entry.substring(at + 1)
                }
            }
            return result
        }

        private fun formatIsoDateTime(date: LocalDate, time: LocalTime): String =
            "${pad4(date.year)}-${pad2(date.month.number)}-${pad2(date.day)}T${pad2(time.hour)}:${pad2(time.minute)}:00"

        private fun parseIsoDateTime(raw: String): LocalDateTime? {
            val trimmed = raw.trim()
            val tIdx = trimmed.indexOf('T')
            if (tIdx <= 0) return null
            val dateParts = trimmed.substring(0, tIdx).split('-')
            val timeParts = trimmed.substring(tIdx + 1).split(':')
            if (dateParts.size != 3 || timeParts.size < 2) return null
            val year = dateParts[0].toIntOrNull() ?: return null
            val month = dateParts[1].toIntOrNull() ?: return null
            val day = dateParts[2].toIntOrNull() ?: return null
            val hour = timeParts[0].toIntOrNull() ?: return null
            val minute = timeParts[1].toIntOrNull() ?: return null
            val second = timeParts.getOrNull(2)?.take(2)?.toIntOrNull() ?: 0
            return runCatching {
                LocalDateTime(
                    date = LocalDate(year, month, day),
                    time = LocalTime(hour, minute, second),
                )
            }.getOrNull()
        }

        private fun formatRfc2445Date(date: LocalDate): String =
            "${pad4(date.year)}${pad2(date.month.number)}${pad2(date.day)}T000000"

        private fun parseRfc2445Date(raw: String): LocalDate? {
            val cleaned = raw.trim()
            if (cleaned.length < 8) return null
            val year = cleaned.substring(0, 4).toIntOrNull() ?: return null
            val month = cleaned.substring(4, 6).toIntOrNull() ?: return null
            val day = cleaned.substring(6, 8).toIntOrNull() ?: return null
            return runCatching { LocalDate(year, month, day) }.getOrNull()
        }

        private fun pad2(v: Int): String = v.toString().padStart(2, '0')
        private fun pad4(v: Int): String = v.toString().padStart(4, '0')

        private fun resolveSpecificDayInMonth(
            year: Int,
            monthNumber: Int,
            prefix: SpecificDayPrefix,
            postfix: SpecificDayPostfix,
        ): LocalDate? {
            val monthLen = YearMonth(year, monthNumber).numberOfDays
            val matchingDates = ArrayList<LocalDate>(monthLen)
            for (day in 1..monthLen) {
                val date = LocalDate(year, monthNumber, day)
                val matches = when (postfix) {
                    SpecificDayPostfix.DAY -> true
                    SpecificDayPostfix.WEEKDAY -> date.dayOfWeek.isoDayNumber in 1..5
                    SpecificDayPostfix.WEEKEND_DAY -> date.dayOfWeek.isoDayNumber >= 6
                    SpecificDayPostfix.SUNDAY -> date.dayOfWeek == DayOfWeek.SUNDAY
                    SpecificDayPostfix.MONDAY -> date.dayOfWeek == DayOfWeek.MONDAY
                    SpecificDayPostfix.TUESDAY -> date.dayOfWeek == DayOfWeek.TUESDAY
                    SpecificDayPostfix.WEDNESDAY -> date.dayOfWeek == DayOfWeek.WEDNESDAY
                    SpecificDayPostfix.THURSDAY -> date.dayOfWeek == DayOfWeek.THURSDAY
                    SpecificDayPostfix.FRIDAY -> date.dayOfWeek == DayOfWeek.FRIDAY
                    SpecificDayPostfix.SATURDAY -> date.dayOfWeek == DayOfWeek.SATURDAY
                }
                if (matches) matchingDates.add(date)
            }
            if (matchingDates.isEmpty()) return null
            return when (prefix) {
                SpecificDayPrefix.LAST -> matchingDates.last()
                else -> matchingDates.getOrNull(prefix.ordinalPosition - 1)
            }
        }

        // --- Minimal RFC 2445 RRULE parser & evaluator for GEEKY mode ---

        private enum class RRuleFreq { DAILY, WEEKLY, MONTHLY, YEARLY }

        private data class ByDaySpec(
            val ordinal: Int?, // e.g., 1, 2, -1, or null for any
            val dayOfWeek: DayOfWeek,
        )

        private data class ParsedRRule(
            val freq: RRuleFreq,
            val interval: Int,
            val count: Int?,
            val untilDate: LocalDate?,
            val byMonth: Set<Int>,
            val byMonthDay: Set<Int>,
            val byDay: List<ByDaySpec>,
            val bySetPos: Set<Int>,
        )

        private fun parseGeekyRRule(rawRule: String): ParsedRRule? {
            val cleaned = rawRule.trim()
                .removePrefix("RRULE:")
                .removePrefix("rrule:")
                .trim()
            if (cleaned.isEmpty()) return null

            val kv = LinkedHashMap<String, String>()
            for (token in cleaned.split(';')) {
                val part = token.trim()
                if (part.isEmpty()) continue
                val eq = part.indexOf('=')
                if (eq <= 0 || eq == part.lastIndex) return null
                kv[part.substring(0, eq).trim().uppercase(Locale.ROOT)] =
                    part.substring(eq + 1).trim().uppercase(Locale.ROOT)
            }

            val freq = when (kv["FREQ"]) {
                "DAILY" -> RRuleFreq.DAILY
                "WEEKLY" -> RRuleFreq.WEEKLY
                "MONTHLY" -> RRuleFreq.MONTHLY
                "YEARLY" -> RRuleFreq.YEARLY
                else -> return null
            }

            val interval = kv["INTERVAL"]?.let {
                it.toIntOrNull()?.takeIf { n -> n >= 1 } ?: return null
            } ?: 1

            val count = kv["COUNT"]?.let {
                it.toIntOrNull()?.takeIf { n -> n >= 1 } ?: return null
            }

            val untilDate = kv["UNTIL"]?.let {
                parseRfc2445Date(it) ?: return null
            }

            val byMonth = kv["BYMONTH"]?.split(',')?.map {
                it.trim().toIntOrNull()?.takeIf { m -> m in 1..12 } ?: return null
            }?.toSet().orEmpty()

            val byMonthDay = kv["BYMONTHDAY"]?.let { raw ->
                raw.split(',').map {
                    it.trim().toIntOrNull()?.takeIf { d -> d in -31..31 && d != 0 } ?: return null
                }.toSet()
            }.orEmpty()

            val byDay = kv["BYDAY"]?.let { raw ->
                raw.split(',').map { item ->
                    val trimmed = item.trim()
                    if (trimmed.length < 2) return null
                    val dayCode = trimmed.takeLast(2)
                    val dow = ScheduledDayOfWeek.fromWireName(dayCode)?.isoDayOfWeek ?: return null
                    val prefixStr = trimmed.dropLast(2)
                    val ord = if (prefixStr.isEmpty()) {
                        null
                    } else {
                        prefixStr.toIntOrNull()?.takeIf { n -> n != 0 && n in -53..53 } ?: return null
                    }
                    ByDaySpec(ordinal = ord, dayOfWeek = dow)
                }
            }.orEmpty()

            val bySetPos = kv["BYSETPOS"]?.let { raw ->
                raw.split(',').map {
                    it.trim().toIntOrNull()?.takeIf { p -> p != 0 && p in -366..366 } ?: return null
                }.toSet()
            }.orEmpty()

            return ParsedRRule(
                freq = freq,
                interval = interval,
                count = count,
                untilDate = untilDate,
                byMonth = byMonth,
                byMonthDay = byMonthDay,
                byDay = byDay,
                bySetPos = bySetPos,
            )
        }

        private fun minInstant(a: Instant?, b: Instant?): Instant? = when {
            a == null -> b
            b == null -> a
            a <= b -> a
            else -> b
        }

        private fun generateGeekyOccurrences(
            rawRule: String,
            startDt: LocalDateTime,
            afterInclusive: Instant,
            maxCount: Int,
            timeZone: TimeZone,
            beforeInclusive: Instant? = null,
        ): List<Instant> {
            val rule = parseGeekyRRule(rawRule) ?: return emptyList()
            val startDate = startDt.date
            val time = LocalTime(startDt.hour, startDt.minute, 0)
            val startInst = LocalDateTime(startDate, time).toInstant(timeZone)
            val ruleUntilInst = rule.untilDate?.let { LocalDateTime(it, LocalTime(23, 59, 59)).toInstant(timeZone) }
            val untilInst = minInstant(ruleUntilInst, beforeInclusive)
            if (untilInst != null && untilInst < startInst) return emptyList()

            val results = ArrayList<Instant>(maxCount.coerceAtMost(32))
            var emitted = 0

            fun emitDate(date: LocalDate): Boolean {
                val inst = LocalDateTime(date, time).toInstant(timeZone)
                if (inst < startInst) return true
                if (untilInst != null && inst > untilInst) return false
                emitted++
                if (inst >= afterInclusive) {
                    results.add(inst)
                    if (results.size >= maxCount) return false
                }
                if (rule.count != null && emitted >= rule.count) return false
                return true
            }

            fun applySetPos(dates: List<LocalDate>): List<LocalDate> {
                if (rule.bySetPos.isEmpty()) return dates
                val sorted = dates.distinct().sorted()
                return rule.bySetPos.mapNotNull { pos ->
                    val idx = if (pos > 0) pos - 1 else sorted.size + pos
                    sorted.getOrNull(idx)
                }.distinct().sorted()
            }

            fun matchMonthDays(year: Int, month: Int): List<LocalDate> {
                if (rule.byMonth.isNotEmpty() && month !in rule.byMonth) return emptyList()
                val monthLen = YearMonth(year, month).numberOfDays
                var candidates = (1..monthLen).map { LocalDate(year, month, it) }

                if (rule.byMonthDay.isNotEmpty()) {
                    val resolvedDays = rule.byMonthDay.mapNotNull { d ->
                        val actual = if (d > 0) d else monthLen + 1 + d
                        actual.takeIf { it in 1..monthLen }
                    }.toSet()
                    candidates = candidates.filter { it.day in resolvedDays }
                }

                if (rule.byDay.isNotEmpty()) {
                    val allowedDates = HashSet<LocalDate>()
                    for (spec in rule.byDay) {
                        val matching = (1..monthLen)
                            .map { LocalDate(year, month, it) }
                            .filter { it.dayOfWeek == spec.dayOfWeek }
                        if (spec.ordinal == null) {
                            allowedDates.addAll(matching)
                        } else {
                            val idx = if (spec.ordinal > 0) spec.ordinal - 1 else matching.size + spec.ordinal
                            matching.getOrNull(idx)?.let(allowedDates::add)
                        }
                    }
                    candidates = candidates.filter { it in allowedDates }
                }

                if (rule.byMonthDay.isEmpty() && rule.byDay.isEmpty()) {
                    val d = startDate.day
                    candidates = if (d <= monthLen) listOf(LocalDate(year, month, d)) else emptyList()
                }
                return applySetPos(candidates)
            }

            var guard = 0
            when (rule.freq) {
                RRuleFreq.DAILY -> {
                    var date = startDate
                    while (guard++ < MAX_SEARCH_STEPS) {
                        val monthOk = rule.byMonth.isEmpty() || date.month.number in rule.byMonth
                        val dayOk = rule.byDay.isEmpty() || rule.byDay.any { it.dayOfWeek == date.dayOfWeek }
                        val monthDayOk = if (rule.byMonthDay.isEmpty()) {
                            true
                        } else {
                            val mLen = YearMonth(date.year, date.month.number).numberOfDays
                            rule.byMonthDay.any { d -> (if (d > 0) d else mLen + 1 + d) == date.day }
                        }
                        if (monthOk && dayOk && monthDayOk) {
                            if (!emitDate(date)) break
                        } else if (untilInst != null && LocalDateTime(date, time).toInstant(timeZone) > untilInst) {
                            break
                        }
                        date = date.plus(rule.interval, DateTimeUnit.DAY)
                    }
                }
                RRuleFreq.WEEKLY -> {
                    val mondayOfStart = startDate.plus(-(startDate.dayOfWeek.isoDayNumber - 1), DateTimeUnit.DAY)
                    var weekStart = mondayOfStart
                    val targetDays = if (rule.byDay.isNotEmpty()) {
                        rule.byDay.map { it.dayOfWeek }.distinct().sortedBy { it.isoDayNumber }
                    } else {
                        listOf(startDate.dayOfWeek)
                    }
                    outer@ while (guard++ < MAX_SEARCH_STEPS) {
                        val weekCandidates = targetDays.map { dow ->
                            weekStart.plus(dow.isoDayNumber - 1, DateTimeUnit.DAY)
                        }.filter { d ->
                            rule.byMonth.isEmpty() || d.month.number in rule.byMonth
                        }
                        for (d in applySetPos(weekCandidates)) {
                            if (!emitDate(d)) break@outer
                        }
                        if (untilInst != null && LocalDateTime(weekStart, time).toInstant(timeZone) > untilInst) {
                            break@outer
                        }
                        weekStart = weekStart.plus(rule.interval * 7, DateTimeUnit.DAY)
                    }
                }
                RRuleFreq.MONTHLY -> {
                    var year = startDate.year
                    var month = startDate.month.number
                    outer@ while (guard++ < MAX_SEARCH_STEPS) {
                        val dates = matchMonthDays(year, month)
                        for (d in dates) {
                            if (!emitDate(d)) break@outer
                        }
                        if (untilInst != null) {
                            val firstOfMonth = LocalDateTime(LocalDate(year, month, 1), time).toInstant(timeZone)
                            if (firstOfMonth > untilInst) break@outer
                        }
                        val totalMonths = (year * 12 + (month - 1)) + rule.interval
                        year = totalMonths / 12
                        month = (totalMonths % 12) + 1
                    }
                }
                RRuleFreq.YEARLY -> {
                    var year = startDate.year
                    val months = rule.byMonth.ifEmpty { setOf(startDate.month.number) }.sorted()
                    outer@ while (guard++ < MAX_SEARCH_STEPS) {
                        val yearDates = months.flatMap { m -> matchMonthDays(year, m) }
                        for (d in applySetPos(yearDates)) {
                            if (!emitDate(d)) break@outer
                        }
                        if (untilInst != null) {
                            val jan1 = LocalDateTime(LocalDate(year, 1, 1), time).toInstant(timeZone)
                            if (jan1 > untilInst) break@outer
                        }
                        year += rule.interval
                    }
                }
            }
            return results
        }
    }
}
