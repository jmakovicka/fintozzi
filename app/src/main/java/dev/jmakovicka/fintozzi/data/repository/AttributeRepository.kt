package dev.jmakovicka.fintozzi.data.repository

import androidx.room3.immediateTransaction
import androidx.room3.useWriterConnection
import dev.jmakovicka.fintozzi.data.attribute.AttributeEditableFields
import dev.jmakovicka.fintozzi.db.MainDatabase
import dev.jmakovicka.fintozzi.db.dao.AttributeDao
import dev.jmakovicka.fintozzi.db.dao.AttributeWithUsage
import dev.jmakovicka.fintozzi.db.entities.Attribute
import dev.jmakovicka.fintozzi.db.entities.AttributeId
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock
import kotlin.time.Instant

@Singleton
class AttributeRepository @Inject constructor(
    private val database: MainDatabase,
    private val attributeDao: AttributeDao,
) {
    fun observeAllWithUsage(): Flow<List<AttributeWithUsage>> = attributeDao.observeAllWithUsage()

    fun observeAllOrdered(): Flow<List<Attribute>> = attributeDao.observeAllOrdered()

    suspend fun getAttribute(attributeId: AttributeId): Attribute? = attributeDao.getById(attributeId)

    suspend fun createAttribute(
        fields: AttributeEditableFields,
        now: Instant = Clock.System.now(),
    ): AttributeId {
        val normalized = fields.normalized()
        return database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                AttributeId(
                    attributeDao.insert(
                        Attribute(
                            type = normalized.type,
                            title = normalized.title,
                            listValues = normalized.listValues,
                            defaultValue = normalized.defaultValue,
                            updateDatetime = now,
                        ),
                    ),
                )
            }
        }
    }

    suspend fun updateAttribute(
        attributeId: AttributeId,
        fields: AttributeEditableFields,
        now: Instant = Clock.System.now(),
    ) {
        val normalized = fields.normalized()
        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                attributeDao.updateEditableFields(
                    attributeId = attributeId,
                    title = normalized.title,
                    type = normalized.type,
                    listValues = normalized.listValues,
                    defaultValue = normalized.defaultValue,
                    updateDatetime = now,
                )
            }
        }
    }

    /**
     * Deletes the attribute and cascades removal from `CategoryAttribute` and
     * `TransactionAttribute` via Room foreign-key constraints.
     */
    suspend fun deleteAttribute(attributeId: AttributeId): Boolean =
        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                attributeDao.deleteById(attributeId) > 0
            }
        }
}
