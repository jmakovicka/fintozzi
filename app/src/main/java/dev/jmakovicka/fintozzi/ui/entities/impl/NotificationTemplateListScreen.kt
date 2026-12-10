package dev.jmakovicka.fintozzi.ui.entities.impl

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.notification.FintozziNotificationListenerService
import dev.jmakovicka.fintozzi.db.entities.NotificationTemplateId
import dev.jmakovicka.fintozzi.ui.common.EmptyStatePlaceholder
import dev.jmakovicka.fintozzi.ui.common.ExpandedModalBottomSheet
import dev.jmakovicka.fintozzi.ui.common.FloatingBottomBar
import dev.jmakovicka.fintozzi.ui.common.PickerSearchField
import dev.jmakovicka.fintozzi.ui.common.ReorderDragHandle
import dev.jmakovicka.fintozzi.ui.common.SheetActionItem
import dev.jmakovicka.fintozzi.ui.common.rememberLazyListReorderDragState
import dev.jmakovicka.fintozzi.ui.common.rememberScrollAwareVisibilityState
import dev.jmakovicka.fintozzi.ui.common.reorderDragHandle
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import dev.jmakovicka.fintozzi.ui.theme.LocalFintozziColors

@Composable
internal fun NotificationTemplateListScreen(
    onNavigateBack: () -> Unit,
    onAddTemplate: () -> Unit,
    onEditTemplate: (NotificationTemplateId) -> Unit,
    onOpenActiveNotifications: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: NotificationTemplateListViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var isAccessGranted by remember {
        mutableStateOf(FintozziNotificationListenerService.isAccessGranted(context))
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val granted = FintozziNotificationListenerService.isAccessGranted(context)
        isAccessGranted = granted
        if (granted) {
            FintozziNotificationListenerService.requestRebindIfGranted(context)
        }
    }

    NotificationTemplateListScreenContent(
        uiState = uiState,
        isAccessGranted = isAccessGranted,
        onNavigateBack = onNavigateBack,
        onOpenNotificationSettings = {
            try {
                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            } catch (_: Exception) {
            }
        },
        onSearchQueryChanged = viewModel::onSearchQueryChanged,
        onAddTemplate = onAddTemplate,
        onEditTemplate = onEditTemplate,
        onOpenActiveNotifications = onOpenActiveNotifications,
        onSetActive = viewModel::setActive,
        onDuplicate = viewModel::duplicate,
        onDelete = viewModel::delete,
        onReorder = viewModel::reorder,
        modifier = modifier,
    )
}

@Composable
internal fun NotificationTemplateListScreenContent(
    uiState: NotificationTemplateListUiState,
    isAccessGranted: Boolean,
    onNavigateBack: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onSearchQueryChanged: (String) -> Unit,
    onAddTemplate: () -> Unit,
    onEditTemplate: (NotificationTemplateId) -> Unit,
    onOpenActiveNotifications: () -> Unit,
    onSetActive: (NotificationTemplateId, Boolean) -> Unit,
    onDuplicate: (NotificationTemplateId) -> Unit,
    onDelete: (NotificationTemplateId) -> Unit,
    onReorder: (List<NotificationTemplateId>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val scrollVisibility = rememberScrollAwareVisibilityState()

    var actionsItem by remember { mutableStateOf<NotificationTemplateListItem?>(null) }
    var pendingDeleteItem by remember { mutableStateOf<NotificationTemplateListItem?>(null) }

    val canReorder = uiState.allItems.size > 1
    var isReorderMode by remember { mutableStateOf(false) }
    var localItems by remember { mutableStateOf(uiState.allItems) }
    var orderBeforeDrag by remember { mutableStateOf<List<NotificationTemplateId>>(emptyList()) }
    var pendingReorderedIds by remember { mutableStateOf<List<NotificationTemplateId>?>(null) }

    val dragState = rememberLazyListReorderDragState(
        lazyListState = listState,
        groupBounds = { if (localItems.isEmpty()) IntRange.EMPTY else 0..localItems.lastIndex },
        onDragStart = { _ -> orderBeforeDrag = localItems.map { it.id } },
        onMove = { fromIndex, toIndex ->
            localItems = moveListItem(localItems, fromIndex, toIndex)
        },
        onDragEnd = {
            val currentIds = localItems.map { it.id }
            if (currentIds != orderBeforeDrag) {
                pendingReorderedIds = currentIds
                onReorder(currentIds)
            }
        },
    )

    LaunchedEffect(canReorder) {
        if (!canReorder && isReorderMode) {
            isReorderMode = false
        }
    }

    LaunchedEffect(uiState.allItems, dragState.isDragging, isReorderMode) {
        if (!isReorderMode) {
            pendingReorderedIds = null
            localItems = uiState.allItems
            return@LaunchedEffect
        }
        if (dragState.isDragging) return@LaunchedEffect

        val expectedIds = pendingReorderedIds
        val incomingIds = uiState.allItems.map { it.id }
        val incomingById = uiState.allItems.associateBy { it.id }
        if (expectedIds == null) {
            localItems = uiState.allItems
        } else if (incomingIds == expectedIds || incomingById.keys != expectedIds.toSet()) {
            pendingReorderedIds = null
            localItems = uiState.allItems
        } else {
            localItems = expectedIds.mapNotNull { incomingById[it] }
        }
    }

    BackHandler(enabled = isReorderMode) {
        isReorderMode = false
    }

    val displayedItems = if (isReorderMode) localItems else uiState.items
    val moveUpLabel = stringResource(R.string.notification_templates_reorder_move_up)
    val moveDownLabel = stringResource(R.string.notification_templates_reorder_move_down)

    Column(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollVisibility.nestedScrollConnection),
    ) {
        TopAppBar(
            navigationIcon = {
                IconButton(
                    onClick = {
                        if (isReorderMode) {
                            isReorderMode = false
                        } else {
                            onNavigateBack()
                        }
                    },
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.entities_navigate_back),
                    )
                }
            },
            title = {
                Text(
                    text = stringResource(
                        if (isReorderMode) {
                            R.string.notification_templates_reorder_title
                        } else {
                            R.string.notification_templates_title
                        },
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            actions = {
                if (isReorderMode) {
                    TextButton(onClick = { isReorderMode = false }) {
                        Text(text = stringResource(R.string.notification_templates_reorder_done))
                    }
                } else {
                    IconButton(onClick = onOpenActiveNotifications) {
                        Icon(
                            imageVector = Icons.Default.NotificationsNone,
                            contentDescription = stringResource(
                                R.string.notification_templates_active_notifications_cd,
                            ),
                        )
                    }
                    if (canReorder) {
                        IconButton(
                            onClick = {
                                onSearchQueryChanged("")
                                isReorderMode = true
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Default.SwapVert,
                                contentDescription = stringResource(R.string.notification_templates_reorder),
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

        if (!isReorderMode && !isAccessGranted) {
            NotificationAccessBanner(
                onGrantAccess = onOpenNotificationSettings,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }

        if (!isReorderMode && uiState.allItems.isNotEmpty()) {
            PickerSearchField(
                query = uiState.searchQuery,
                onQueryChange = onSearchQueryChanged,
                placeholder = stringResource(R.string.notification_templates_search_placeholder),
            )
            HorizontalDivider(
                thickness = Dp.Hairline,
                color = MaterialTheme.colorScheme.outlineVariant,
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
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

                uiState.allItems.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        EmptyStatePlaceholder(
                            icon = Icons.Default.NotificationsActive,
                            title = stringResource(R.string.notification_templates_empty_title),
                            subtitle = stringResource(R.string.notification_templates_empty_subtitle),
                            action = {
                                FilledTonalButton(onClick = onOpenActiveNotifications) {
                                    Icon(
                                        imageVector = Icons.Default.NotificationsNone,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(stringResource(R.string.active_notifications_title))
                                }
                            },
                        )
                    }
                }

                displayedItems.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.notification_templates_search_no_matches),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = if (isReorderMode) 24.dp else 96.dp),
                    ) {
                        itemsIndexed(
                            items = displayedItems,
                            key = { _, item -> item.id.value },
                        ) { index, item ->
                            val isDragged = isReorderMode && dragState.isDraggingItem(item.id.value)
                            val itemModifier = if (isDragged) {
                                Modifier
                                    .zIndex(1f)
                                    .graphicsLayer { translationY = dragState.draggingItemOffset }
                            } else {
                                Modifier.animateItem()
                            }

                            val accessibilityModifier = if (isReorderMode) {
                                Modifier.semantics {
                                    customActions = buildList {
                                        if (index > 0) {
                                            add(
                                                CustomAccessibilityAction(moveUpLabel) {
                                                    val updated = moveListItem(localItems, index, index - 1)
                                                    val updatedIds = updated.map { it.id }
                                                    localItems = updated
                                                    pendingReorderedIds = updatedIds
                                                    onReorder(updatedIds)
                                                    true
                                                },
                                            )
                                        }
                                        if (index < localItems.lastIndex) {
                                            add(
                                                CustomAccessibilityAction(moveDownLabel) {
                                                    val updated = moveListItem(localItems, index, index + 1)
                                                    val updatedIds = updated.map { it.id }
                                                    localItems = updated
                                                    pendingReorderedIds = updatedIds
                                                    onReorder(updatedIds)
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
                                    NotificationTemplateRow(
                                        item = item,
                                        isReorderMode = isReorderMode,
                                        isDragging = isDragged,
                                        dragHandleModifier = if (isReorderMode) {
                                            Modifier.reorderDragHandle(
                                                key = item.id.value,
                                                dragState = dragState,
                                            )
                                        } else {
                                            Modifier
                                        },
                                        onClick = { onEditTemplate(item.id) },
                                        onToggleActive = { active -> onSetActive(item.id, active) },
                                        onActionsClick = { actionsItem = item },
                                    )
                                }
                                if (index < displayedItems.lastIndex && !isDragged) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 16.dp),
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
                    visible = scrollVisibility.isVisible,
                    modifier = Modifier.align(Alignment.BottomCenter),
                    trailingContent = {
                        FloatingActionButton(
                            onClick = onAddTemplate,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = stringResource(R.string.notification_templates_add),
                            )
                        }
                    },
                )
            }
        }
    }

    actionsItem?.let { item ->
        ExpandedModalBottomSheet(onDismissRequest = { actionsItem = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 12.dp),
            ) {
                Text(
                    text = item.displayTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                )
                HorizontalDivider(
                    thickness = Dp.Hairline,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
                SheetActionItem(
                    labelRes = R.string.notification_templates_action_edit,
                    icon = Icons.Default.Edit,
                    onClick = {
                        actionsItem = null
                        onEditTemplate(item.id)
                    },
                )
                SheetActionItem(
                    labelRes = R.string.notification_templates_action_duplicate,
                    icon = Icons.Default.ContentCopy,
                    onClick = {
                        actionsItem = null
                        onDuplicate(item.id)
                    },
                )
                SheetActionItem(
                    labelRes = R.string.notification_templates_action_delete,
                    icon = Icons.Default.Delete,
                    isDestructive = true,
                    onClick = {
                        actionsItem = null
                        pendingDeleteItem = item
                    },
                )
            }
        }
    }

    pendingDeleteItem?.let { item ->
        AlertDialog(
            onDismissRequest = { pendingDeleteItem = null },
            title = { Text(stringResource(R.string.notification_templates_delete_confirm_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.notification_templates_delete_confirm_message,
                        item.displayTitle,
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteItem = null
                        onDelete(item.id)
                    },
                ) {
                    Text(
                        text = stringResource(R.string.action_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteItem = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun NotificationAccessBanner(
    onGrantAccess: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
        border = BorderStroke(
            width = Dp.Hairline,
            color = MaterialTheme.colorScheme.error.copy(alpha = 0.4f),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Default.NotificationsOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(22.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.notification_templates_access_banner_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                Text(
                    text = stringResource(R.string.notification_templates_access_banner_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
            TextButton(onClick = onGrantAccess) {
                Text(
                    text = stringResource(R.string.notification_templates_access_grant_action),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NotificationTemplateRow(
    item: NotificationTemplateListItem,
    isReorderMode: Boolean,
    isDragging: Boolean,
    dragHandleModifier: Modifier,
    onClick: () -> Unit,
    onToggleActive: (Boolean) -> Unit,
    onActionsClick: () -> Unit,
) {
    val contentAlpha = if (item.isActive || isReorderMode) 1f else 0.55f
    val fintozziColors = LocalFintozziColors.current

    val accountSummary = when {
        item.isTransfer && item.accountTitle != null && item.toAccountTitle != null ->
            "${item.accountTitle} → ${item.toAccountTitle}"
        item.isTransfer && item.toAccountTitle != null ->
            "→ ${item.toAccountTitle}"
        else -> item.accountTitle
    }
    val detailsLine = listOfNotNull(
        accountSummary,
        item.categoryTitle.takeUnless { item.isTransfer },
        item.payeeTitle,
        item.tagTitle,
    ).joinToString(" · ")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isReorderMode) {
                    Modifier
                } else {
                    Modifier.clickable(onClick = onClick)
                },
            )
            .padding(
                start = if (isReorderMode) 8.dp else 16.dp,
                end = if (isReorderMode) 16.dp else 4.dp,
                top = 12.dp,
                bottom = 12.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (isReorderMode) {
            ReorderDragHandle(
                contentDescription = stringResource(
                    R.string.notification_templates_reorder_drag_handle,
                    item.displayTitle,
                ),
                enabled = true,
                isDragging = isDragging,
                modifier = dragHandleModifier,
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .alpha(contentAlpha),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = item.displayTitle,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            if (item.description.isNotBlank()) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Text(
                text = item.pattern,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val (typeLabel, typeColor) = when {
                    item.isTransfer -> stringResource(R.string.notification_templates_badge_transfer) to
                        MaterialTheme.colorScheme.tertiary
                    item.isIncome -> stringResource(R.string.notification_templates_badge_income) to
                        fintozziColors.positiveAmount
                    else -> stringResource(R.string.notification_templates_badge_expense) to
                        fintozziColors.negativeAmount
                }
                TemplateStatusBadge(
                    label = typeLabel,
                    containerColor = typeColor.copy(alpha = 0.14f),
                    contentColor = typeColor,
                )
                if (item.matchGroupSummary) {
                    TemplateStatusBadge(
                        label = stringResource(R.string.notification_templates_badge_group_summary),
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                if (!item.isActive) {
                    TemplateStatusBadge(
                        label = stringResource(R.string.notification_templates_badge_disabled),
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (detailsLine.isNotEmpty()) {
                Text(
                    text = detailsLine,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (!isReorderMode) {
            Switch(
                checked = item.isActive,
                onCheckedChange = onToggleActive,
            )
            IconButton(onClick = onActionsClick) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = stringResource(R.string.notification_templates_more_actions),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun TemplateStatusBadge(
    label: String,
    containerColor: Color,
    contentColor: Color,
) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = contentColor,
        modifier = Modifier
            .background(color = containerColor, shape = RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

private fun <T> moveListItem(items: List<T>, fromIndex: Int, toIndex: Int): List<T> {
    if (fromIndex == toIndex || fromIndex !in items.indices || toIndex !in items.indices) {
        return items
    }
    return items.toMutableList().apply {
        add(toIndex, removeAt(fromIndex))
    }
}

@Preview(showBackground = true)
@Composable
private fun NotificationTemplateListPreview() {
    val sampleItems = listOf(
        NotificationTemplateListItem(
            id = NotificationTemplateId(1),
            title = "com.example.bank",
            description = "Visa card purchase",
            pattern = "Card *{{a}} paid {{p}} {{f}} at {{e}}",
            isActive = true,
            isIncome = false,
            isTransfer = false,
            matchGroupSummary = false,
            accountTitle = "Checking",
            categoryTitle = "Groceries",
        ),
        NotificationTemplateListItem(
            id = NotificationTemplateId(2),
            title = "Bank%",
            description = "Salary deposit",
            pattern = "Incoming payment {{p}} from {{e}}",
            isActive = true,
            isIncome = true,
            isTransfer = false,
            matchGroupSummary = true,
            accountTitle = "Checking",
            categoryTitle = "Salary",
        ),
        NotificationTemplateListItem(
            id = NotificationTemplateId(3),
            title = "com.example.wallet",
            description = "Savings transfer",
            pattern = "Transferred {{p}} to {{x}}",
            isActive = false,
            isIncome = false,
            isTransfer = true,
            matchGroupSummary = false,
            accountTitle = "Checking",
            toAccountTitle = "Savings",
        ),
    )
    FintozziTheme {
        Surface {
            NotificationTemplateListScreenContent(
                uiState = NotificationTemplateListUiState(
                    isLoading = false,
                    items = sampleItems,
                    allItems = sampleItems,
                ),
                isAccessGranted = false,
                onNavigateBack = {},
                onOpenNotificationSettings = {},
                onSearchQueryChanged = {},
                onAddTemplate = {},
                onEditTemplate = {},
                onOpenActiveNotifications = {},
                onSetActive = { _, _ -> },
                onDuplicate = {},
                onDelete = {},
                onReorder = {},
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun NotificationTemplateListEmptyPreview() {
    FintozziTheme {
        Surface {
            NotificationTemplateListScreenContent(
                uiState = NotificationTemplateListUiState(
                    isLoading = false,
                    items = emptyList(),
                    allItems = emptyList(),
                ),
                isAccessGranted = true,
                onNavigateBack = {},
                onOpenNotificationSettings = {},
                onSearchQueryChanged = {},
                onAddTemplate = {},
                onEditTemplate = {},
                onOpenActiveNotifications = {},
                onSetActive = { _, _ -> },
                onDuplicate = {},
                onDelete = {},
                onReorder = {},
            )
        }
    }
}
