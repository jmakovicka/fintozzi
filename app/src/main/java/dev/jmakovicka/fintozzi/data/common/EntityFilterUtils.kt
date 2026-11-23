package dev.jmakovicka.fintozzi.data.common

import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Project
import dev.jmakovicka.fintozzi.db.entities.ProjectId

object EntityFilterUtils {

    val ACCOUNT_COMPARATOR: Comparator<Account> =
        compareByDescending<Account> { it.isActive }
            .thenByDescending { it.sortOrder }
            .thenBy { it.title.lowercase() }

    val PROJECT_COMPARATOR: Comparator<Project> =
        compareBy<Project> { it.sortOrder }
            .thenBy { it.title.orEmpty().lowercase() }

    fun filterVisibleAccounts(
        allAccounts: List<Account>,
        pinnedIds: Set<AccountId> = emptySet(),
    ): List<Account> = allAccounts.filter { it.isActive || it.id in pinnedIds }

    /**
     * Keeps all active categories, all [pinnedIds], and every ancestor of any kept category so
     * hierarchical category pickers never render orphaned children. Preserves the input order.
     */
    fun filterVisibleCategories(
        allCategories: List<Category>,
        pinnedIds: Set<CategoryId> = emptySet(),
    ): List<Category> {
        val byId = allCategories.associateBy { it.id }
        val keptIds = HashSet<CategoryId>()
        for (category in allCategories) {
            if (category.isActive || category.id in pinnedIds) {
                var current: Category? = category
                while (current != null && keptIds.add(current.id)) {
                    current = current.parentId?.let { byId[it] }
                }
            }
        }
        return allCategories.filter { it.id in keptIds }
    }

    fun filterVisibleProjects(
        allProjects: List<Project>,
        pinnedIds: Set<ProjectId> = emptySet(),
    ): List<Project> = allProjects.filter { it.isActive || it.id in pinnedIds }
}
