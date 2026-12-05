package dev.jmakovicka.fintozzi.data.scheduled

import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Instant

class ScheduledExecutionCalculatorTest {

    private val utc = TimeZone.UTC

    private fun instant(year: Int, month: Int, day: Int, hour: Int = 9, minute: Int = 0): Instant =
        LocalDateTime(year, month, day, hour, minute, 0).toInstant(utc)

    private fun scheduledTx(
        id: Long,
        datetime: Instant,
        recurrence: String? = null,
        lastRecurrence: Long? = null,
        status: TransactionStatus = TransactionStatus.UNRECONCILED,
        notificationOptions: String? = null,
        deleteAfterExpired: Boolean = false,
        type: TransactionType = TransactionType.SCHEDULED,
        parentId: TransactionId? = null,
    ): Transaction = Transaction(
        id = TransactionId(id),
        fromAccountId = AccountId(1L),
        fromAmount = Amount(-10_000L),
        datetime = datetime,
        type = type,
        recurrence = recurrence,
        notificationOptions = notificationOptions,
        deleteAfterExpired = deleteAfterExpired,
        status = status,
        lastRecurrence = lastRecurrence,
        parentId = parentId,
    )

    @Test
    fun `one-time schedule waits until due, posts once with template status, then expires`() {
        val scheduledAt = instant(2026, 6, 10, 9, 0)
        val tx = scheduledTx(
            id = 1L,
            datetime = scheduledAt,
            status = TransactionStatus.PENDING,
        )

        // Before scheduled time: nothing due, next wake-up is scheduledAt
        val beforePlan = ScheduledExecutionCalculator.computePlan(
            scheduledTransactions = listOf(tx),
            now = instant(2026, 6, 10, 8, 59),
            timeZone = utc,
        )
        assertTrue(beforePlan.dueOccurrences.isEmpty())
        assertTrue(beforePlan.lastRecurrenceUpdates.isEmpty())
        assertEquals(scheduledAt, beforePlan.nextWakeUpInstant)

        // 15 minutes after scheduled time: posts with PENDING status, updates lastRecurrence
        val duePlan = ScheduledExecutionCalculator.computePlan(
            scheduledTransactions = listOf(tx),
            now = instant(2026, 6, 10, 9, 15),
            timeZone = utc,
        )
        assertEquals(1, duePlan.dueOccurrences.size)
        val due = duePlan.dueOccurrences.single()
        assertEquals(TransactionId(1L), due.scheduledTransactionId)
        assertEquals(scheduledAt, due.occurrenceDatetime)
        assertEquals(TransactionStatus.PENDING, due.status)
        assertFalse(due.isRestored)
        assertTrue(due.notifyEnabled)
        assertEquals(scheduledAt.toEpochMilliseconds(), duePlan.lastRecurrenceUpdates[TransactionId(1L)])
        assertNull(duePlan.nextWakeUpInstant)

        // Re-running after lastRecurrence update is strictly idempotent
        val afterUpdate = tx.copy(lastRecurrence = duePlan.lastRecurrenceUpdates[TransactionId(1L)])
        val replayPlan = ScheduledExecutionCalculator.computePlan(
            scheduledTransactions = listOf(afterUpdate),
            now = instant(2026, 6, 10, 9, 30),
            timeZone = utc,
        )
        assertTrue(replayPlan.dueOccurrences.isEmpty())
        assertTrue(replayPlan.lastRecurrenceUpdates.isEmpty())
        assertNull(replayPlan.nextWakeUpInstant)
    }

    @Test
    fun `one-time schedule supports legacy Financisto lastRecurrence earlier than datetime and rescheduling forward`() {
        val createdAt = instant(2026, 5, 1, 10, 0)
        val scheduledAt = instant(2026, 6, 10, 9, 0)
        val legacyOneTime = scheduledTx(
            id = 2L,
            datetime = scheduledAt,
            recurrence = "2026-06-10T09:00:00~NO_RECUR:null~INDEFINETELY:null",
            lastRecurrence = createdAt.toEpochMilliseconds(),
            notificationOptions = ScheduledNotificationOptions.OFF_WIRE_VALUE,
        )

        val plan = ScheduledExecutionCalculator.computePlan(
            scheduledTransactions = listOf(legacyOneTime),
            now = instant(2026, 6, 10, 9, 5),
            timeZone = utc,
        )
        assertEquals(1, plan.dueOccurrences.size)
        assertEquals(scheduledAt, plan.dueOccurrences.single().occurrenceDatetime)
        assertFalse(plan.dueOccurrences.single().notifyEnabled)
        assertEquals(scheduledAt.toEpochMilliseconds(), plan.lastRecurrenceUpdates[TransactionId(2L)])

        // Also check computeNextScheduledOccurrence agrees when rescheduled forward
        val nextRescheduled = ScheduledRecurrence.computeNextScheduledOccurrence(
            datetime = instant(2026, 7, 1, 9, 0),
            recurrenceRaw = null,
            lastRecurrenceMillis = scheduledAt.toEpochMilliseconds(),
            now = instant(2026, 6, 15, 9, 0),
            timeZone = utc,
        )
        assertEquals(instant(2026, 7, 1, 9, 0), nextRescheduled)
    }

    @Test
    fun `overdue one-time schedule beyond 24h grace window is stamped RESTORED`() {
        val scheduledAt = instant(2026, 6, 1, 9, 0)
        val tx = scheduledTx(
            id = 3L,
            datetime = scheduledAt,
            status = TransactionStatus.CLEARED,
        )

        val plan = ScheduledExecutionCalculator.computePlan(
            scheduledTransactions = listOf(tx),
            now = instant(2026, 6, 3, 9, 0),
            mode = ScheduledExecutionMode.NORMAL,
            timeZone = utc,
        )
        assertEquals(1, plan.dueOccurrences.size)
        val due = plan.dueOccurrences.single()
        assertEquals(TransactionStatus.RESTORED, due.status)
        assertTrue(due.isRestored)
    }

    @Test
    fun `recurring schedule posts due occurrence, advances lastRecurrence, and computes next wake-up`() {
        val recurrence = ScheduledRecurrence(
            frequency = ScheduledFrequency.DAILY,
            startDate = LocalDate(2026, 6, 10),
            startTime = LocalTime(8, 0),
            interval = 1,
            until = ScheduledUntil.EXACTLY_TIMES,
            exactCount = 3,
        ).toWireStringOrNull()

        val tx = scheduledTx(
            id = 10L,
            datetime = instant(2026, 6, 10, 8, 0),
            recurrence = recurrence,
            lastRecurrence = null,
            status = TransactionStatus.UNRECONCILED,
        )

        // Day 1 at 08:10 -> posts June 10, next wake-up June 11 08:00
        val day1Plan = ScheduledExecutionCalculator.computePlan(
            scheduledTransactions = listOf(tx),
            now = instant(2026, 6, 10, 8, 10),
            timeZone = utc,
        )
        assertEquals(listOf(instant(2026, 6, 10, 8, 0)), day1Plan.dueOccurrences.map { it.occurrenceDatetime })
        assertFalse(day1Plan.dueOccurrences.single().isRestored)
        assertEquals(TransactionStatus.UNRECONCILED, day1Plan.dueOccurrences.single().status)
        assertEquals(instant(2026, 6, 11, 8, 0), day1Plan.nextWakeUpInstant)

        // Re-running on June 10 at 12:00 with updated lastRecurrence -> 0 due, wake-up still June 11 08:00
        val updatedAfterDay1 = tx.copy(lastRecurrence = day1Plan.lastRecurrenceUpdates[TransactionId(10L)])
        val middayPlan = ScheduledExecutionCalculator.computePlan(
            scheduledTransactions = listOf(updatedAfterDay1),
            now = instant(2026, 6, 10, 12, 0),
            timeZone = utc,
        )
        assertTrue(middayPlan.dueOccurrences.isEmpty())
        assertEquals(instant(2026, 6, 11, 8, 0), middayPlan.nextWakeUpInstant)

        // Device offline until June 12 09:00 -> catches up June 11 and June 12 as RESTORED, then expires
        val catchUpPlan = ScheduledExecutionCalculator.computePlan(
            scheduledTransactions = listOf(updatedAfterDay1),
            now = instant(2026, 6, 12, 9, 0),
            timeZone = utc,
        )
        assertEquals(
            listOf(instant(2026, 6, 11, 8, 0), instant(2026, 6, 12, 8, 0)),
            catchUpPlan.dueOccurrences.map { it.occurrenceDatetime },
        )
        assertTrue(catchUpPlan.dueOccurrences.all { it.isRestored && it.status == TransactionStatus.RESTORED })
        assertEquals(
            instant(2026, 6, 12, 8, 0).toEpochMilliseconds(),
            catchUpPlan.lastRecurrenceUpdates[TransactionId(10L)],
        )
        assertNull(catchUpPlan.nextWakeUpInstant)
    }

    @Test
    fun `RESTORE_MISSED mode marks even a single timely occurrence as RESTORED`() {
        val scheduledAt = instant(2026, 6, 10, 9, 0)
        val tx = scheduledTx(
            id = 20L,
            datetime = scheduledAt,
            status = TransactionStatus.UNRECONCILED,
        )

        val plan = ScheduledExecutionCalculator.computePlan(
            scheduledTransactions = listOf(tx),
            now = instant(2026, 6, 10, 9, 1),
            mode = ScheduledExecutionMode.RESTORE_MISSED,
            timeZone = utc,
        )
        assertEquals(1, plan.dueOccurrences.size)
        assertEquals(TransactionStatus.RESTORED, plan.dueOccurrences.single().status)
        assertTrue(plan.dueOccurrences.single().isRestored)
    }

    @Test
    fun `global cap retains most recent occurrences in chronological order and advances lastRecurrence`() {
        val dailyWire = ScheduledRecurrence(
            frequency = ScheduledFrequency.DAILY,
            startDate = LocalDate(2026, 1, 1),
            startTime = LocalTime(9, 0),
            interval = 1,
            until = ScheduledUntil.INDEFINITELY,
        ).toWireStringOrNull()

        val tx = scheduledTx(
            id = 30L,
            datetime = instant(2026, 1, 1, 9, 0),
            recurrence = dailyWire,
            lastRecurrence = null,
        )

        val plan = ScheduledExecutionCalculator.computePlan(
            scheduledTransactions = listOf(tx),
            now = instant(2026, 1, 10, 10, 0),
            timeZone = utc,
            maxOccurrences = 3,
        )

        assertEquals(
            listOf(
                instant(2026, 1, 8, 9, 0),
                instant(2026, 1, 9, 9, 0),
                instant(2026, 1, 10, 9, 0),
            ),
            plan.dueOccurrences.map { it.occurrenceDatetime },
        )
        assertEquals(
            instant(2026, 1, 10, 9, 0).toEpochMilliseconds(),
            plan.lastRecurrenceUpdates[TransactionId(30L)],
        )
        assertEquals(instant(2026, 1, 11, 9, 0), plan.nextWakeUpInstant)
    }

    @Test
    fun `selects earliest wake-up across multiple schedules and ignores non-scheduled or split children`() {
        val regularIgnored = scheduledTx(
            id = 1L,
            datetime = instant(2026, 6, 10, 7, 0),
            type = TransactionType.REGULAR,
        )
        val splitChildIgnored = scheduledTx(
            id = 2L,
            datetime = instant(2026, 6, 10, 7, 30),
            parentId = TransactionId(99L),
        )
        val laterOneTime = scheduledTx(
            id = 3L,
            datetime = instant(2026, 6, 20, 10, 0),
        )
        val earlierRecurring = scheduledTx(
            id = 4L,
            datetime = instant(2026, 6, 15, 8, 0),
            recurrence = ScheduledRecurrence(
                frequency = ScheduledFrequency.WEEKLY,
                startDate = LocalDate(2026, 6, 15),
                startTime = LocalTime(8, 0),
                weeklyDays = setOf(ScheduledDayOfWeek.MON),
            ).toWireStringOrNull(),
        )

        val plan = ScheduledExecutionCalculator.computePlan(
            scheduledTransactions = listOf(regularIgnored, splitChildIgnored, laterOneTime, earlierRecurring),
            now = instant(2026, 6, 10, 12, 0),
            timeZone = utc,
        )

        assertTrue(plan.dueOccurrences.isEmpty())
        assertEquals(instant(2026, 6, 15, 8, 0), plan.nextWakeUpInstant)
    }

    @Test
    fun `deleteAfterExpired marks expired one-time and finite recurring schedules for deletion`() {
        val scheduledAt = instant(2026, 6, 10, 9, 0)
        val oneTime = scheduledTx(
            id = 40L,
            datetime = scheduledAt,
            deleteAfterExpired = true,
        )

        // Before due: keep schedule intact
        val beforeOneTime = ScheduledExecutionCalculator.computePlan(
            scheduledTransactions = listOf(oneTime),
            now = instant(2026, 6, 10, 8, 59),
            timeZone = utc,
        )
        assertTrue(beforeOneTime.dueOccurrences.isEmpty())
        assertTrue(beforeOneTime.expiredScheduleIdsToDelete.isEmpty())
        assertEquals(scheduledAt, beforeOneTime.nextWakeUpInstant)

        // When due: post occurrence and mark schedule for deletion
        val dueOneTime = ScheduledExecutionCalculator.computePlan(
            scheduledTransactions = listOf(oneTime),
            now = instant(2026, 6, 10, 9, 5),
            timeZone = utc,
        )
        assertEquals(1, dueOneTime.dueOccurrences.size)
        assertEquals(listOf(TransactionId(40L)), dueOneTime.expiredScheduleIdsToDelete)
        assertTrue(dueOneTime.lastRecurrenceUpdates.isEmpty())
        assertNull(dueOneTime.nextWakeUpInstant)

        // Already-executed one-time schedule with deleteAfterExpired is also cleaned up without reposting
        val alreadyRun = oneTime.copy(lastRecurrence = scheduledAt.toEpochMilliseconds())
        val cleanupPlan = ScheduledExecutionCalculator.computePlan(
            scheduledTransactions = listOf(alreadyRun),
            now = instant(2026, 6, 11, 9, 0),
            timeZone = utc,
        )
        assertTrue(cleanupPlan.dueOccurrences.isEmpty())
        assertEquals(listOf(TransactionId(40L)), cleanupPlan.expiredScheduleIdsToDelete)

        // Finite recurring schedule (2 times): kept after 1st occurrence, deleted after 2nd
        val twoTimesWire = ScheduledRecurrence(
            frequency = ScheduledFrequency.DAILY,
            startDate = LocalDate(2026, 6, 1),
            startTime = LocalTime(9, 0),
            interval = 1,
            until = ScheduledUntil.EXACTLY_TIMES,
            exactCount = 2,
        ).toWireStringOrNull()
        val finiteRecurring = scheduledTx(
            id = 41L,
            datetime = instant(2026, 6, 1, 9, 0),
            recurrence = twoTimesWire,
            deleteAfterExpired = true,
        )

        val run1 = ScheduledExecutionCalculator.computePlan(
            scheduledTransactions = listOf(finiteRecurring),
            now = instant(2026, 6, 1, 9, 5),
            timeZone = utc,
        )
        assertEquals(listOf(instant(2026, 6, 1, 9, 0)), run1.dueOccurrences.map { it.occurrenceDatetime })
        assertTrue(run1.expiredScheduleIdsToDelete.isEmpty())
        assertEquals(
            instant(2026, 6, 1, 9, 0).toEpochMilliseconds(),
            run1.lastRecurrenceUpdates[TransactionId(41L)],
        )
        assertEquals(instant(2026, 6, 2, 9, 0), run1.nextWakeUpInstant)

        val run2 = ScheduledExecutionCalculator.computePlan(
            scheduledTransactions = listOf(
                finiteRecurring.copy(lastRecurrence = run1.lastRecurrenceUpdates[TransactionId(41L)]),
            ),
            now = instant(2026, 6, 2, 9, 5),
            timeZone = utc,
        )
        assertEquals(listOf(instant(2026, 6, 2, 9, 0)), run2.dueOccurrences.map { it.occurrenceDatetime })
        assertEquals(listOf(TransactionId(41L)), run2.expiredScheduleIdsToDelete)
        assertTrue(run2.lastRecurrenceUpdates.isEmpty())
        assertNull(run2.nextWakeUpInstant)

        // Indefinite schedule never deletes
        val indefinite = scheduledTx(
            id = 42L,
            datetime = instant(2026, 6, 1, 9, 0),
            recurrence = ScheduledRecurrence(
                frequency = ScheduledFrequency.DAILY,
                startDate = LocalDate(2026, 6, 1),
                startTime = LocalTime(9, 0),
                until = ScheduledUntil.INDEFINITELY,
            ).toWireStringOrNull(),
            deleteAfterExpired = true,
        )
        val indefiniteRun = ScheduledExecutionCalculator.computePlan(
            scheduledTransactions = listOf(indefinite),
            now = instant(2026, 6, 1, 9, 5),
            timeZone = utc,
        )
        assertTrue(indefiniteRun.expiredScheduleIdsToDelete.isEmpty())
        assertEquals(instant(2026, 6, 2, 9, 0), indefiniteRun.nextWakeUpInstant)
    }
}
