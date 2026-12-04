package dev.jmakovicka.fintozzi.data.repository

import androidx.room3.immediateTransaction
import androidx.room3.useWriterConnection
import dev.jmakovicka.fintozzi.db.MainDatabase
import dev.jmakovicka.fintozzi.db.dao.NotificationTemplateDao
import dev.jmakovicka.fintozzi.db.entities.NotificationTemplate
import dev.jmakovicka.fintozzi.db.entities.NotificationTemplateId
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock
import kotlin.time.Instant

@Singleton
class NotificationTemplateRepository @Inject constructor(
    private val database: MainDatabase,
    private val notificationTemplateDao: NotificationTemplateDao,
) {
    fun observeAll(): Flow<List<NotificationTemplate>> = notificationTemplateDao.observeAll()

    suspend fun getAll(): List<NotificationTemplate> = notificationTemplateDao.getAll()

    suspend fun getById(id: NotificationTemplateId): NotificationTemplate? =
        notificationTemplateDao.getById(id)

    suspend fun findActiveMatching(
        packageName: String,
        title: String,
    ): List<NotificationTemplate> = notificationTemplateDao.findActiveMatching(
        packageName = packageName,
        title = title,
    )

    suspend fun save(
        template: NotificationTemplate,
        now: Instant = Clock.System.now(),
    ): NotificationTemplateId {
        val normalizedTitle = template.title.trim()
        val normalizedPattern = template.template.trim()
        require(normalizedTitle.isNotEmpty()) { "Notification template sender/package must not be blank" }
        require(normalizedPattern.isNotEmpty()) { "Notification template pattern must not be blank" }

        val normalized = template.copy(
            title = normalizedTitle,
            description = template.description.trim(),
            template = normalizedPattern,
            note = template.note?.trim()?.takeIf(String::isNotEmpty),
            updateDatetime = now,
        )

        return database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                if (normalized.id.value > 0L) {
                    notificationTemplateDao.update(normalized)
                    normalized.id
                } else {
                    val nextSortOrder = (notificationTemplateDao.getMaxSortOrder() ?: -1) + 1
                    NotificationTemplateId(
                        notificationTemplateDao.insert(normalized.copy(sortOrder = nextSortOrder)),
                    )
                }
            }
        }
    }

    suspend fun duplicate(
        id: NotificationTemplateId,
        now: Instant = Clock.System.now(),
    ): NotificationTemplateId? = database.useWriterConnection { transactor ->
        transactor.immediateTransaction {
            val existing = notificationTemplateDao.getById(id) ?: return@immediateTransaction null
            val nextSortOrder = (notificationTemplateDao.getMaxSortOrder() ?: -1) + 1
            NotificationTemplateId(
                notificationTemplateDao.insert(
                    existing.copy(
                        id = NotificationTemplateId(0),
                        sortOrder = nextSortOrder,
                        updateDatetime = now,
                    ),
                ),
            )
        }
    }

    suspend fun setActive(
        id: NotificationTemplateId,
        isActive: Boolean,
        now: Instant = Clock.System.now(),
    ) {
        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                notificationTemplateDao.setActive(
                    id = id,
                    isActive = isActive,
                    updateDatetime = now,
                )
            }
        }
    }

    suspend fun reorder(orderedIds: List<NotificationTemplateId>) {
        if (orderedIds.isEmpty()) return
        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                orderedIds.forEachIndexed { index, id ->
                    notificationTemplateDao.updateSortOrder(id = id, sortOrder = index)
                }
            }
        }
    }

    suspend fun delete(id: NotificationTemplateId): Boolean =
        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                notificationTemplateDao.deleteById(id) > 0
            }
        }
}
