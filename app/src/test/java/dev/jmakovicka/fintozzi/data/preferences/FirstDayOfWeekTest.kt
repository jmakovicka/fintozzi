package dev.jmakovicka.fintozzi.data.preferences

import kotlinx.datetime.DayOfWeek
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.util.Locale

class FirstDayOfWeekTest {

    @Test
    fun `fromStorageKey parses known keys case-insensitively and falls back to default`() {
        assertEquals(FirstDayOfWeek.SYSTEM_DEFAULT, FirstDayOfWeek.fromStorageKey(null))
        assertEquals(FirstDayOfWeek.SYSTEM_DEFAULT, FirstDayOfWeek.fromStorageKey(""))
        assertEquals(FirstDayOfWeek.SYSTEM_DEFAULT, FirstDayOfWeek.fromStorageKey("unknown"))
        assertEquals(FirstDayOfWeek.SYSTEM_DEFAULT, FirstDayOfWeek.fromStorageKey("system_default"))
        assertEquals(FirstDayOfWeek.SUNDAY, FirstDayOfWeek.fromStorageKey("sunday"))
        assertEquals(FirstDayOfWeek.SUNDAY, FirstDayOfWeek.fromStorageKey("SUNDAY"))
        assertEquals(FirstDayOfWeek.MONDAY, FirstDayOfWeek.fromStorageKey("monday"))
        assertEquals(FirstDayOfWeek.MONDAY, FirstDayOfWeek.fromStorageKey("Monday"))
    }

    @Test
    fun `resolveDayOfWeek respects explicit overrides and locale defaults`() {
        assertEquals(DayOfWeek.SUNDAY, FirstDayOfWeek.SUNDAY.resolveDayOfWeek(Locale.GERMANY))
        assertEquals(DayOfWeek.MONDAY, FirstDayOfWeek.MONDAY.resolveDayOfWeek(Locale.US))
        assertEquals(DayOfWeek.SUNDAY, FirstDayOfWeek.SYSTEM_DEFAULT.resolveDayOfWeek(Locale.US))
        assertEquals(DayOfWeek.MONDAY, FirstDayOfWeek.SYSTEM_DEFAULT.resolveDayOfWeek(Locale.GERMANY))
    }
}
