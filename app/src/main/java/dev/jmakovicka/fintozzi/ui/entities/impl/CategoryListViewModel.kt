package dev.jmakovicka.fintozzi.ui.entities.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.category.CategoryHierarchyNode
import dev.jmakovicka.fintozzi.data.category.CategoryTreeHelper
import dev.jmakovicka.fintozzi.data.repository.AttributeRepository
import dev.jmakovicka.fintozzi.data.repository.CategoryRepository
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

internal data class CategoryListUiState(
    val isLoading: Boolean = true,
    val allCategories: List<Category> = emptyList(),
    val visibleNodes: List<CategoryHierarchyNode> = emptyList(),
    val hasExpandableCategories: Boolean = false,
    val areAllExpanded: Boolean = false,
    val canReorder: Boolean = false,
)

@HiltViewModel
internal class CategoryListViewModel @Inject constructor(
    private val categoryRepository: CategoryRepository,
    attributeRepository: AttributeRepository,
) : ViewModel() {

    private val expandedIdsFlow = MutableStateFlow<Set<CategoryId>>(emptySet())

    val uiState: StateFlow<CategoryListUiState> = combine(
        categoryRepository.observeAll(),
        categoryRepository.observeCategoryAttributes(),
        attributeRepository.observeAllOrdered(),
        expandedIdsFlow,
    ) { categories, categoryAttributes, attributes, expandedIds ->
        val attrTitleById = attributes
            .filter { it.isActive }
            .associate { attr -> attr.id to attr.title.orEmpty().trim() }

        val attrNamesByCategory: Map<CategoryId, List<String>> = categoryAttributes
            .groupBy { it.categoryId }
            .mapValues { (_, links) ->
                links.mapNotNull { link ->
                    attrTitleById[link.attributeId]?.takeIf(String::isNotEmpty)
                }.sortedBy { it.lowercase() }
            }

        val expandableIds = CategoryTreeHelper.expandableCategoryIds(categories)
        val effectiveExpanded = expandedIds.intersect(expandableIds)
        val visibleNodes = CategoryTreeHelper.buildVisibleHierarchy(
            categories = categories,
            expandedIds = effectiveExpanded,
            attributeNamesByCategory = attrNamesByCategory,
        )

        CategoryListUiState(
            isLoading = false,
            allCategories = categories,
            visibleNodes = visibleNodes,
            hasExpandableCategories = expandableIds.isNotEmpty(),
            areAllExpanded = expandableIds.isNotEmpty() && effectiveExpanded.containsAll(expandableIds),
            canReorder = CategoryTreeHelper.canReorder(categories),
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = CategoryListUiState(),
    )

    fun toggleExpanded(categoryId: CategoryId) {
        expandedIdsFlow.update { current ->
            if (categoryId in current) current - categoryId else current + categoryId
        }
    }

    fun expandCategory(categoryId: CategoryId) {
        expandedIdsFlow.update { it + categoryId }
    }

    fun toggleExpandCollapseAll() {
        val currentState = uiState.value
        if (!currentState.hasExpandableCategories) return
        expandedIdsFlow.value = if (currentState.areAllExpanded) {
            emptySet()
        } else {
            CategoryTreeHelper.expandableCategoryIds(currentState.allCategories)
        }
    }

    fun reorderSiblings(parentId: CategoryId?, orderedCategoryIds: List<CategoryId>) {
        viewModelScope.launch {
            categoryRepository.reorderSiblings(parentId, orderedCategoryIds)
        }
    }

    fun sortChildrenByTitle(parentId: CategoryId) {
        viewModelScope.launch {
            categoryRepository.sortChildrenByTitle(parentId)
        }
    }

    fun sortAllByTitle() {
        viewModelScope.launch {
            categoryRepository.sortAllByTitle()
        }
    }

    fun deleteCategory(categoryId: CategoryId) {
        viewModelScope.launch {
            categoryRepository.deleteCategory(categoryId)
        }
    }
}
