package dev.jmakovicka.fintozzi.data.repository

import androidx.room3.immediateTransaction
import androidx.room3.useWriterConnection
import dev.jmakovicka.fintozzi.db.MainDatabase
import dev.jmakovicka.fintozzi.db.dao.TagDao
import dev.jmakovicka.fintozzi.db.dao.TagWithUsage
import dev.jmakovicka.fintozzi.db.entities.Tag
import dev.jmakovicka.fintozzi.db.entities.TagId
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock
import kotlin.time.Instant

@Singleton
class TagRepository @Inject constructor(
    private val database: MainDatabase,
    private val tagDao: TagDao,
) {
    fun observeAllWithUsage(): Flow<List<TagWithUsage>> = tagDao.observeAllWithUsage()

    suspend fun getTag(tagId: TagId): Tag? = tagDao.getById(tagId)

    suspend fun findOrCreateByTitle(
        title: String,
        now: Instant = Clock.System.now(),
    ): Tag? {
        val normalizedTitle = title.trim().take(MAX_TITLE_LENGTH)
        if (normalizedTitle.isEmpty()) return null
        return database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                findOrCreateByTitleInTransaction(normalizedTitle, now = now)
            }
        }
    }

    /** Must be called inside an active write transaction on [database]. */
    internal suspend fun findOrCreateByTitleInTransaction(
        title: String,
        now: Instant = Clock.System.now(),
    ): Tag? {
        val normalizedTitle = title.trim().take(MAX_TITLE_LENGTH)
        if (normalizedTitle.isEmpty()) return null
        val existing = tagDao.getAll()
            .sortedWith(compareByDescending<Tag> { it.isActive }.thenBy { it.id.value })
            .firstOrNull { it.title?.trim()?.equals(normalizedTitle, ignoreCase = true) == true }
        if (existing != null) {
            return existing
        }
        val newTag = Tag(
            title = normalizedTitle,
            isActive = true,
            updateDatetime = now,
        )
        val insertedId = TagId(tagDao.insert(newTag))
        return newTag.copy(id = insertedId)
    }

    suspend fun createTag(
        title: String,
        color: Int? = null,
        isActive: Boolean = true,
        now: Instant = Clock.System.now(),
    ): TagId {
        val normalizedTitle = title.trim().take(MAX_TITLE_LENGTH)
        require(normalizedTitle.isNotEmpty()) { "Tag title must not be blank" }
        return database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                TagId(
                    tagDao.insert(
                        Tag(
                            title = normalizedTitle,
                            color = color,
                            isActive = isActive,
                            updateDatetime = now,
                        ),
                    ),
                )
            }
        }
    }

    suspend fun updateTag(
        tagId: TagId,
        title: String,
        color: Int?,
        isActive: Boolean,
        now: Instant = Clock.System.now(),
    ) {
        val normalizedTitle = title.trim().take(MAX_TITLE_LENGTH)
        require(normalizedTitle.isNotEmpty()) { "Tag title must not be blank" }
        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                tagDao.updateEditableFields(
                    tagId = tagId,
                    title = normalizedTitle,
                    color = color,
                    isActive = isActive,
                    updateDatetime = now,
                )
            }
        }
    }

    suspend fun setActive(
        tagId: TagId,
        isActive: Boolean,
        now: Instant = Clock.System.now(),
    ) {
        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                tagDao.setActive(
                    tagId = tagId,
                    isActive = isActive,
                    updateDatetime = now,
                )
            }
        }
    }

    /**
     * Deletes the tag; Room foreign keys remove `TransactionTag` and `BudgetTag` links
     * (`ON DELETE CASCADE`).
     */
    suspend fun deleteTag(tagId: TagId): Boolean =
        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                tagDao.deleteById(tagId) > 0
            }
        }

    companion object {
        const val MAX_TITLE_LENGTH: Int = 100
    }
}
