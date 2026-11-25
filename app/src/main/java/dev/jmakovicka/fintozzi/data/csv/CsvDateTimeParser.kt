package dev.jmakovicka.fintozzi.data.csv

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

/**
 * Result of parsing a CSV `date` cell, which may also carry an embedded time component
 * (e.g. `2026-04-15 14:30:00` or `2026-04-15T14:30`).
 */
data class ParsedCsvDate(
    val date: LocalDate,
    val embeddedTime: LocalTime? = null,
)

/**
 * Autodetecting date/time parser for CSV transaction imports.
 *
 * Supported date formats (all require a 4-digit year):
 * - ISO-8601: `yyyy-MM-dd` (and `yyyy-M-d`), optionally followed by `T` or space and `HH:mm[:ss]`
 * - Dotted European: `dd.MM.yyyy` (and `d.M.yyyy`)
 * - Slash American: `MM/dd/yyyy` (and `M/d/yyyy`)
 *
 * Supported time formats:
 * - `HH:mm:ss` or `HH:mm` (also accepting single-digit hour `H:mm[:ss]`)
 */
object CsvDateTimeParser {

    private val ISO_DATE_REGEX = Regex("""^(\d{4})-(\d{1,2})-(\d{1,2})(?:[T\s]+(.+))?$""")
    private val DOTTED_DATE_REGEX = Regex("""^(\d{1,2})\.(\d{1,2})\.(\d{4})(?:\s+(.+))?$""")
    private val SLASH_DATE_REGEX = Regex("""^(\d{1,2})/(\d{1,2})/(\d{4})(?:\s+(.+))?$""")
    private val TIME_REGEX = Regex("""^(\d{1,2}):(\d{2})(?::(\d{2}))?$""")

    /**
     * Parses [raw] into a [ParsedCsvDate], or returns `null` if [raw] does not match any
     * supported date format or represents an invalid calendar date/time.
     */
    fun parseDate(raw: String): ParsedCsvDate? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null

        ISO_DATE_REGEX.matchEntire(trimmed)?.let { match ->
            val year = match.groupValues[1].toIntOrNull() ?: return null
            val month = match.groupValues[2].toIntOrNull() ?: return null
            val day = match.groupValues[3].toIntOrNull() ?: return null
            val timePart = match.groupValues[4]
            return buildParsedDate(year, month, day, timePart)
        }

        DOTTED_DATE_REGEX.matchEntire(trimmed)?.let { match ->
            val day = match.groupValues[1].toIntOrNull() ?: return null
            val month = match.groupValues[2].toIntOrNull() ?: return null
            val year = match.groupValues[3].toIntOrNull() ?: return null
            val timePart = match.groupValues[4]
            return buildParsedDate(year, month, day, timePart)
        }

        SLASH_DATE_REGEX.matchEntire(trimmed)?.let { match ->
            // Slash dates are always interpreted as American MM/dd/yyyy.
            val month = match.groupValues[1].toIntOrNull() ?: return null
            val day = match.groupValues[2].toIntOrNull() ?: return null
            val year = match.groupValues[3].toIntOrNull() ?: return null
            val timePart = match.groupValues[4]
            return buildParsedDate(year, month, day, timePart)
        }

        return null
    }

    /**
     * Parses [raw] as `HH:mm` or `HH:mm:ss`, or returns `null` if invalid.
     */
    fun parseTime(raw: String): LocalTime? {
        val trimmed = raw.trim()
        val match = TIME_REGEX.matchEntire(trimmed) ?: return null
        val hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].toIntOrNull() ?: return null
        val second = match.groupValues[3].takeIf { it.isNotEmpty() }?.toIntOrNull() ?: 0
        return runCatching { LocalTime(hour = hour, minute = minute, second = second) }.getOrNull()
    }

    /**
     * Combines [date] and [time] in [timeZone] and adds [deltaMillis] so multiple rows sharing
     * the same timestamp retain deterministic CSV ordering.
     */
    fun toInstant(
        date: LocalDate,
        time: LocalTime,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
        deltaMillis: Long = 0L,
    ): Instant {
        val base = LocalDateTime(date, time).toInstant(timeZone)
        return if (deltaMillis == 0L) base else base + deltaMillis.milliseconds
    }

    private fun buildParsedDate(
        year: Int,
        month: Int,
        day: Int,
        timePart: String,
    ): ParsedCsvDate? {
        val date = runCatching { LocalDate(year = year, month = month, day = day) }.getOrNull()
            ?: return null
        val embeddedTime = if (timePart.isNotEmpty()) {
            parseTime(timePart) ?: return null
        } else {
            null
        }
        return ParsedCsvDate(date = date, embeddedTime = embeddedTime)
    }
}
