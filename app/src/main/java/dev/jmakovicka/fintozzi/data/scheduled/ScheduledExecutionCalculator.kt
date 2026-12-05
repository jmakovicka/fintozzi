package dev.jmakovicka.fintozzi.data.scheduled

import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import kotlinx.datetime.TimeZone
import kotlin.time.Instant

/**
 * Execution context controlling how due scheduled occurrences are stamped.
 */
enum class ScheduledExecutionMode {
    /**
     * Standard scheduled worker / app startup check:
     * - A single timely occurrence (overdue <= [ScheduledExecutionCalculator.NORMAL_EXECUTION_GRACE_MILLIS])
     *   keeps the scheduled transaction's own [TransactionStatus] and triggers a normal notification.
     * - Multiple missed occurrences for a schedule or occurrences overdue past the grace window are
     *   stamped [TransactionStatus.RESTORED] so the user can review them together.
     */
    NORMAL,

    /**
     * Post-restore catch-up (after restoring a `.backup` file):
     * - All caught-up missed occurrences are stamped [TransactionStatus.RESTORED] and grouped into
     *   a single summary notification, matching Financisto's `restoreMissedSchedules()`.
     */
    RESTORE_MISSED,
}

data class DueScheduledOccurrence(
    val scheduledTransactionId: TransactionId,
    val occurrenceDatetime: Instant,
    val status: TransactionStatus,
    val isRestored: Boolean,
    val notifyEnabled: Boolean,
)

data class ScheduledExecutionPlan(
    val dueOccurrences: List<DueScheduledOccurrence>,
    val lastRecurrenceUpdates: Map<TransactionId, Long>,
    val expiredScheduleIdsToDelete: List<TransactionId> = emptyList(),
    val nextWakeUpInstant: Instant?,
)

/**
 * Pure-Kotlin planner that evaluates all [TransactionType.SCHEDULED] parent transactions against
 * [now], computing:
 * 1. Every due occurrence to materialize into a [TransactionType.REGULAR] transaction (capped at
 *    [MAX_DUE_OCCURRENCES_PER_RUN], retaining the most recent occurrences just like Financisto),
 * 2. The updated `lastRecurrence` epoch-ms per executed schedule so re-runs are strictly idempotent,
 * 3. The earliest upcoming execution [Instant] across all active schedules for WorkManager delay
 *    scheduling (or `null` if no future scheduled occurrences remain).
 */
object ScheduledExecutionCalculator {

    const val MAX_DUE_OCCURRENCES_PER_RUN = 1_000
    const val NORMAL_EXECUTION_GRACE_MILLIS = 24L * 60L * 60L * 1_000L

    private const val MAX_COLLECT_PER_SCHEDULE = 5_000

    fun computePlan(
        scheduledTransactions: List<Transaction>,
        now: Instant,
        mode: ScheduledExecutionMode = ScheduledExecutionMode.NORMAL,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
        maxOccurrences: Int = MAX_DUE_OCCURRENCES_PER_RUN,
    ): ScheduledExecutionPlan {
        if (scheduledTransactions.isEmpty()) {
            return ScheduledExecutionPlan(
                dueOccurrences = emptyList(),
                lastRecurrenceUpdates = emptyMap(),
                nextWakeUpInstant = null,
            )
        }

        val collectedDue = ArrayList<DueScheduledOccurrence>()
        val lastRecurrenceUpdates = LinkedHashMap<TransactionId, Long>()
        val expiredScheduleIdsToDelete = ArrayList<TransactionId>()
        var earliestNextWakeUp: Instant? = null

        fun recordNextWakeUp(candidate: Instant?) {
            if (candidate == null) return
            val current = earliestNextWakeUp
            if (current == null || candidate < current) {
                earliestNextWakeUp = candidate
            }
        }

        val effectiveCap = maxOccurrences.coerceAtLeast(1)

        for (tx in scheduledTransactions) {
            if (tx.type != TransactionType.SCHEDULED || tx.parentId != null) continue
            val notifyEnabled = ScheduledNotificationOptions.isEnabled(tx.notificationOptions)
            val parsed = ScheduledRecurrence.parse(tx.recurrence)

            if (parsed == null || !parsed.isRecurring) {
                // One-time scheduled transaction
                val txMillis = tx.datetime.toEpochMilliseconds()
                if (txMillis <= 0L) continue
                val alreadyExecuted = tx.lastRecurrence != null && tx.lastRecurrence >= txMillis
                if (alreadyExecuted) {
                    if (tx.deleteAfterExpired) {
                        expiredScheduleIdsToDelete.add(tx.id)
                    }
                    continue
                }

                if (tx.datetime <= now) {
                    val overdueMillis = (now.toEpochMilliseconds() - txMillis).coerceAtLeast(0L)
                    val isRestored = mode == ScheduledExecutionMode.RESTORE_MISSED ||
                        overdueMillis > NORMAL_EXECUTION_GRACE_MILLIS
                    collectedDue.add(
                        DueScheduledOccurrence(
                            scheduledTransactionId = tx.id,
                            occurrenceDatetime = tx.datetime,
                            status = if (isRestored) TransactionStatus.RESTORED else tx.status,
                            isRestored = isRestored,
                            notifyEnabled = notifyEnabled,
                        ),
                    )
                    if (tx.deleteAfterExpired) {
                        expiredScheduleIdsToDelete.add(tx.id)
                    } else {
                        lastRecurrenceUpdates[tx.id] = txMillis.coerceAtLeast(1L)
                    }
                } else {
                    recordNextWakeUp(tx.datetime)
                }
            } else {
                // Recurring scheduled transaction
                val lowerBound = if (tx.lastRecurrence != null) {
                    Instant.fromEpochMilliseconds(tx.lastRecurrence + 1L)
                } else {
                    parsed.startInstant(timeZone)
                }

                if (lowerBound <= now) {
                    val collectLimit = maxOf(effectiveCap + 1, MAX_COLLECT_PER_SCHEDULE)
                    val dueDates = parsed.generateOccurrencesInRange(
                        startInclusive = lowerBound,
                        endInclusive = now,
                        maxCount = collectLimit,
                        timeZone = timeZone,
                    )
                    if (dueDates.isNotEmpty()) {
                        val hitPerScheduleCap = dueDates.size >= collectLimit
                        val datesToPost = if (dueDates.size > effectiveCap) {
                            dueDates.takeLast(effectiveCap)
                        } else {
                            dueDates
                        }
                        val lastDueMillis = dueDates.last().toEpochMilliseconds()
                        val updatedLastRecurrence = if (hitPerScheduleCap) {
                            maxOf(lastDueMillis, now.toEpochMilliseconds()).coerceAtLeast(1L)
                        } else {
                            lastDueMillis.coerceAtLeast(1L)
                        }

                        val treatAsRestoredBatch = mode == ScheduledExecutionMode.RESTORE_MISSED ||
                            dueDates.size > 1
                        for (occurrence in datesToPost) {
                            val overdueMillis = (now.toEpochMilliseconds() - occurrence.toEpochMilliseconds())
                                .coerceAtLeast(0L)
                            val isRestored = treatAsRestoredBatch ||
                                overdueMillis > NORMAL_EXECUTION_GRACE_MILLIS
                            collectedDue.add(
                                DueScheduledOccurrence(
                                    scheduledTransactionId = tx.id,
                                    occurrenceDatetime = occurrence,
                                    status = if (isRestored) TransactionStatus.RESTORED else tx.status,
                                    isRestored = isRestored,
                                    notifyEnabled = notifyEnabled,
                                ),
                            )
                        }

                        val afterLast = Instant.fromEpochMilliseconds(updatedLastRecurrence + 1L)
                        val nextOccurrence = parsed.nextOccurrence(
                            afterInclusive = afterLast,
                            timeZone = timeZone,
                        )
                        if (nextOccurrence == null && tx.deleteAfterExpired) {
                            expiredScheduleIdsToDelete.add(tx.id)
                        } else {
                            lastRecurrenceUpdates[tx.id] = updatedLastRecurrence
                            recordNextWakeUp(nextOccurrence)
                        }
                    } else {
                        val afterNow = Instant.fromEpochMilliseconds(now.toEpochMilliseconds() + 1L)
                        val nextLowerBound = if (lowerBound > afterNow) lowerBound else afterNow
                        val nextOccurrence = parsed.nextOccurrence(
                            afterInclusive = nextLowerBound,
                            timeZone = timeZone,
                        )
                        if (nextOccurrence == null && tx.deleteAfterExpired) {
                            expiredScheduleIdsToDelete.add(tx.id)
                        } else {
                            recordNextWakeUp(nextOccurrence)
                        }
                    }
                } else {
                    val nextOccurrence = parsed.nextOccurrence(
                        afterInclusive = lowerBound,
                        timeZone = timeZone,
                    )
                    if (nextOccurrence == null && tx.deleteAfterExpired) {
                        expiredScheduleIdsToDelete.add(tx.id)
                    } else {
                        recordNextWakeUp(nextOccurrence)
                    }
                }
            }
        }

        val cappedDue = if (collectedDue.size > effectiveCap) {
            collectedDue
                .sortedWith(
                    compareByDescending<DueScheduledOccurrence> { it.occurrenceDatetime }
                        .thenByDescending { it.scheduledTransactionId.value },
                )
                .take(effectiveCap)
        } else {
            collectedDue
        }

        val orderedDue = cappedDue.sortedWith(
            compareBy<DueScheduledOccurrence> { it.occurrenceDatetime }
                .thenBy { it.scheduledTransactionId.value },
        )

        return ScheduledExecutionPlan(
            dueOccurrences = orderedDue,
            lastRecurrenceUpdates = lastRecurrenceUpdates,
            expiredScheduleIdsToDelete = expiredScheduleIdsToDelete,
            nextWakeUpInstant = earliestNextWakeUp,
        )
    }
}
