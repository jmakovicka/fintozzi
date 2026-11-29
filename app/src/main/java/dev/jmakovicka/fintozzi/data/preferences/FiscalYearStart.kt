package dev.jmakovicka.fintozzi.data.preferences

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateRange
import kotlinx.datetime.minus
import java.time.YearMonth
import java.util.Locale

/**
 * Configures the calendar month (`1..12`) and day-of-month (`1..31`) on which a fiscal year begins.
 * Defaults to April 1.
 */
data class FiscalYearStart(
    val month: Int = DEFAULT_MONTH,
    val day: Int = DEFAULT_DAY,
) {
    init {
        require(month in 1..12) { "Fiscal year start month must be in 1..12, got $month" }
        val maxDay = maxDayForMonth(month)
        require(day in 1..maxDay) {
            "Fiscal year start day for month $month must be in 1..$maxDay, got $day"
        }
    }

    /**
     * Returns the fiscal year start date in [year], clamping Feb 29 to Feb 28 in non-leap years.
     */
    fun dateInYear(year: Int): LocalDate {
        val clampedDay = day.coerceAtMost(YearMonth.of(year, month).lengthOfMonth())
        return LocalDate(year, month, clampedDay)
    }

    /**
     * Resolves the calendar year in which the fiscal year containing [today] began.
     */
    fun currentFiscalStartYear(today: LocalDate): Int {
        val thisYearStart = dateInYear(today.year)
        return if (today < thisYearStart) today.year - 1 else today.year
    }

    /**
     * Resolves the inclusive date range for the fiscal year starting in [startYear].
     */
    fun fiscalYearRangeStartingIn(startYear: Int): LocalDateRange {
        val start = dateInYear(startYear)
        val end = dateInYear(startYear + 1).minus(1, DateTimeUnit.DAY)
        return start..end
    }

    fun thisFiscalYearRange(today: LocalDate): LocalDateRange =
        fiscalYearRangeStartingIn(currentFiscalStartYear(today))

    fun lastFiscalYearRange(today: LocalDate): LocalDateRange =
        fiscalYearRangeStartingIn(currentFiscalStartYear(today) - 1)

    fun thisAndLastFiscalYearRange(today: LocalDate): LocalDateRange {
        val currentStartYear = currentFiscalStartYear(today)
        val start = dateInYear(currentStartYear - 1)
        val end = dateInYear(currentStartYear + 1).minus(1, DateTimeUnit.DAY)
        return start..end
    }

    fun toStorageValue(): String = String.format(Locale.US, "%02d-%02d", month, day)

    companion object {
        const val DEFAULT_MONTH = 4
        const val DEFAULT_DAY = 1

        val DEFAULT = FiscalYearStart(month = DEFAULT_MONTH, day = DEFAULT_DAY)

        /**
         * Maximum valid day for [month] (29 for February so leap-day starts remain selectable).
         */
        fun maxDayForMonth(month: Int): Int {
            require(month in 1..12) { "Month must be in 1..12, got $month" }
            return YearMonth.of(LEAP_REFERENCE_YEAR, month).lengthOfMonth()
        }

        fun fromStorageValue(raw: String?): FiscalYearStart {
            if (raw.isNullOrBlank()) return DEFAULT
            val parts = raw.trim().split('-')
            if (parts.size != 2) return DEFAULT
            val parsedMonth = parts[0].toIntOrNull() ?: return DEFAULT
            val parsedDay = parts[1].toIntOrNull() ?: return DEFAULT
            if (parsedMonth !in 1..12) return DEFAULT
            val maxDay = maxDayForMonth(parsedMonth)
            if (parsedDay !in 1..maxDay) return DEFAULT
            return FiscalYearStart(month = parsedMonth, day = parsedDay)
        }

        private const val LEAP_REFERENCE_YEAR = 2024
    }
}
