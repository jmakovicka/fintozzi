package dev.jmakovicka.fintozzi.data.preferences

import kotlinx.datetime.DayOfWeek
import java.time.DayOfWeek as JavaDayOfWeek
import java.time.temporal.WeekFields
import java.util.Locale

enum class FirstDayOfWeek(val storageKey: String) {
    SYSTEM_DEFAULT("system_default"),
    SUNDAY("sunday"),
    MONDAY("monday");

    fun resolveDayOfWeek(locale: Locale = Locale.getDefault()): DayOfWeek = when (this) {
        SYSTEM_DEFAULT -> WeekFields.of(locale).firstDayOfWeek.toKotlinDayOfWeek()
        SUNDAY -> DayOfWeek.SUNDAY
        MONDAY -> DayOfWeek.MONDAY
    }

    companion object {
        val DEFAULT: FirstDayOfWeek = SYSTEM_DEFAULT

        fun fromStorageKey(raw: String?): FirstDayOfWeek =
            entries.firstOrNull { it.storageKey.equals(raw, ignoreCase = true) } ?: DEFAULT
    }
}

private fun JavaDayOfWeek.toKotlinDayOfWeek(): DayOfWeek = when (this) {
    JavaDayOfWeek.MONDAY -> DayOfWeek.MONDAY
    JavaDayOfWeek.TUESDAY -> DayOfWeek.TUESDAY
    JavaDayOfWeek.WEDNESDAY -> DayOfWeek.WEDNESDAY
    JavaDayOfWeek.THURSDAY -> DayOfWeek.THURSDAY
    JavaDayOfWeek.FRIDAY -> DayOfWeek.FRIDAY
    JavaDayOfWeek.SATURDAY -> DayOfWeek.SATURDAY
    JavaDayOfWeek.SUNDAY -> DayOfWeek.SUNDAY
}
