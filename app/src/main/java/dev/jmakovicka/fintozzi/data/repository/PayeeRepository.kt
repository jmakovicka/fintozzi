package dev.jmakovicka.fintozzi.data.repository

import androidx.room3.immediateTransaction
import androidx.room3.useWriterConnection
import dev.jmakovicka.fintozzi.db.MainDatabase
import dev.jmakovicka.fintozzi.db.dao.PayeeDao
import dev.jmakovicka.fintozzi.db.dao.PayeeWithUsage
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.aliasList
import dev.jmakovicka.fintozzi.db.entities.mergePayeeAliases
import dev.jmakovicka.fintozzi.db.entities.normalizePayeeAliases
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock
import kotlin.time.Instant

data class PayeeMergeResult(
    val mergedPayeeCount: Int,
    val reassignedTransactionCount: Int,
    val reassignedTemplateCount: Int,
)

@Singleton
class PayeeRepository @Inject constructor(
    private val database: MainDatabase,
    private val payeeDao: PayeeDao,
) {
    fun observeAllWithUsage(): Flow<List<PayeeWithUsage>> = payeeDao.observeAllWithUsage()

    suspend fun getPayee(payeeId: PayeeId): Payee? = payeeDao.getById(payeeId)

    suspend fun findByTitleOrAlias(query: String): Payee? {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return null
        return matchPayeeByTitleOrAlias(trimmed, payeeDao.getAll())
    }

    suspend fun findOrCreateByTitleOrAlias(
        name: String,
        now: Instant = Clock.System.now(),
    ): Payee? {
        val normalizedTitle = name.trim().take(MAX_TITLE_LENGTH)
        if (normalizedTitle.isEmpty()) return null
        return database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                findOrCreateByTitleOrAliasInTransaction(normalizedTitle, now = now)
            }
        }
    }

    /** Must be called inside an active write transaction on [database]. */
    internal suspend fun findOrCreateByTitleOrAliasInTransaction(
        name: String,
        now: Instant = Clock.System.now(),
    ): Payee? {
        val normalizedTitle = name.trim().take(MAX_TITLE_LENGTH)
        if (normalizedTitle.isEmpty()) return null
        matchPayeeByTitleOrAlias(normalizedTitle, payeeDao.getAll())?.let { return it }
        val newPayee = Payee(
            title = normalizedTitle,
            isActive = true,
            updateDatetime = now,
        )
        val insertedId = PayeeId(payeeDao.insert(newPayee))
        return newPayee.copy(id = insertedId)
    }

    suspend fun findLastCategoryId(payeeId: PayeeId): CategoryId? =
        payeeDao.findLastCategoryIdForPayee(payeeId)

    suspend fun createPayee(
        title: String,
        isActive: Boolean = true,
        aliases: String? = null,
        now: Instant = Clock.System.now(),
    ): PayeeId {
        val normalizedTitle = title.trim().take(MAX_TITLE_LENGTH)
        require(normalizedTitle.isNotEmpty()) { "Payee title must not be blank" }
        val normalizedAliases = normalizePayeeAliases(aliases)
        return database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                PayeeId(
                    payeeDao.insert(
                        Payee(
                            title = normalizedTitle,
                            aliases = normalizedAliases,
                            isActive = isActive,
                            updateDatetime = now,
                        ),
                    ),
                )
            }
        }
    }

    suspend fun updatePayee(
        payeeId: PayeeId,
        title: String,
        isActive: Boolean,
        aliases: String? = null,
        now: Instant = Clock.System.now(),
    ) {
        val normalizedTitle = title.trim().take(MAX_TITLE_LENGTH)
        require(normalizedTitle.isNotEmpty()) { "Payee title must not be blank" }
        val normalizedAliases = normalizePayeeAliases(aliases)
        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                payeeDao.updateEditableFields(
                    payeeId = payeeId,
                    title = normalizedTitle,
                    aliases = normalizedAliases,
                    isActive = isActive,
                    updateDatetime = now,
                )
            }
        }
    }

    suspend fun setActive(
        payeeId: PayeeId,
        isActive: Boolean,
        now: Instant = Clock.System.now(),
    ) {
        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                payeeDao.setActive(
                    payeeId = payeeId,
                    isActive = isActive,
                    updateDatetime = now,
                )
            }
        }
    }

    /**
     * Deletes the payee and clears `Transaction.payeeId` via Room's `ON DELETE SET NULL` foreign key.
     */
    suspend fun deletePayee(payeeId: PayeeId): Boolean =
        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                payeeDao.deleteById(payeeId) > 0
            }
        }

    /**
     * Deletes all payees that have no associated transactions.
     *
     * @return The number of deleted payees.
     */
    suspend fun deleteOrphanPayees(): Int =
        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                payeeDao.deleteOrphans()
            }
        }

    /**
     * Atomically merges [mergePayeeIds] into [keepPayeeId]:
     * - Combines aliases (and optionally the merged payees' titles) onto [keepPayeeId]
     * - Reassigns `Transaction.payeeId` and `NotificationTemplate.payeeId` from merged payees to [keepPayeeId]
     * - Deletes the merged payees
     */
    suspend fun mergePayees(
        keepPayeeId: PayeeId,
        mergePayeeIds: List<PayeeId>,
        includeMergedTitlesAsAliases: Boolean = true,
        now: Instant = Clock.System.now(),
    ): PayeeMergeResult {
        val distinctSourceIds = mergePayeeIds.distinct().filter { it != keepPayeeId }
        if (distinctSourceIds.isEmpty()) {
            return PayeeMergeResult(0, 0, 0)
        }
        return database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val keepPayee = payeeDao.getById(keepPayeeId)
                    ?: return@immediateTransaction PayeeMergeResult(0, 0, 0)

                val existingById = distinctSourceIds
                    .chunked(SQLITE_BIND_CHUNK_SIZE)
                    .flatMap { chunk -> payeeDao.getByIds(chunk) }
                    .associateBy { it.id }
                val sourcePayees = distinctSourceIds.mapNotNull { existingById[it] }
                if (sourcePayees.isEmpty()) {
                    return@immediateTransaction PayeeMergeResult(0, 0, 0)
                }

                val mergedAliases = mergePayeeAliases(
                    keepPayee = keepPayee,
                    mergedPayees = sourcePayees,
                    includeMergedTitles = includeMergedTitlesAsAliases,
                )
                if (mergedAliases != keepPayee.aliases) {
                    payeeDao.updateAliases(
                        payeeId = keepPayeeId,
                        aliases = mergedAliases,
                        updateDatetime = now,
                    )
                }

                val existingSourceIds = sourcePayees.map { it.id }
                var reassignedTransactions = 0
                var reassignedTemplates = 0
                var deletedPayees = 0
                for (chunk in existingSourceIds.chunked(SQLITE_BIND_CHUNK_SIZE)) {
                    reassignedTransactions += payeeDao.reassignTransactionsPayee(
                        keepPayeeId = keepPayeeId,
                        sourcePayeeIds = chunk,
                    )
                    reassignedTemplates += payeeDao.reassignNotificationTemplatesPayee(
                        keepPayeeId = keepPayeeId,
                        sourcePayeeIds = chunk,
                    )
                    deletedPayees += payeeDao.deleteByIds(chunk)
                }

                PayeeMergeResult(
                    mergedPayeeCount = deletedPayees,
                    reassignedTransactionCount = reassignedTransactions,
                    reassignedTemplateCount = reassignedTemplates,
                )
            }
        }
    }

    companion object {
        const val MAX_TITLE_LENGTH: Int = 100
        private const val SQLITE_BIND_CHUNK_SIZE: Int = 500

        internal fun matchPayeeByTitleOrAlias(query: String, payees: List<Payee>): Payee? {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return null
            val ordered = payees.sortedWith(
                compareByDescending<Payee> { it.isActive }.thenBy { it.id.value },
            )
            // 1. Exact case-insensitive match on payee title
            ordered.firstOrNull { payee ->
                payee.title?.trim()?.equals(trimmed, ignoreCase = true) == true
            }?.let { return it }
            // 2. Exact case-insensitive match on any alias
            return ordered.firstOrNull { payee ->
                payee.aliasList().any { alias -> alias.equals(trimmed, ignoreCase = true) }
            }
        }
    }
}
