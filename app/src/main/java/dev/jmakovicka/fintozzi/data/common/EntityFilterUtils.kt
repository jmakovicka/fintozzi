package dev.jmakovicka.fintozzi.data.common

import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Tag
import dev.jmakovicka.fintozzi.db.entities.TagId

object EntityFilterUtils {

    val ACCOUNT_COMPARATOR: Comparator<Account> =
        compareByDescending<Account> { it.isActive }
            .thenByDescending { it.sortOrder }
            .thenBy { it.title.lowercase() }

    val TAG_COMPARATOR: Comparator<Tag> =
        compareBy<Tag> { it.title.orEmpty().lowercase() }
            .thenBy { it.id.value }

    fun filterVisibleAccounts(
        allAccounts: List<Account>,
        pinnedIds: Set<AccountId> = emptySet(),
    ): List<Account> = allAccounts.filter { it.isActive || it.id in pinnedIds }

    fun filterVisibleTags(
        allTags: List<Tag>,
        pinnedIds: Set<TagId> = emptySet(),
    ): List<Tag> = allTags.filter { it.isActive || it.id in pinnedIds }
}
