package dev.jmakovicka.fintozzi.ui.entities.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.blotter.CategoryTreeNode
import dev.jmakovicka.fintozzi.data.category.CategoryEditableFields
import dev.jmakovicka.fintozzi.data.category.CategoryTreeHelper
import dev.jmakovicka.fintozzi.data.repository.AttributeRepository
import dev.jmakovicka.fintozzi.data.repository.CategoryRepository
import dev.jmakovicka.fintozzi.db.entities.Attribute
import dev.jmakovicka.fintozzi.db.entities.AttributeId
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryAttribute
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class CategoryEditUiState(
    val isLoading: Boolean = true,
    val isEditing: Boolean = false,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    val savedCategoryId: CategoryId? = null,
    val title: String = "",
    val parentId: CategoryId? = null,
    val parentPath: String? = null,
    val type: CategoryType = CategoryType.EXPENSE,
    val hasSubcategories: Boolean = false,
    val selectableParents: List<CategoryTreeNode> = emptyList(),
    val allAttributes: List<Attribute> = emptyList(),
    val assignedAttributeIds: List<AttributeId> = emptyList(),
    val inheritedAttributes: List<Attribute> = emptyList(),
    val showTitleError: Boolean = false,
) {
    val isTypeInherited: Boolean
        get() = parentId != null

    val assignedAttributes: List<Attribute>
        get() {
            val byId = allAttributes.associateBy { it.id }
            return assignedAttributeIds.mapNotNull { byId[it] }
        }

    val availableAttributesToAdd: List<Attribute>
        get() {
            val assignedSet = assignedAttributeIds.toSet()
            return allAttributes.filter { it.isActive && it.id !in assignedSet }
        }
}

@HiltViewModel(assistedFactory = CategoryEditViewModel.Factory::class)
internal class CategoryEditViewModel @AssistedInject constructor(
    @Assisted("categoryId") private val categoryId: Long?,
    @Assisted("initialParentId") private val initialParentId: Long?,
    @Assisted("initialType") private val initialType: CategoryType?,
    @Assisted("initialTitle") private val initialTitle: String?,
    private val categoryRepository: CategoryRepository,
    private val attributeRepository: AttributeRepository,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(
            @Assisted("categoryId") categoryId: Long?,
            @Assisted("initialParentId") initialParentId: Long?,
            @Assisted("initialType") initialType: CategoryType? = null,
            @Assisted("initialTitle") initialTitle: String? = null,
        ): CategoryEditViewModel
    }

    private val _uiState = MutableStateFlow(CategoryEditUiState(isEditing = categoryId != null))
    val uiState: StateFlow<CategoryEditUiState> = _uiState.asStateFlow()

    private var cachedCategories: List<Category> = emptyList()
    private var cachedCategoryAttributes: List<CategoryAttribute> = emptyList()
    private var cachedAttributes: List<Attribute> = emptyList()

    init {
        viewModelScope.launch {
            val allCategories = categoryRepository.getAll()
            val allCategoryAttributes = categoryRepository.observeCategoryAttributes().first()
            val allAttributes = attributeRepository.observeAllOrdered().first()

            cachedCategories = allCategories
            cachedCategoryAttributes = allCategoryAttributes
            cachedAttributes = allAttributes

            val editingId = categoryId?.let(::CategoryId)
            val existing = editingId?.let { id -> allCategories.firstOrNull { it.id == id } }
            val selectableParents = CategoryTreeHelper.selectableParents(
                categories = allCategories,
                editingCategoryId = existing?.id,
            )

            if (existing != null) {
                val validParent = existing.parentId?.let { pid ->
                    allCategories.firstOrNull { it.id == pid && it.id != existing.id }
                }
                val directAttrIds = categoryRepository.getDirectAttributeIds(existing.id)
                val subtreeSize = CategoryTreeHelper.collectSubtreeIds(existing.id, allCategories).size
                val inherited = CategoryTreeHelper.inheritedAttributes(
                    parentId = validParent?.id,
                    categories = allCategories,
                    categoryAttributes = allCategoryAttributes,
                    attributes = allAttributes,
                )
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isEditing = true,
                        title = existing.title,
                        parentId = validParent?.id,
                        parentPath = CategoryTreeHelper.formatCategoryPath(validParent?.id, allCategories),
                        type = validParent?.type ?: existing.type,
                        hasSubcategories = subtreeSize > 1,
                        selectableParents = selectableParents,
                        allAttributes = allAttributes,
                        assignedAttributeIds = directAttrIds,
                        inheritedAttributes = inherited,
                    )
                }
            } else {
                val initialParent = initialParentId
                    ?.let(::CategoryId)
                    ?.let { pid -> allCategories.firstOrNull { it.id == pid } }
                val inherited = CategoryTreeHelper.inheritedAttributes(
                    parentId = initialParent?.id,
                    categories = allCategories,
                    categoryAttributes = allCategoryAttributes,
                    attributes = allAttributes,
                )
                val prefilledTitle = initialTitle?.trim().orEmpty().take(CategoryTreeHelper.MAX_TITLE_LENGTH)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isEditing = false,
                        title = prefilledTitle,
                        parentId = initialParent?.id,
                        parentPath = CategoryTreeHelper.formatCategoryPath(initialParent?.id, allCategories),
                        type = initialParent?.type ?: initialType ?: CategoryType.EXPENSE,
                        hasSubcategories = false,
                        selectableParents = selectableParents,
                        allAttributes = allAttributes,
                        assignedAttributeIds = emptyList(),
                        inheritedAttributes = inherited,
                    )
                }
            }
        }
    }

    fun onTitleChanged(value: String) {
        val limited = value.take(CategoryTreeHelper.MAX_TITLE_LENGTH)
        _uiState.update { it.copy(title = limited, showTitleError = false) }
    }

    fun onParentSelected(parentId: CategoryId?) {
        val parent = parentId?.let { id -> cachedCategories.firstOrNull { it.id == id } }
        val inherited = CategoryTreeHelper.inheritedAttributes(
            parentId = parent?.id,
            categories = cachedCategories,
            categoryAttributes = cachedCategoryAttributes,
            attributes = cachedAttributes,
        )
        _uiState.update { current ->
            current.copy(
                parentId = parent?.id,
                parentPath = CategoryTreeHelper.formatCategoryPath(parent?.id, cachedCategories),
                type = parent?.type ?: current.type,
                inheritedAttributes = inherited,
            )
        }
    }

    fun onTypeSelected(type: CategoryType) {
        _uiState.update { current ->
            if (current.parentId != null) current else current.copy(type = type)
        }
    }

    fun onAddAttribute(attributeId: AttributeId) {
        _uiState.update { current ->
            if (attributeId in current.assignedAttributeIds) {
                current
            } else {
                current.copy(assignedAttributeIds = current.assignedAttributeIds + attributeId)
            }
        }
    }

    fun onRemoveAttribute(attributeId: AttributeId) {
        _uiState.update { current ->
            current.copy(assignedAttributeIds = current.assignedAttributeIds - attributeId)
        }
    }

    fun save() {
        val current = _uiState.value
        if (current.isSaving || current.isLoading) return

        val titleInvalid = current.title.trim().isEmpty()
        if (titleInvalid) {
            _uiState.update { it.copy(showTitleError = true) }
            return
        }

        val fields = CategoryEditableFields(
            title = current.title,
            parentId = current.parentId,
            type = current.type,
            attributeIds = current.assignedAttributeIds,
        )

        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            try {
                val savedId = if (categoryId != null && current.isEditing) {
                    val id = CategoryId(categoryId)
                    categoryRepository.updateCategory(id, fields)
                    id
                } else {
                    categoryRepository.createCategory(fields)
                }
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        isSaved = true,
                        savedCategoryId = savedId,
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                _uiState.update { it.copy(isSaving = false) }
            }
        }
    }
}
