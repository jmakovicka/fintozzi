package dev.jmakovicka.fintozzi.ui.entities.impl

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.category.CategoryTreeHelper
import dev.jmakovicka.fintozzi.data.repository.NotificationTemplateRepository
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.PayeeDao
import dev.jmakovicka.fintozzi.db.dao.TagDao
import dev.jmakovicka.fintozzi.db.entities.NotificationTemplateId
import dev.jmakovicka.fintozzi.ui.common.FuzzySearchMatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
internal data class NotificationTemplateListItem(
    val id: NotificationTemplateId,
    val title: String,
    val description: String,
    val pattern: String,
    val isActive: Boolean,
    val isIncome: Boolean,
    val isTransfer: Boolean,
    val matchGroupSummary: Boolean,
    val accountTitle: String? = null,
    val toAccountTitle: String? = null,
    val categoryTitle: String? = null,
    val payeeTitle: String? = null,
    val tagTitle: String? = null,
) {
    val displayTitle: String
        get() = description.ifBlank { title }
}

@Immutable
internal data class NotificationTemplateListUiState(
    val isLoading: Boolean = true,
    val items: List<NotificationTemplateListItem> = emptyList(),
    val allItems: List<NotificationTemplateListItem> = emptyList(),
    val searchQuery: String = "",
)

@HiltViewModel
internal class NotificationTemplateListViewModel @Inject constructor(
    private val templateRepository: NotificationTemplateRepository,
    accountDao: AccountDao,
    categoryDao: CategoryDao,
    payeeDao: PayeeDao,
    tagDao: TagDao,
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")

    private val entityLookups = combine(
        accountDao.observeAll(),
        categoryDao.observeAll(),
        payeeDao.observeAll(),
        tagDao.observeAll(),
    ) { accounts, categories, payees, tags ->
        EntityLookups(
            accountTitles = accounts.associate { it.id to it.title },
            categoryTitles = CategoryTreeHelper.buildDisambiguatedNames(categories),
            payeeTitles = payees.mapNotNull { payee ->
                payee.title?.takeIf(String::isNotBlank)?.let { payee.id to it }
            }.toMap(),
            tagTitles = tags.mapNotNull { tag ->
                tag.title?.takeIf(String::isNotBlank)?.let { tag.id to it }
            }.toMap(),
        )
    }

    val uiState: StateFlow<NotificationTemplateListUiState> = combine(
        templateRepository.observeAll(),
        entityLookups,
        searchQuery,
    ) { templates, lookups, query ->
        val allItems = templates.map { tpl ->
            NotificationTemplateListItem(
                id = tpl.id,
                title = tpl.title,
                description = tpl.description,
                pattern = tpl.template,
                isActive = tpl.isActive,
                isIncome = tpl.isIncome,
                isTransfer = tpl.toAccountId != null,
                matchGroupSummary = tpl.matchGroupSummary,
                accountTitle = tpl.accountId?.let { lookups.accountTitles[it] },
                toAccountTitle = tpl.toAccountId?.let { lookups.accountTitles[it] },
                categoryTitle = tpl.categoryId?.let { lookups.categoryTitles[it] },
                payeeTitle = tpl.payeeId?.let { lookups.payeeTitles[it] },
                tagTitle = tpl.tagId?.let { lookups.tagTitles[it] },
            )
        }
        val filtered = FuzzySearchMatcher.filterAndRank(
            items = allItems,
            query = query,
            primaryText = { it.displayTitle },
            secondaryText = { item ->
                listOfNotNull(
                    item.title,
                    item.pattern,
                    item.accountTitle,
                    item.toAccountTitle,
                    item.categoryTitle,
                    item.payeeTitle,
                    item.tagTitle,
                ).joinToString(" ")
            },
        )
        NotificationTemplateListUiState(
            isLoading = false,
            items = filtered,
            allItems = allItems,
            searchQuery = query,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = NotificationTemplateListUiState(),
    )

    fun onSearchQueryChanged(query: String) {
        searchQuery.value = query
    }

    fun setActive(id: NotificationTemplateId, isActive: Boolean) {
        viewModelScope.launch {
            templateRepository.setActive(id = id, isActive = isActive)
        }
    }

    fun duplicate(id: NotificationTemplateId) {
        viewModelScope.launch {
            templateRepository.duplicate(id)
        }
    }

    fun delete(id: NotificationTemplateId) {
        viewModelScope.launch {
            templateRepository.delete(id)
        }
    }

    fun reorder(orderedIds: List<NotificationTemplateId>) {
        viewModelScope.launch {
            templateRepository.reorder(orderedIds)
        }
    }

    private data class EntityLookups(
        val accountTitles: Map<dev.jmakovicka.fintozzi.db.entities.AccountId, String>,
        val categoryTitles: Map<dev.jmakovicka.fintozzi.db.entities.CategoryId, String>,
        val payeeTitles: Map<dev.jmakovicka.fintozzi.db.entities.PayeeId, String>,
        val tagTitles: Map<dev.jmakovicka.fintozzi.db.entities.TagId, String>,
    )
}
