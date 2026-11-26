package dev.jmakovicka.fintozzi.data.repository

import androidx.room3.immediateTransaction
import androidx.room3.useWriterConnection
import dev.jmakovicka.fintozzi.db.MainDatabase
import dev.jmakovicka.fintozzi.db.dao.PayeeDao
import dev.jmakovicka.fintozzi.db.dao.PayeeWithUsage
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock
import kotlin.time.Instant

@Singleton
class PayeeRepository @Inject constructor(
    private val database: MainDatabase,
    private val payeeDao: PayeeDao,
) {
    fun observeAllWithUsage(): Flow<List<PayeeWithUsage>> = payeeDao.observeAllWithUsage()

    suspend fun getPayee(payeeId: PayeeId): Payee? = payeeDao.getById(payeeId)

    suspend fun createPayee(
        title: String,
        isActive: Boolean = true,
        now: Instant = Clock.System.now(),
    ): PayeeId {
        val normalizedTitle = title.trim().take(MAX_TITLE_LENGTH)
        require(normalizedTitle.isNotEmpty()) { "Payee title must not be blank" }
        return database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                PayeeId(
                    payeeDao.insert(
                        Payee(
                            title = normalizedTitle,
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
        now: Instant = Clock.System.now(),
    ) {
        val normalizedTitle = title.trim().take(MAX_TITLE_LENGTH)
        require(normalizedTitle.isNotEmpty()) { "Payee title must not be blank" }
        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                payeeDao.updateEditableFields(
                    payeeId = payeeId,
                    title = normalizedTitle,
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

    companion object {
        const val MAX_TITLE_LENGTH: Int = 100
    }
}
