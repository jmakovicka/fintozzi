package dev.jmakovicka.fintozzi.data.planner

import dev.jmakovicka.fintozzi.data.scheduled.ScheduledRecurrence
import dev.jmakovicka.fintozzi.db.views.BlotterEntry
import kotlinx.datetime.TimeZone
import kotlin.time.Instant

enum class PlannedItemSource {
    REGULAR,
    SCHEDULED,
}

data class PlannedTransaction(
    val entry: BlotterEntry,
    val plannedDatetime: Instant,
    val source: PlannedItemSource,
    val occurrenceIndex: Int = 0,
) {
    /**
     * Returns a copy of [entry] stamped with [plannedDatetime] for exchange-rate date lookup
     * during totals computation.
     */
    fun toProjectedBlotterEntry(): BlotterEntry =
        if (entry.transaction.datetime == plannedDatetime) {
            entry
        } else {
            entry.copy(transaction = entry.transaction.copy(datetime = plannedDatetime))
        }
}

/**
 * Pure-Kotlin future cashflow projector matching Financisto's `FuturePlanner` / `AbstractPlanner`.
 *
 * Combines future-dated regular transactions inside `[windowStart, windowEnd]` with projected
 * occurrences of scheduled transactions (one-time and recurring) inside `[max(windowStart, now), windowEnd]`,
 * sorted chronologically ascending.
 */
object PlannerCalculator {

    fun buildPlannedTransactions(
        regularTransactions: List<BlotterEntry>,
        scheduledTransactions: List<BlotterEntry>,
        windowStart: Instant,
        windowEnd: Instant,
        now: Instant,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
    ): List<PlannedTransaction> {
        if (windowEnd < windowStart) return emptyList()

        val result = ArrayList<PlannedTransaction>(regularTransactions.size + scheduledTransactions.size)

        for (entry in regularTransactions) {
            val dt = entry.transaction.datetime
            if (dt >= windowStart && dt <= windowEnd) {
                result.add(
                    PlannedTransaction(
                        entry = entry,
                        plannedDatetime = dt,
                        source = PlannedItemSource.REGULAR,
                        occurrenceIndex = 0,
                    ),
                )
            }
        }

        val scheduleLowerBound = if (windowStart < now) now else windowStart
        if (scheduleLowerBound <= windowEnd) {
            for (entry in scheduledTransactions) {
                val tx = entry.transaction
                val parsed = ScheduledRecurrence.parse(tx.recurrence)
                if (parsed == null || !parsed.isRecurring) {
                    // One-time scheduled transaction: include only if not yet executed and in range.
                    val alreadyExecuted = tx.lastRecurrence != null &&
                        tx.lastRecurrence >= tx.datetime.toEpochMilliseconds()
                    if (!alreadyExecuted && tx.datetime >= scheduleLowerBound && tx.datetime <= windowEnd) {
                        result.add(
                            PlannedTransaction(
                                entry = entry,
                                plannedDatetime = tx.datetime,
                                source = PlannedItemSource.SCHEDULED,
                                occurrenceIndex = 0,
                            ),
                        )
                    }
                } else {
                    val effectiveStart = if (tx.lastRecurrence != null) {
                        val afterLast = Instant.fromEpochMilliseconds(tx.lastRecurrence + 1L)
                        if (afterLast > scheduleLowerBound) afterLast else scheduleLowerBound
                    } else {
                        scheduleLowerBound
                    }
                    if (effectiveStart <= windowEnd) {
                        val dates = parsed.generateOccurrencesInRange(
                            startInclusive = effectiveStart,
                            endInclusive = windowEnd,
                            timeZone = timeZone,
                        )
                        dates.forEachIndexed { idx, date ->
                            result.add(
                                PlannedTransaction(
                                    entry = entry,
                                    plannedDatetime = date,
                                    source = PlannedItemSource.SCHEDULED,
                                    occurrenceIndex = idx,
                                ),
                            )
                        }
                    }
                }
            }
        }

        result.sortWith(
            compareBy<PlannedTransaction> { it.plannedDatetime }
                .thenBy { it.entry.transaction.id.value }
                .thenBy { it.occurrenceIndex },
        )
        return result
    }
}
