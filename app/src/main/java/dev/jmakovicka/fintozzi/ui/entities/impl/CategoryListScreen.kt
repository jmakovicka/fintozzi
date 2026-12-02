package dev.jmakovicka.fintozzi.ui.entities.impl

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material.icons.filled.SubdirectoryArrowRight
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.category.CategoryHierarchyNode
import dev.jmakovicka.fintozzi.data.category.CategoryTreeHelper
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import dev.jmakovicka.fintozzi.ui.common.EmptyStatePlaceholder
import dev.jmakovicka.fintozzi.ui.common.ExpandedModalBottomSheet
import dev.jmakovicka.fintozzi.ui.common.FloatingBottomBar
import dev.jmakovicka.fintozzi.ui.common.ReorderDragHandle
import dev.jmakovicka.fintozzi.ui.common.SheetActionItem
import dev.jmakovicka.fintozzi.ui.common.rememberLazyListReorderDragState
import dev.jmakovicka.fintozzi.ui.common.rememberScrollAwareVisibilityState
import dev.jmakovicka.fintozzi.ui.common.reorderDragHandle
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import dev.jmakovicka.fintozzi.ui.theme.LocalFintozziColors

private const val MAX_VISUAL_INDENT_DEPTH: Int = 5

@Composable
internal fun categoryTypeColor(type: CategoryType): Color = when (type) {
    CategoryType.INCOME -> LocalFintozziColors.current.positiveAmount
    CategoryType.EXPENSE -> LocalFintozziColors.current.negativeAmount
}

@Composable
internal fun categoryTypeLabel(type: CategoryType): String = stringResource(
    when (type) {
        CategoryType.INCOME -> R.string.category_type_income
        CategoryType.EXPENSE -> R.string.category_type_expense
    },
)

@Composable
internal fun CategoryListScreen(
    onNavigateBack: () -> Unit,
    onAddCategory: (parentId: CategoryId?) -> Unit,
    onEditCategory: (CategoryId) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CategoryListViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    CategoryListScreenContent(
        uiState = uiState,
        onNavigateBack = onNavigateBack,
        onToggleExpanded = viewModel::toggleExpanded,
        onToggleExpandCollapseAll = viewModel::toggleExpandCollapseAll,
        onSortAllByTitle = viewModel::sortAllByTitle,
        onAddRootCategory = { onAddCategory(null) },
        onAddSubcategory = { parentId ->
            viewModel.expandCategory(parentId)
            onAddCategory(parentId)
        },
        onEditCategory = onEditCategory,
        onReorderSiblings = viewModel::reorderSiblings,
        onSortChildrenByTitle = viewModel::sortChildrenByTitle,
        onDeleteCategory = viewModel::deleteCategory,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CategoryListScreenContent(
    uiState: CategoryListUiState,
    onNavigateBack: () -> Unit,
    onToggleExpanded: (CategoryId) -> Unit,
    onToggleExpandCollapseAll: () -> Unit,
    onSortAllByTitle: () -> Unit,
    onAddRootCategory: () -> Unit,
    onAddSubcategory: (CategoryId) -> Unit,
    onEditCategory: (CategoryId) -> Unit,
    onReorderSiblings: (parentId: CategoryId?, orderedCategoryIds: List<CategoryId>) -> Unit,
    onSortChildrenByTitle: (CategoryId) -> Unit,
    onDeleteCategory: (CategoryId) -> Unit,
    modifier: Modifier = Modifier,
    initialReorderMode: Boolean = false,
) {
    val listState = rememberLazyListState()
    val bottomBarVisibility = rememberScrollAwareVisibilityState(listState = listState)

    var selectedForSheet by remember { mutableStateOf<CategoryHierarchyNode?>(null) }
    var pendingDelete by remember { mutableStateOf<CategoryHierarchyNode?>(null) }
    var pendingSortAll by remember { mutableStateOf(false) }

    val canReorder = uiState.canReorder
    var isReorderMode by remember { mutableStateOf(initialReorderMode && canReorder) }
    var localNodes by remember { mutableStateOf(uiState.visibleNodes) }
    var pendingReorders by remember { mutableStateOf<Map<CategoryId?, List<CategoryId>>>(emptyMap()) }
    var draggingCategoryId by remember { mutableStateOf<CategoryId?>(null) }
    var draggingParentId by remember { mutableStateOf<CategoryId?>(null) }
    var orderBeforeDrag by remember { mutableStateOf<List<CategoryId>>(emptyList()) }
    var dragBottomSpacerPx by remember { mutableIntStateOf(0) }

    val dragState = rememberLazyListReorderDragState(
        lazyListState = listState,
        groupBounds = { index -> CategoryTreeHelper.siblingGroupBounds(localNodes, index) },
        siblingBlockBounds = { draggedIndex, adjacentIndex ->
            CategoryTreeHelper.siblingSubtreeBlockBounds(localNodes, draggedIndex, adjacentIndex)
        },
        onDragStart = { key ->
            val startIndex = localNodes.indexOfFirst { it.category.id.value == key }
            if (startIndex == -1) return@rememberLazyListReorderDragState
            val node = localNodes[startIndex]
            draggingCategoryId = node.category.id
            draggingParentId = CategoryTreeHelper.effectiveParentIdAt(localNodes, startIndex)
            orderBeforeDrag = CategoryTreeHelper.siblingIdsAt(localNodes, startIndex)
            if (node.isExpanded) {
                val subtree = CategoryTreeHelper.subtreeBounds(localNodes, startIndex)
                val descendantRange = (startIndex + 1)..subtree.last
                dragBottomSpacerPx = listState.layoutInfo.visibleItemsInfo
                    .filter { it.index in descendantRange }
                    .sumOf { it.size }
                localNodes = CategoryTreeHelper.collapseSubtreeInVisibleNodes(localNodes, startIndex)
            } else {
                dragBottomSpacerPx = 0
            }
        },
        onMove = { fromIndex, toIndex ->
            localNodes = CategoryTreeHelper.moveVisibleNodeWithinSiblings(
                nodes = localNodes,
                fromIndex = fromIndex,
                toIndex = toIndex,
            )
        },
        onDragEnd = {
            val movedId = draggingCategoryId
            val parentId = draggingParentId
            val currentIndex = if (movedId != null) {
                localNodes.indexOfFirst { it.category.id == movedId }
            } else {
                -1
            }
            val currentOrder = if (currentIndex != -1) {
                CategoryTreeHelper.siblingIdsAt(localNodes, currentIndex)
            } else {
                orderBeforeDrag
            }

            dragBottomSpacerPx = 0
            draggingCategoryId = null
            draggingParentId = null

            if (currentOrder.isNotEmpty() && currentOrder != orderBeforeDrag) {
                val updatedPending = pendingReorders + (parentId to currentOrder)
                pendingReorders = updatedPending
                localNodes = CategoryTreeHelper.applyOptimisticSiblingOrders(
                    nodes = uiState.visibleNodes,
                    pendingOrders = updatedPending,
                )
                onReorderSiblings(parentId, currentOrder)
            } else {
                localNodes = CategoryTreeHelper.applyOptimisticSiblingOrders(
                    nodes = uiState.visibleNodes,
                    pendingOrders = pendingReorders,
                )
            }
        },
    )

    LaunchedEffect(canReorder) {
        if (!canReorder && isReorderMode) {
            isReorderMode = false
        }
    }

    LaunchedEffect(uiState.allCategories, uiState.visibleNodes, dragState.isDragging, isReorderMode) {
        if (!isReorderMode) {
            pendingReorders = emptyMap()
            dragBottomSpacerPx = 0
            localNodes = uiState.visibleNodes
            return@LaunchedEffect
        }
        if (dragState.isDragging) return@LaunchedEffect

        if (pendingReorders.isEmpty()) {
            localNodes = uiState.visibleNodes
        } else {
            val childrenByParent = CategoryTreeHelper.groupChildrenByParent(uiState.allCategories)
            val remainingPending = pendingReorders.filter { (parentId, expectedIds) ->
                val actualIds = childrenByParent[parentId].orEmpty().map { it.id }
                actualIds != expectedIds && actualIds.toSet() == expectedIds.toSet()
            }
            if (remainingPending != pendingReorders) {
                pendingReorders = remainingPending
            }
            localNodes = CategoryTreeHelper.applyOptimisticSiblingOrders(
                nodes = uiState.visibleNodes,
                pendingOrders = remainingPending,
            )
        }
    }

    BackHandler(enabled = isReorderMode) {
        isReorderMode = false
    }

    val displayedNodes = if (isReorderMode) localNodes else uiState.visibleNodes
    val moveUpLabel = stringResource(R.string.category_reorder_move_up)
    val moveDownLabel = stringResource(R.string.category_reorder_move_down)
    val baseBottomPadding = if (isReorderMode) 24.dp else 88.dp
    val extraDragBottomPadding = with(LocalDensity.current) { dragBottomSpacerPx.toDp() }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            navigationIcon = {
                if (!isReorderMode) {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.entities_navigate_back),
                        )
                    }
                }
            },
            title = {
                Text(
                    text = stringResource(
                        if (isReorderMode) R.string.category_reorder_title else R.string.categories_title,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            actions = {
                if (uiState.hasExpandableCategories) {
                    IconButton(
                        onClick = onToggleExpandCollapseAll,
                        enabled = !dragState.isDragging,
                    ) {
                        Icon(
                            imageVector = if (uiState.areAllExpanded) {
                                Icons.Default.UnfoldLess
                            } else {
                                Icons.Default.UnfoldMore
                            },
                            contentDescription = stringResource(
                                if (uiState.areAllExpanded) {
                                    R.string.category_collapse_all
                                } else {
                                    R.string.category_expand_all
                                },
                            ),
                        )
                    }
                }
                if (isReorderMode) {
                    TextButton(
                        onClick = { isReorderMode = false },
                        modifier = Modifier.padding(end = 4.dp),
                    ) {
                        Text(text = stringResource(R.string.category_reorder_done))
                    }
                } else {
                    if (canReorder) {
                        IconButton(
                            onClick = {
                                pendingReorders = emptyMap()
                                localNodes = uiState.visibleNodes
                                isReorderMode = true
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Default.SwapVert,
                                contentDescription = stringResource(R.string.category_reorder),
                            )
                        }
                    }
                    if (uiState.allCategories.size >= 2) {
                        IconButton(onClick = { pendingSortAll = true }) {
                            Icon(
                                imageVector = Icons.Default.SortByAlpha,
                                contentDescription = stringResource(R.string.category_sort_all_by_title),
                            )
                        }
                    }
                }
            },
            windowInsets = WindowInsets(0),
        )

        HorizontalDivider(
            thickness = Dp.Hairline,
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .nestedScroll(bottomBarVisibility.nestedScrollConnection),
        ) {
            when {
                uiState.isLoading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
                displayedNodes.isEmpty() -> {
                    EmptyStatePlaceholder(
                        icon = Icons.Default.Category,
                        title = stringResource(R.string.category_empty_title),
                        subtitle = stringResource(R.string.category_empty_subtitle),
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = baseBottomPadding + extraDragBottomPadding),
                    ) {
                        itemsIndexed(
                            items = displayedNodes,
                            key = { _, node -> node.category.id.value },
                        ) { index, node ->
                            val isDragged = isReorderMode && dragState.isDraggingItem(node.category.id.value)
                            val canDragItem = isReorderMode && node.siblingCount > 1

                            val itemModifier = if (isDragged) {
                                Modifier
                                    .zIndex(1f)
                                    .graphicsLayer { translationY = dragState.draggingItemOffset }
                            } else {
                                Modifier.animateItem()
                            }

                            val accessibilityModifier = if (canDragItem) {
                                Modifier.semantics {
                                    customActions = buildList {
                                        if (node.canMoveUp) {
                                            add(
                                                CustomAccessibilityAction(moveUpLabel) {
                                                    val parentId = CategoryTreeHelper.effectiveParentIdAt(
                                                        nodes = localNodes,
                                                        index = index,
                                                    )
                                                    val updated = CategoryTreeHelper.moveVisibleNodeWithinSiblings(
                                                        nodes = localNodes,
                                                        fromIndex = index,
                                                        toIndex = index - 1,
                                                    )
                                                    val newIdx = updated.indexOfFirst {
                                                        it.category.id == node.category.id
                                                    }
                                                    if (newIdx != -1) {
                                                        val orderedIds = CategoryTreeHelper.siblingIdsAt(
                                                            nodes = updated,
                                                            index = newIdx,
                                                        )
                                                        localNodes = updated
                                                        pendingReorders = pendingReorders + (parentId to orderedIds)
                                                        onReorderSiblings(parentId, orderedIds)
                                                    }
                                                    true
                                                },
                                            )
                                        }
                                        if (node.canMoveDown) {
                                            add(
                                                CustomAccessibilityAction(moveDownLabel) {
                                                    val parentId = CategoryTreeHelper.effectiveParentIdAt(
                                                        nodes = localNodes,
                                                        index = index,
                                                    )
                                                    val subtree = CategoryTreeHelper.subtreeBounds(localNodes, index)
                                                    val targetIndex = subtree.last + 1
                                                    val updated = CategoryTreeHelper.moveVisibleNodeWithinSiblings(
                                                        nodes = localNodes,
                                                        fromIndex = index,
                                                        toIndex = targetIndex,
                                                    )
                                                    val newIdx = updated.indexOfFirst {
                                                        it.category.id == node.category.id
                                                    }
                                                    if (newIdx != -1) {
                                                        val orderedIds = CategoryTreeHelper.siblingIdsAt(
                                                            nodes = updated,
                                                            index = newIdx,
                                                        )
                                                        localNodes = updated
                                                        pendingReorders = pendingReorders + (parentId to orderedIds)
                                                        onReorderSiblings(parentId, orderedIds)
                                                    }
                                                    true
                                                },
                                            )
                                        }
                                    }
                                }
                            } else {
                                Modifier
                            }

                            Column(modifier = itemModifier.then(accessibilityModifier)) {
                                Surface(
                                    color = if (isDragged) {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    } else {
                                        Color.Transparent
                                    },
                                    shadowElevation = if (isDragged) 6.dp else 0.dp,
                                ) {
                                    CategoryListRow(
                                        node = node,
                                        onToggleExpand = { onToggleExpanded(node.category.id) },
                                        onClick = { selectedForSheet = node },
                                        isReorderMode = isReorderMode,
                                        canDrag = canDragItem,
                                        isDragging = isDragged,
                                        isAnyDragging = dragState.isDragging,
                                        dragHandleModifier = if (canDragItem) {
                                            Modifier.reorderDragHandle(
                                                key = node.category.id.value,
                                                dragState = dragState,
                                            )
                                        } else {
                                            Modifier
                                        },
                                    )
                                }
                                if (index < displayedNodes.lastIndex && !isDragged) {
                                    HorizontalDivider(
                                        thickness = Dp.Hairline,
                                        color = MaterialTheme.colorScheme.outlineVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (!isReorderMode) {
                FloatingBottomBar(
                    visible = bottomBarVisibility.isVisible,
                    modifier = Modifier.align(Alignment.BottomCenter),
                    trailingContent = {
                        FloatingActionButton(onClick = onAddRootCategory) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = stringResource(R.string.category_add),
                            )
                        }
                    },
                )
            }
        }
    }

    selectedForSheet?.let { node ->
        val liveNode = uiState.visibleNodes.firstOrNull { it.category.id == node.category.id } ?: node
        val parentPath = remember(liveNode.category.parentId, uiState.allCategories) {
            CategoryTreeHelper.formatCategoryPath(liveNode.category.parentId, uiState.allCategories)
        }
        CategoryActionsBottomSheet(
            node = liveNode,
            parentPath = parentPath,
            onDismiss = { selectedForSheet = null },
            onEdit = {
                selectedForSheet = null
                onEditCategory(liveNode.category.id)
            },
            onAddSubcategory = {
                selectedForSheet = null
                onAddSubcategory(liveNode.category.id)
            },
            onSortChildrenByTitle = {
                selectedForSheet = null
                onSortChildrenByTitle(liveNode.category.id)
            },
            onDelete = {
                selectedForSheet = null
                pendingDelete = liveNode
            },
        )
    }

    pendingDelete?.let { node ->
        val displayTitle = remember(node.category.id, uiState.allCategories) {
            CategoryTreeHelper.buildDisambiguatedNames(uiState.allCategories)[node.category.id]
                ?: node.category.title
        }
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.category_delete_confirm_title)) },
            text = {
                Text(
                    if (node.descendantCount > 0) {
                        val subCountText = pluralStringResource(
                            R.plurals.category_subcategories_count,
                            node.descendantCount,
                            node.descendantCount,
                        )
                        stringResource(
                            R.string.category_delete_confirm_message_with_children,
                            displayTitle,
                            subCountText,
                        )
                    } else {
                        stringResource(
                            R.string.category_delete_confirm_message,
                            displayTitle,
                        )
                    },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDelete = null
                        onDeleteCategory(node.category.id)
                    },
                ) {
                    Text(
                        text = stringResource(R.string.action_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (pendingSortAll) {
        AlertDialog(
            onDismissRequest = { pendingSortAll = false },
            title = { Text(stringResource(R.string.category_sort_all_confirm_title)) },
            text = { Text(stringResource(R.string.category_sort_all_confirm_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingSortAll = false
                        onSortAllByTitle()
                    },
                ) {
                    Text(stringResource(R.string.action_sort))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingSortAll = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun CategoryListRow(
    node: CategoryHierarchyNode,
    onToggleExpand: () -> Unit,
    onClick: () -> Unit,
    isReorderMode: Boolean = false,
    canDrag: Boolean = false,
    isDragging: Boolean = false,
    isAnyDragging: Boolean = false,
    dragHandleModifier: Modifier = Modifier,
) {
    val typeColor = categoryTypeColor(node.category.type)
    val typeText = categoryTypeLabel(node.category.type)
    val clampedDepth = minOf(node.depth, MAX_VISUAL_INDENT_DEPTH)
    val indentDp = (clampedDepth * 20).dp

    val supportingParts = buildList {
        if (node.depth == 0) {
            add(typeText)
        }
        if (node.hasChildren && !node.isExpanded) {
            add(
                pluralStringResource(
                    R.plurals.category_subcategories_count,
                    node.descendantCount,
                    node.descendantCount,
                ),
            )
        }
        if (node.attributeNames.isNotEmpty()) {
            add(node.attributeNames.joinToString(", "))
        }
    }

    val rowClickModifier = if (isReorderMode) {
        Modifier
    } else {
        Modifier.clickable(onClick = onClick)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(rowClickModifier)
            .heightIn(min = 56.dp)
            .padding(
                start = 12.dp,
                end = if (isReorderMode) 8.dp else 16.dp,
                top = 8.dp,
                bottom = 8.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(36.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(typeColor),
        )

        Spacer(modifier = Modifier.width(4.dp + indentDp))

        if (node.hasChildren) {
            IconButton(
                onClick = onToggleExpand,
                enabled = !isAnyDragging,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = if (node.isExpanded) {
                        Icons.Default.KeyboardArrowDown
                    } else {
                        Icons.AutoMirrored.Filled.KeyboardArrowRight
                    },
                    contentDescription = stringResource(
                        if (node.isExpanded) {
                            R.string.category_collapse_branch
                        } else {
                            R.string.category_expand_branch
                        },
                    ),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            Box(
                modifier = Modifier.size(36.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.outlineVariant),
                )
            }
        }

        Spacer(modifier = Modifier.width(4.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = node.category.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (node.depth == 0) FontWeight.Medium else FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (supportingParts.isNotEmpty()) {
                Text(
                    text = supportingParts.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (isReorderMode) {
            Spacer(modifier = Modifier.width(4.dp))
            ReorderDragHandle(
                contentDescription = stringResource(
                    R.string.category_reorder_drag_handle,
                    node.category.title,
                ),
                enabled = canDrag,
                isDragging = isDragging,
                modifier = dragHandleModifier,
            )
        }
    }
}

@Composable
private fun CategoryActionsBottomSheet(
    node: CategoryHierarchyNode,
    parentPath: String?,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onAddSubcategory: () -> Unit,
    onSortChildrenByTitle: () -> Unit,
    onDelete: () -> Unit,
) {
    val typeColor = categoryTypeColor(node.category.type)
    val typeText = categoryTypeLabel(node.category.type)
    val headerSubtitle = buildList {
        add(typeText)
        if (parentPath != null) {
            add(parentPath)
        }
        if (node.descendantCount > 0) {
            add(
                pluralStringResource(
                    R.plurals.category_subcategories_count,
                    node.descendantCount,
                    node.descendantCount,
                ),
            )
        }
    }.joinToString(" · ")

    ExpandedModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(typeColor),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = node.category.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = headerSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                thickness = Dp.Hairline,
                color = MaterialTheme.colorScheme.outlineVariant,
            )

            SheetActionItem(
                labelRes = R.string.category_action_edit,
                icon = Icons.Default.Edit,
                onClick = onEdit,
            )
            SheetActionItem(
                labelRes = R.string.category_action_add_child,
                icon = Icons.Default.SubdirectoryArrowRight,
                onClick = onAddSubcategory,
            )
            if (node.childCount >= 2) {
                SheetActionItem(
                    labelRes = R.string.category_sort_children_by_title,
                    icon = Icons.AutoMirrored.Filled.Sort,
                    onClick = onSortChildrenByTitle,
                )
            }
            SheetActionItem(
                labelRes = R.string.category_action_delete,
                icon = Icons.Default.Delete,
                onClick = onDelete,
                isDestructive = true,
            )
        }
    }
}

private fun sampleCategoryListUiState(): CategoryListUiState {
    val food = Category(id = CategoryId(1L), title = "Food", type = CategoryType.EXPENSE, sortOrder = 0)
    val groceries = Category(
        id = CategoryId(2L),
        title = "Groceries",
        parentId = food.id,
        type = CategoryType.EXPENSE,
        sortOrder = 0,
    )
    val dining = Category(
        id = CategoryId(3L),
        title = "Dining out",
        parentId = food.id,
        type = CategoryType.EXPENSE,
        sortOrder = 1,
    )
    val car = Category(id = CategoryId(4L), title = "Car", type = CategoryType.EXPENSE, sortOrder = 1)
    val fuel = Category(
        id = CategoryId(5L),
        title = "Fuel",
        parentId = car.id,
        type = CategoryType.EXPENSE,
        sortOrder = 0,
    )
    val salary = Category(id = CategoryId(6L), title = "Salary", type = CategoryType.INCOME, sortOrder = 2)
    val all = listOf(food, groceries, dining, car, fuel, salary)
    val visible = CategoryTreeHelper.buildVisibleHierarchy(
        categories = all,
        expandedIds = setOf(food.id),
        attributeNamesByCategory = mapOf(
            car.id to listOf("Odometer"),
            groceries.id to listOf("Receipt"),
        ),
    )

    return CategoryListUiState(
        isLoading = false,
        allCategories = all,
        visibleNodes = visible,
        hasExpandableCategories = true,
        areAllExpanded = false,
        canReorder = true,
    )
}

@Preview(showBackground = true)
@Composable
private fun CategoryListScreenPreview() {
    FintozziTheme {
        Surface {
            CategoryListScreenContent(
                uiState = sampleCategoryListUiState(),
                onNavigateBack = {},
                onToggleExpanded = {},
                onToggleExpandCollapseAll = {},
                onSortAllByTitle = {},
                onAddRootCategory = {},
                onAddSubcategory = {},
                onEditCategory = {},
                onReorderSiblings = { _, _ -> },
                onSortChildrenByTitle = {},
                onDeleteCategory = {},
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun CategoryListScreenReorderPreview() {
    FintozziTheme {
        Surface {
            CategoryListScreenContent(
                uiState = sampleCategoryListUiState(),
                onNavigateBack = {},
                onToggleExpanded = {},
                onToggleExpandCollapseAll = {},
                onSortAllByTitle = {},
                onAddRootCategory = {},
                onAddSubcategory = {},
                onEditCategory = {},
                onReorderSiblings = { _, _ -> },
                onSortChildrenByTitle = {},
                onDeleteCategory = {},
                initialReorderMode = true,
            )
        }
    }
}
