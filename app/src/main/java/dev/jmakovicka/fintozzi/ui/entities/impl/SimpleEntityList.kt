package dev.jmakovicka.fintozzi.ui.entities.impl

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.ui.common.EmptyStatePlaceholder
import dev.jmakovicka.fintozzi.ui.common.ExpandedModalBottomSheet
import dev.jmakovicka.fintozzi.ui.common.FloatingBottomBar
import dev.jmakovicka.fintozzi.ui.common.FuzzySearchMatcher
import dev.jmakovicka.fintozzi.ui.common.LazyColumnFastScrollbar
import dev.jmakovicka.fintozzi.ui.common.PickerSearchField
import dev.jmakovicka.fintozzi.ui.common.SheetActionItem
import dev.jmakovicka.fintozzi.ui.common.rememberScrollAwareVisibilityState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
internal data class SimpleEntityListItem(
    val id: Long,
    val title: String,
    val isActive: Boolean,
    val transactionCount: Int,
    val budgetCount: Int = 0,
    val colorArgb: Int? = null,
    val secondaryText: String? = null,
    val searchKeywords: String? = null,
)

@Immutable
internal data class SimpleEntityListUiState(
    val isLoading: Boolean = true,
    val items: List<SimpleEntityListItem> = emptyList(),
    val totalCount: Int = 0,
    val inactiveCount: Int = 0,
    val unusedCount: Int = 0,
    val showInactive: Boolean = false,
    val searchQuery: String = "",
)

@Immutable
internal data class SimpleEntityCleanupConfig(
    @param:StringRes val actionContentDescriptionRes: Int,
    @param:StringRes val confirmTitleRes: Int,
    @param:PluralsRes val confirmMessagePluralRes: Int,
)

@Immutable
internal data class SimpleEntityListConfig(
    val icon: ImageVector,
    @param:StringRes val titleRes: Int,
    @param:StringRes val searchPlaceholderRes: Int,
    @param:StringRes val showInactiveRes: Int,
    @param:StringRes val emptyTitleRes: Int,
    @param:StringRes val emptySubtitleRes: Int,
    @param:StringRes val searchNoMatchesRes: Int,
    @param:StringRes val emptyActiveTitleRes: Int,
    @param:StringRes val emptyActiveSubtitleRes: Int,
    @param:StringRes val showInactiveActionRes: Int,
    @param:StringRes val addContentDescriptionRes: Int,
    @param:StringRes val deleteConfirmTitleRes: Int,
    @param:StringRes val deleteConfirmMessageRes: Int,
    @param:StringRes val deleteConfirmMessageUsedRes: Int,
    @param:StringRes val usageNoneRes: Int,
    @param:PluralsRes val usageTransactionsPluralRes: Int,
    @param:PluralsRes val usageBudgetsPluralRes: Int? = null,
    @param:StringRes val inactiveBadgeRes: Int,
    @param:StringRes val actionViewTransactionsRes: Int,
    @param:StringRes val actionEditRes: Int,
    @param:StringRes val actionActivateRes: Int,
    @param:StringRes val actionDeactivateRes: Int,
    @param:StringRes val actionDeleteRes: Int,
    val cleanupConfig: SimpleEntityCleanupConfig? = null,
)

internal abstract class BaseSimpleEntityListViewModel(
    itemsFlow: Flow<List<SimpleEntityListItem>>,
    private val setItemActive: suspend (id: Long, isActive: Boolean) -> Unit,
    private val deleteItem: suspend (id: Long) -> Unit,
    private val deleteUnusedItems: (suspend () -> Unit)? = null,
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val showInactive = MutableStateFlow(false)

    val uiState: StateFlow<SimpleEntityListUiState> = combine(
        itemsFlow,
        searchQuery,
        showInactive,
    ) { allItems, query, includeInactive ->
        val inactiveCount = allItems.count { !it.isActive }
        val unusedCount = allItems.count { it.transactionCount == 0 && it.budgetCount == 0 }
        val visibleByStatus = if (includeInactive) {
            allItems
        } else {
            allItems.filter { it.isActive }
        }
        val filtered = FuzzySearchMatcher.filterAndRank(
            items = visibleByStatus,
            query = query,
            primaryText = { it.title },
            secondaryText = { it.searchKeywords },
        )
        SimpleEntityListUiState(
            isLoading = false,
            items = filtered,
            totalCount = allItems.size,
            inactiveCount = inactiveCount,
            unusedCount = unusedCount,
            showInactive = includeInactive,
            searchQuery = query,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SimpleEntityListUiState(),
    )

    fun onSearchQueryChanged(query: String) {
        searchQuery.value = query
    }

    fun onToggleShowInactive() {
        showInactive.value = !showInactive.value
    }

    fun setActive(id: Long, isActive: Boolean) {
        viewModelScope.launch {
            setItemActive(id, isActive)
        }
    }

    fun delete(id: Long) {
        viewModelScope.launch {
            deleteItem(id)
        }
    }

    fun deleteUnused() {
        val action = deleteUnusedItems ?: return
        viewModelScope.launch {
            action()
        }
    }
}

@Composable
internal fun SimpleEntityListScreen(
    viewModel: BaseSimpleEntityListViewModel,
    config: SimpleEntityListConfig,
    onNavigateBack: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (Long) -> Unit,
    onViewTransactions: (Long, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    SimpleEntityListScreenContent(
        uiState = uiState,
        config = config,
        onNavigateBack = onNavigateBack,
        onSearchQueryChanged = viewModel::onSearchQueryChanged,
        onToggleShowInactive = viewModel::onToggleShowInactive,
        onAdd = onAdd,
        onEdit = onEdit,
        onViewTransactions = onViewTransactions,
        onSetActive = viewModel::setActive,
        onDelete = viewModel::delete,
        onCleanupUnused = if (config.cleanupConfig != null) viewModel::deleteUnused else null,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SimpleEntityListScreenContent(
    uiState: SimpleEntityListUiState,
    config: SimpleEntityListConfig,
    onNavigateBack: () -> Unit,
    onSearchQueryChanged: (String) -> Unit,
    onToggleShowInactive: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (Long) -> Unit,
    onViewTransactions: (Long, String) -> Unit,
    onSetActive: (Long, Boolean) -> Unit,
    onDelete: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onCleanupUnused: (() -> Unit)? = null,
) {
    val listState = rememberLazyListState()
    val bottomBarVisibility = rememberScrollAwareVisibilityState(listState = listState)

    var selectedForSheet by remember { mutableStateOf<SimpleEntityListItem?>(null) }
    var pendingDelete by remember { mutableStateOf<SimpleEntityListItem?>(null) }
    var pendingCleanup by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            navigationIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.entities_navigate_back),
                    )
                }
            },
            title = {
                Text(
                    text = stringResource(config.titleRes),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            actions = {
                val cleanupConfig = config.cleanupConfig
                if (cleanupConfig != null && onCleanupUnused != null && !uiState.isLoading && uiState.unusedCount > 0) {
                    IconButton(onClick = { pendingCleanup = true }) {
                        Icon(
                            imageVector = Icons.Default.CleaningServices,
                            contentDescription = stringResource(cleanupConfig.actionContentDescriptionRes),
                        )
                    }
                }
            },
            windowInsets = WindowInsets(0),
        )

        HorizontalDivider(
            thickness = Dp.Hairline,
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        if (!uiState.isLoading && uiState.totalCount > 0) {
            PickerSearchField(
                query = uiState.searchQuery,
                onQueryChange = onSearchQueryChanged,
                placeholder = stringResource(config.searchPlaceholderRes),
            )
            if (uiState.inactiveCount > 0) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilterChip(
                        selected = uiState.showInactive,
                        onClick = onToggleShowInactive,
                        label = {
                            Text(
                                text = stringResource(
                                    config.showInactiveRes,
                                    uiState.inactiveCount,
                                ),
                            )
                        },
                        leadingIcon = if (uiState.showInactive) {
                            {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(FilterChipDefaults.IconSize),
                                )
                            }
                        } else {
                            null
                        },
                    )
                }
            }
            HorizontalDivider(
                thickness = Dp.Hairline,
                color = MaterialTheme.colorScheme.outlineVariant,
            )
        }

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
                uiState.totalCount == 0 -> {
                    EmptyStatePlaceholder(
                        icon = config.icon,
                        title = stringResource(config.emptyTitleRes),
                        subtitle = stringResource(config.emptySubtitleRes),
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                uiState.items.isEmpty() && uiState.searchQuery.isNotBlank() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(config.searchNoMatchesRes),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                uiState.items.isEmpty() -> {
                    EmptyStatePlaceholder(
                        icon = config.icon,
                        title = stringResource(config.emptyActiveTitleRes),
                        subtitle = stringResource(config.emptyActiveSubtitleRes),
                        modifier = Modifier.fillMaxSize(),
                        action = if (uiState.inactiveCount > 0 && !uiState.showInactive) {
                            {
                                FilledTonalButton(onClick = onToggleShowInactive) {
                                    Text(stringResource(config.showInactiveActionRes))
                                }
                            }
                        } else {
                            null
                        },
                    )
                }
                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 88.dp),
                    ) {
                        itemsIndexed(
                            items = uiState.items,
                            key = { _, item -> item.id },
                        ) { index, item ->
                            SimpleEntityListRow(
                                item = item,
                                config = config,
                                onClick = { selectedForSheet = item },
                            )
                            if (index < uiState.items.lastIndex) {
                                HorizontalDivider(
                                    thickness = Dp.Hairline,
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                )
                            }
                        }
                    }

                    LazyColumnFastScrollbar(
                        listState = listState,
                        onDraggingChanged = { dragging ->
                            if (dragging) bottomBarVisibility.hide()
                        },
                    )
                }
            }

            FloatingBottomBar(
                visible = bottomBarVisibility.isVisible,
                modifier = Modifier.align(Alignment.BottomCenter),
                trailingContent = {
                    FloatingActionButton(onClick = onAdd) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = stringResource(config.addContentDescriptionRes),
                        )
                    }
                },
            )
        }
    }

    selectedForSheet?.let { item ->
        val liveItem = uiState.items.firstOrNull { it.id == item.id } ?: item
        SimpleEntityActionsBottomSheet(
            item = liveItem,
            config = config,
            onDismiss = { selectedForSheet = null },
            onViewTransactions = {
                selectedForSheet = null
                onViewTransactions(liveItem.id, liveItem.title)
            },
            onEdit = {
                selectedForSheet = null
                onEdit(liveItem.id)
            },
            onToggleActive = {
                selectedForSheet = null
                onSetActive(liveItem.id, !liveItem.isActive)
            },
            onDelete = {
                selectedForSheet = null
                pendingDelete = liveItem
            },
        )
    }

    pendingDelete?.let { item ->
        val usageSummary = formatSimpleEntityUsageSummary(item = item, config = config)
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(config.deleteConfirmTitleRes)) },
            text = {
                Text(
                    if (usageSummary != null) {
                        stringResource(
                            config.deleteConfirmMessageUsedRes,
                            item.title,
                            usageSummary,
                        )
                    } else {
                        stringResource(
                            config.deleteConfirmMessageRes,
                            item.title,
                        )
                    },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDelete = null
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
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    val cleanupConfig = config.cleanupConfig
    if (pendingCleanup && cleanupConfig != null && onCleanupUnused != null && uiState.unusedCount > 0) {
        AlertDialog(
            onDismissRequest = { pendingCleanup = false },
            title = { Text(stringResource(cleanupConfig.confirmTitleRes)) },
            text = {
                Text(
                    pluralStringResource(
                        cleanupConfig.confirmMessagePluralRes,
                        uiState.unusedCount,
                        uiState.unusedCount,
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingCleanup = false
                        onCleanupUnused()
                    },
                ) {
                    Text(
                        text = stringResource(R.string.action_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingCleanup = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun formatSimpleEntityUsageSummary(
    item: SimpleEntityListItem,
    config: SimpleEntityListConfig,
): String? {
    val parts = buildList {
        if (item.transactionCount > 0) {
            add(
                pluralStringResource(
                    config.usageTransactionsPluralRes,
                    item.transactionCount,
                    item.transactionCount,
                ),
            )
        }
        val budgetPluralRes = config.usageBudgetsPluralRes
        if (budgetPluralRes != null && item.budgetCount > 0) {
            add(
                pluralStringResource(
                    budgetPluralRes,
                    item.budgetCount,
                    item.budgetCount,
                ),
            )
        }
    }
    return parts.takeIf(List<String>::isNotEmpty)?.joinToString(" · ")
}

@Composable
private fun SimpleEntityIconBadge(
    icon: ImageVector,
    isActive: Boolean,
    colorArgb: Int? = null,
    modifier: Modifier = Modifier,
) {
    val accent = colorArgb?.let { Color(it) }
    val containerColor = when {
        accent != null -> accent.copy(alpha = if (isActive) 0.16f else 0.10f)
        isActive -> MaterialTheme.colorScheme.surfaceVariant
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val iconTint = when {
        accent != null -> accent.copy(alpha = if (isActive) 1f else 0.6f)
        isActive -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
    }
    Box(
        modifier = modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(containerColor)
            .alpha(if (isActive) 1f else 0.7f),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun SimpleEntityListRow(
    item: SimpleEntityListItem,
    config: SimpleEntityListConfig,
    onClick: () -> Unit,
) {
    val isActive = item.isActive
    val usageText = formatSimpleEntityUsageSummary(item = item, config = config)
        ?: stringResource(config.usageNoneRes)
    val supportingText = if (!item.secondaryText.isNullOrBlank()) {
        "$usageText · ${item.secondaryText}"
    } else {
        usageText
    }

    ListItem(
        onClick = onClick,
        leadingContent = {
            SimpleEntityIconBadge(
                icon = config.icon,
                isActive = isActive,
                colorArgb = item.colorArgb,
            )
        },
        supportingContent = {
            Text(
                text = supportingText,
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = if (!isActive) {
            {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Text(
                        text = stringResource(config.inactiveBadgeRes),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
        } else {
            null
        },
    ) {
        Text(
            text = item.title,
            color = if (isActive) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SimpleEntityActionsBottomSheet(
    item: SimpleEntityListItem,
    config: SimpleEntityListConfig,
    onDismiss: () -> Unit,
    onViewTransactions: () -> Unit,
    onEdit: () -> Unit,
    onToggleActive: () -> Unit,
    onDelete: () -> Unit,
) {
    val usageText = formatSimpleEntityUsageSummary(item = item, config = config)
        ?: stringResource(config.usageNoneRes)
    val headerSubtitle = if (item.isActive) {
        usageText
    } else {
        "${stringResource(config.inactiveBadgeRes)} · $usageText"
    }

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
                SimpleEntityIconBadge(
                    icon = config.icon,
                    isActive = item.isActive,
                    colorArgb = item.colorArgb,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = headerSubtitle,
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            HorizontalDivider(
                thickness = Dp.Hairline,
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )

            SheetActionItem(
                labelRes = config.actionViewTransactionsRes,
                icon = Icons.AutoMirrored.Filled.ReceiptLong,
                onClick = onViewTransactions,
            )
            SheetActionItem(
                labelRes = config.actionEditRes,
                icon = Icons.Default.Edit,
                onClick = onEdit,
            )
            SheetActionItem(
                labelRes = if (item.isActive) {
                    config.actionDeactivateRes
                } else {
                    config.actionActivateRes
                },
                icon = if (item.isActive) {
                    Icons.Default.VisibilityOff
                } else {
                    Icons.Default.Visibility
                },
                onClick = onToggleActive,
            )

            HorizontalDivider(
                thickness = Dp.Hairline,
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.padding(vertical = 4.dp),
            )

            SheetActionItem(
                labelRes = config.actionDeleteRes,
                icon = Icons.Default.Delete,
                onClick = onDelete,
                isDestructive = true,
            )
        }
    }
}
