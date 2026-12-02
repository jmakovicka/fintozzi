package dev.jmakovicka.fintozzi.data.repository

import androidx.room3.immediateTransaction
import androidx.room3.useWriterConnection
import dev.jmakovicka.fintozzi.data.category.CategoryEditableFields
import dev.jmakovicka.fintozzi.data.category.CategoryTreeHelper
import dev.jmakovicka.fintozzi.db.MainDatabase
import dev.jmakovicka.fintozzi.db.dao.CategoryAttributeDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.getRecentlyUsedCategoryIds
import dev.jmakovicka.fintozzi.db.dao.observeRecentlyUsedCategoryIds
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.AttributeId
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryAttribute
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock
import kotlin.time.Instant

@Singleton
class CategoryRepository @Inject constructor(
    private val database: MainDatabase,
    private val categoryDao: CategoryDao,
    private val categoryAttributeDao: CategoryAttributeDao,
) {
    fun observeAll(): Flow<List<Category>> = categoryDao.observeAll()

    fun observeCategoryAttributes(): Flow<List<CategoryAttribute>> =
        categoryAttributeDao.observeAll()

    suspend fun getAll(): List<Category> = categoryDao.getAll()

    suspend fun getCategory(categoryId: CategoryId): Category? = categoryDao.getById(categoryId)

    suspend fun getDirectAttributeIds(categoryId: CategoryId): List<AttributeId> =
        categoryAttributeDao.getAttributeIdsForCategory(categoryId)

    suspend fun getRecentlyUsedCategoryIds(
        accountId: AccountId? = null,
        now: Instant = Clock.System.now(),
        recentTransactionLimit: Int = CategoryDao.RECENT_TRANSACTIONS_WINDOW_LIMIT,
        limit: Int = CategoryDao.DEFAULT_RECENT_CATEGORIES_LIMIT,
    ): List<CategoryId> = categoryDao.getRecentlyUsedCategoryIds(
        accountId = accountId,
        now = now,
        recentTransactionLimit = recentTransactionLimit,
        limit = limit,
    )

    fun observeRecentlyUsedCategoryIds(
        accountId: AccountId? = null,
        now: Instant = Clock.System.now(),
        recentTransactionLimit: Int = CategoryDao.RECENT_TRANSACTIONS_WINDOW_LIMIT,
        limit: Int = CategoryDao.DEFAULT_RECENT_CATEGORIES_LIMIT,
    ): Flow<List<CategoryId>> = categoryDao.observeRecentlyUsedCategoryIds(
        accountId = accountId,
        now = now,
        recentTransactionLimit = recentTransactionLimit,
        limit = limit,
    )

    suspend fun createCategory(
        fields: CategoryEditableFields,
        now: Instant = Clock.System.now(),
    ): CategoryId {
        val normalized = fields.normalized()
        return database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val parent = normalized.parentId?.let { categoryDao.getById(it) }
                val effectiveParentId = parent?.id
                val effectiveType = parent?.type ?: normalized.type
                val sortOrder = categoryDao.nextSortOrder(effectiveParentId)

                val newId = CategoryId(
                    categoryDao.insert(
                        Category(
                            title = normalized.title,
                            parentId = effectiveParentId,
                            sortOrder = sortOrder,
                            type = effectiveType,
                            updateDatetime = now,
                        ),
                    ),
                )
                if (normalized.attributeIds.isNotEmpty()) {
                    categoryAttributeDao.insertAll(
                        normalized.attributeIds.map { attributeId ->
                            CategoryAttribute(categoryId = newId, attributeId = attributeId)
                        },
                    )
                }
                newId
            }
        }
    }

    suspend fun updateCategory(
        categoryId: CategoryId,
        fields: CategoryEditableFields,
        now: Instant = Clock.System.now(),
    ) {
        val normalized = fields.normalized()
        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val all = categoryDao.getAll()
                val existing = all.firstOrNull { it.id == categoryId } ?: return@immediateTransaction
                val subtreeIds = CategoryTreeHelper.collectSubtreeIds(categoryId, all)
                val subtreeSet = subtreeIds.toSet()

                val requestedParent = normalized.parentId
                    ?.takeIf { it !in subtreeSet }
                    ?.let { parentId -> all.firstOrNull { it.id == parentId } }

                val effectiveParentId = requestedParent?.id
                val effectiveType = requestedParent?.type ?: normalized.type
                val newSortOrder = if (effectiveParentId != existing.parentId) {
                    categoryDao.nextSortOrder(effectiveParentId)
                } else {
                    existing.sortOrder
                }

                categoryDao.updateEditableFields(
                    categoryId = categoryId,
                    title = normalized.title,
                    parentId = effectiveParentId,
                    type = effectiveType,
                    sortOrder = newSortOrder,
                    updateDatetime = now,
                )

                val descendantIds = subtreeIds.filter { it != categoryId }
                if (descendantIds.isNotEmpty() && effectiveType != existing.type) {
                    descendantIds.chunked(SQLITE_BIND_CHUNK_SIZE).forEach { chunk ->
                        categoryDao.updateTypeForIds(
                            categoryIds = chunk,
                            type = effectiveType,
                            updateDatetime = now,
                        )
                    }
                }

                categoryAttributeDao.deleteForCategory(categoryId)
                if (normalized.attributeIds.isNotEmpty()) {
                    categoryAttributeDao.insertAll(
                        normalized.attributeIds.map { attributeId ->
                            CategoryAttribute(categoryId = categoryId, attributeId = attributeId)
                        },
                    )
                }
                Unit
            }
        }
    }

    /**
     * Deletes [categoryId] and all of its subcategories. Referential integrity for transactions,
     * accounts, payees (`SET NULL`), budgets, and category attributes (`CASCADE`) is enforced
     * automatically by SQLite foreign keys.
     */
    suspend fun deleteCategory(categoryId: CategoryId): Int =
        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val all = categoryDao.getAll()
                if (all.none { it.id == categoryId }) return@immediateTransaction 0
                val idsToDelete = CategoryTreeHelper.collectSubtreeIds(categoryId, all)
                idsToDelete.chunked(SQLITE_BIND_CHUNK_SIZE).sumOf { chunk ->
                    categoryDao.deleteByIds(chunk)
                }
            }
        }

    suspend fun reorderSiblings(
        parentId: CategoryId?,
        orderedCategoryIds: List<CategoryId>,
        now: Instant = Clock.System.now(),
    ): Boolean = database.useWriterConnection { transactor ->
        transactor.immediateTransaction {
            val all = categoryDao.getAll()
            val childrenByParent = CategoryTreeHelper.groupChildrenByParent(all)
            val siblings = childrenByParent[parentId].orEmpty()
            if (siblings.size < 2) return@immediateTransaction false

            val currentOrder = siblings.map { it.id }
            val siblingIdSet = currentOrder.toSet()
            val requested = orderedCategoryIds.distinct().filter { it in siblingIdSet }
            val requestedSet = requested.toSet()
            val remaining = currentOrder.filterNot { it in requestedSet }
            val finalOrder = requested + remaining
            if (finalOrder == currentOrder) return@immediateTransaction false

            finalOrder.forEachIndexed { index, id ->
                categoryDao.updateSortOrder(categoryId = id, sortOrder = index, updateDatetime = now)
            }
            true
        }
    }

    suspend fun sortChildrenByTitle(
        parentId: CategoryId?,
        now: Instant = Clock.System.now(),
    ) {
        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val all = categoryDao.getAll()
                val childrenByParent = CategoryTreeHelper.groupChildrenByParent(all)
                val siblings = childrenByParent[parentId].orEmpty()
                if (siblings.size < 2) return@immediateTransaction

                val sortedIds = CategoryTreeHelper.sortSiblingsByTitle(siblings)
                sortedIds.forEachIndexed { index, id ->
                    categoryDao.updateSortOrder(categoryId = id, sortOrder = index, updateDatetime = now)
                }
            }
        }
    }

    suspend fun sortAllByTitle(
        now: Instant = Clock.System.now(),
    ) {
        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val all = categoryDao.getAll()
                val updates = CategoryTreeHelper.sortAllByTitle(all)
                for ((id, sortOrder) in updates) {
                    categoryDao.updateSortOrder(categoryId = id, sortOrder = sortOrder, updateDatetime = now)
                }
            }
        }
    }

    private companion object {
        const val SQLITE_BIND_CHUNK_SIZE = 500
    }
}
