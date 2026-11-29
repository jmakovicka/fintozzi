package dev.jmakovicka.fintozzi.data.planner

import dev.jmakovicka.fintozzi.data.scheduled.ScheduledFrequency
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledRecurrence
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledUntil
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import dev.jmakovicka.fintozzi.db.views.BlotterEntry
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Instant

class PlannerCalculatorTest {

    private val utc = TimeZone.UTC

    private fun instant(year: Int, month: Int, day: Int, hour: Int = 9, minute: Int = 0): Instant =
        LocalDateTime(LocalDate(year, month, day), LocalTime(hour, minute, 0)).toInstant(utc)

    private val checkingId = AccountId(1)
    private val checking = BlotterEntry.Companion.Account(
        title = "Checking",
        currencyId = CurrencyId(1),
        isIncludeIntoTotals = true,
    )

    private fun blotterEntry(
        id: Long,
        datetime: Instant,
        amount: Long,
        type: TransactionType = TransactionType.REGULAR,
        recurrence: String? = null,
        lastRecurrence: Long? = null,
    ): BlotterEntry = BlotterEntry(
        transaction = Transaction(
            id = TransactionId(id),
            fromAccountId = checkingId,
            fromAmount = Amount(amount),
            datetime = datetime,
            type = type,
            recurrence = recurrence,
            lastRecurrence = lastRecurrence,
        ),
        fromAccount = checking,
        toAccount = null,
        category = null,
        payeeTitle = null,
        tagIdsCsv = null,
        fromAccountBalance = null,
        toAccountBalance = null,
    )

    @Test
    fun `planner period presets resolve expected date ranges`() {
        // 2026-11-24 is Tuesday
        val today = LocalDate(2026, 11, 24)

        assertEquals(LocalDate(2026, 11, 24)..LocalDate(2026, 11, 24), PlannerPeriodPreset.TODAY.resolveDateRange(today))
        assertEquals(LocalDate(2026, 11, 25)..LocalDate(2026, 11, 25), PlannerPeriodPreset.TOMORROW.resolveDateRange(today))
        assertEquals(LocalDate(2026, 11, 23)..LocalDate(2026, 11, 29), PlannerPeriodPreset.THIS_WEEK.resolveDateRange(today))
        assertEquals(LocalDate(2026, 11, 30)..LocalDate(2026, 12, 6), PlannerPeriodPreset.NEXT_WEEK.resolveDateRange(today))
        assertEquals(LocalDate(2026, 11, 1)..LocalDate(2026, 11, 30), PlannerPeriodPreset.THIS_MONTH.resolveDateRange(today))
        assertEquals(LocalDate(2026, 12, 1)..LocalDate(2026, 12, 31), PlannerPeriodPreset.NEXT_MONTH.resolveDateRange(today))
        assertEquals(LocalDate(2026, 11, 1)..LocalDate(2026, 12, 31), PlannerPeriodPreset.THIS_AND_NEXT_MONTH.resolveDateRange(today))
        assertEquals(LocalDate(2026, 11, 1)..LocalDate(2027, 1, 31), PlannerPeriodPreset.NEXT_3_MONTHS.resolveDateRange(today))

        // Reversed custom dates normalize cleanly
        val reversedCustom = PlannerPeriod.Custom(
            startDate = LocalDate(2026, 12, 31),
            endDate = LocalDate(2026, 12, 1),
        )
        assertEquals(LocalDate(2026, 12, 1)..LocalDate(2026, 12, 31), reversedCustom.toDateRange(today))
    }

    @Test
    fun `planner week presets respect Sunday first day of week`() {
        // 2026-11-24 is Tuesday -> Sun-Sat week is Nov 22..Nov 28, next week is Nov 29..Dec 5
        val today = LocalDate(2026, 11, 24)
        assertEquals(
            LocalDate(2026, 11, 22)..LocalDate(2026, 11, 28),
            PlannerPeriodPreset.THIS_WEEK.resolveDateRange(today, firstDayOfWeek = DayOfWeek.SUNDAY),
        )
        assertEquals(
            LocalDate(2026, 11, 29)..LocalDate(2026, 12, 5),
            PlannerPeriodPreset.NEXT_WEEK.resolveDateRange(today, firstDayOfWeek = DayOfWeek.SUNDAY),
        )

        // Boundary day: Sunday 2026-11-29 starts THIS_WEEK when Sunday is first day of week
        val sunday = LocalDate(2026, 11, 29)
        assertEquals(
            LocalDate(2026, 11, 29)..LocalDate(2026, 12, 5),
            PlannerPeriodPreset.THIS_WEEK.resolveDateRange(sunday, firstDayOfWeek = DayOfWeek.SUNDAY),
        )
        assertEquals(
            LocalDate(2026, 12, 6)..LocalDate(2026, 12, 12),
            PlannerPeriodPreset.NEXT_WEEK.resolveDateRange(sunday, firstDayOfWeek = DayOfWeek.SUNDAY),
        )
    }

    @Test
    fun `resolveWindow clamps start to now for current periods and preserves future starts`() {
        val now = instant(2026, 11, 24, 15, 30)

        val thisMonthWindow = PlannerPeriod.Preset(PlannerPeriodPreset.THIS_MONTH).resolveWindow(now, utc)
        assertEquals(now, thisMonthWindow.startInclusive)
        assertEquals(LocalDate(2026, 11, 30), thisMonthWindow.endInclusive.toLocalDateTime(utc).date)

        val nextMonthWindow = PlannerPeriod.Preset(PlannerPeriodPreset.NEXT_MONTH).resolveWindow(now, utc)
        assertEquals(instant(2026, 12, 1, 0, 0), nextMonthWindow.startInclusive)
        assertEquals(LocalDate(2026, 12, 31), nextMonthWindow.endInclusive.toLocalDateTime(utc).date)
    }

    @Test
    fun `planner period codec round trips presets, custom ranges, and falls back on malformed input`() {
        val preset = PlannerPeriod.Preset(PlannerPeriodPreset.NEXT_3_MONTHS)
        assertEquals(preset, PlannerPeriodCodec.decode(PlannerPeriodCodec.encode(preset)))

        val custom = PlannerPeriod.Custom(LocalDate(2026, 12, 1), LocalDate(2027, 2, 15))
        assertEquals(custom, PlannerPeriodCodec.decode(PlannerPeriodCodec.encode(custom)))

        assertEquals(PlannerPeriod.DEFAULT, PlannerPeriodCodec.decode(null))
        assertEquals(PlannerPeriod.DEFAULT, PlannerPeriodCodec.decode("not-json"))
    }

    @Test
    fun `buildPlannedTransactions merges regular, one-time, and recurring scheduled transactions chronologically`() {
        val now = instant(2026, 11, 24, 9, 0)
        val window = PlannerPeriod.Preset(PlannerPeriodPreset.THIS_AND_NEXT_MONTH).resolveWindow(now, utc)

        val futureRegular = blotterEntry(
            id = 10,
            datetime = instant(2026, 12, 2, 12, 0),
            amount = 300_000L,
            type = TransactionType.REGULAR,
        )
        val oneTimePending = blotterEntry(
            id = 20,
            datetime = instant(2026, 11, 28, 10, 0),
            amount = -5_000L,
            type = TransactionType.SCHEDULED,
            recurrence = null,
            lastRecurrence = null,
        )
        val oneTimeExecuted = blotterEntry(
            id = 21,
            datetime = instant(2026, 11, 29, 10, 0),
            amount = -4_000L,
            type = TransactionType.SCHEDULED,
            recurrence = null,
            lastRecurrence = instant(2026, 11, 29, 10, 0).toEpochMilliseconds(),
        )
        val monthlyRent = blotterEntry(
            id = 30,
            datetime = instant(2026, 1, 1, 8, 0),
            amount = -120_000L,
            type = TransactionType.SCHEDULED,
            recurrence = ScheduledRecurrence(
                frequency = ScheduledFrequency.MONTHLY,
                startDate = LocalDate(2026, 1, 1),
                startTime = LocalTime(8, 0),
                monthlyDayOfMonth = 1,
                until = ScheduledUntil.INDEFINITELY,
            ).toWireStringOrNull(),
        )
        val weeklyGym = blotterEntry(
            id = 31,
            datetime = instant(2026, 11, 24, 9, 0),
            amount = -2_000L,
            type = TransactionType.SCHEDULED,
            recurrence = ScheduledRecurrence(
                frequency = ScheduledFrequency.DAILY,
                startDate = LocalDate(2026, 11, 24),
                startTime = LocalTime(9, 0),
                interval = 14,
                until = ScheduledUntil.EXACTLY_TIMES,
                exactCount = 3,
            ).toWireStringOrNull(),
            // First occurrence on Nov 24 already ran -> only Dec 8 and Dec 22 remain
            lastRecurrence = instant(2026, 11, 24, 9, 0).toEpochMilliseconds(),
        )

        val planned = PlannerCalculator.buildPlannedTransactions(
            regularTransactions = listOf(futureRegular),
            scheduledTransactions = listOf(oneTimePending, oneTimeExecuted, monthlyRent, weeklyGym),
            windowStart = window.startInclusive,
            windowEnd = window.endInclusive,
            now = now,
            timeZone = utc,
        )

        // Expected chronological order:
        // 1. Nov 28 - oneTimePending (id 20)
        // 2. Dec 1  - monthlyRent (id 30)
        // 3. Dec 2  - futureRegular (id 10)
        // 4. Dec 8  - weeklyGym occurrence 2 (id 31)
        // 5. Dec 22 - weeklyGym occurrence 3 (id 31)
        assertEquals(
            listOf(
                20L to LocalDate(2026, 11, 28),
                30L to LocalDate(2026, 12, 1),
                10L to LocalDate(2026, 12, 2),
                31L to LocalDate(2026, 12, 8),
                31L to LocalDate(2026, 12, 22),
            ),
            planned.map { it.entry.transaction.id.value to it.plannedDatetime.toLocalDateTime(utc).date },
        )

        assertEquals(PlannedItemSource.SCHEDULED, planned[0].source)
        assertEquals(PlannedItemSource.REGULAR, planned[2].source)
        assertEquals(
            instant(2026, 12, 1, 8, 0),
            planned[1].toProjectedBlotterEntry().transaction.datetime,
        )
    }

    @Test
    fun `buildPlannedTransactions returns empty list when window is inverted`() {
        val now = instant(2026, 11, 24, 9, 0)
        val result = PlannerCalculator.buildPlannedTransactions(
            regularTransactions = emptyList(),
            scheduledTransactions = emptyList(),
            windowStart = instant(2026, 12, 10),
            windowEnd = instant(2026, 12, 1),
            now = now,
            timeZone = utc,
        )
        assertTrue(result.isEmpty())
    }
}
