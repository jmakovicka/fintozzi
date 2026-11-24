package dev.jmakovicka.fintozzi.ui.entities.impl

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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.db.dao.ProjectWithUsage
import dev.jmakovicka.fintozzi.db.entities.Project
import dev.jmakovicka.fintozzi.db.entities.ProjectId
import dev.jmakovicka.fintozzi.ui.common.EmptyStatePlaceholder
import dev.jmakovicka.fintozzi.ui.common.ExpandedModalBottomSheet
import dev.jmakovicka.fintozzi.ui.common.FloatingBottomBar
import dev.jmakovicka.fintozzi.ui.common.PickerSearchField
import dev.jmakovicka.fintozzi.ui.common.SheetActionItem
import dev.jmakovicka.fintozzi.ui.common.rememberScrollAwareVisibilityState
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme

@Composable
internal fun ProjectListScreen(
    onNavigateBack: () -> Unit,
    onAddProject: () -> Unit,
    onEditProject: (ProjectId) -> Unit,
    onViewTransactions: (ProjectId, String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ProjectListViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    ProjectListScreenContent(
        uiState = uiState,
        onNavigateBack = onNavigateBack,
        onSearchQueryChanged = viewModel::onSearchQueryChanged,
        onToggleShowInactive = viewModel::onToggleShowInactive,
        onAddProject = onAddProject,
        onEditProject = onEditProject,
        onViewTransactions = onViewTransactions,
        onSetProjectActive = viewModel::setProjectActive,
        onDeleteProject = viewModel::deleteProject,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProjectListScreenContent(
    uiState: ProjectListUiState,
    onNavigateBack: () -> Unit,
    onSearchQueryChanged: (String) -> Unit,
    onToggleShowInactive: () -> Unit,
    onAddProject: () -> Unit,
    onEditProject: (ProjectId) -> Unit,
    onViewTransactions: (ProjectId, String) -> Unit,
    onSetProjectActive: (ProjectId, Boolean) -> Unit,
    onDeleteProject: (ProjectId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val bottomBarVisibility = rememberScrollAwareVisibilityState(listState = listState)

    var selectedForSheet by remember { mutableStateOf<ProjectWithUsage?>(null) }
    var pendingDelete by remember { mutableStateOf<ProjectWithUsage?>(null) }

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
                    text = stringResource(R.string.projects_title),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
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
                placeholder = stringResource(R.string.project_search_placeholder),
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
                                    R.string.project_show_inactive,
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
                        icon = Icons.Default.Folder,
                        title = stringResource(R.string.project_empty_title),
                        subtitle = stringResource(R.string.project_empty_subtitle),
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                uiState.projects.isEmpty() && uiState.searchQuery.isNotBlank() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.project_search_no_matches),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                uiState.projects.isEmpty() -> {
                    EmptyStatePlaceholder(
                        icon = Icons.Default.Folder,
                        title = stringResource(R.string.project_empty_active_title),
                        subtitle = stringResource(R.string.project_empty_active_subtitle),
                        modifier = Modifier.fillMaxSize(),
                        action = if (uiState.inactiveCount > 0 && !uiState.showInactive) {
                            {
                                FilledTonalButton(onClick = onToggleShowInactive) {
                                    Text(stringResource(R.string.project_show_inactive_action))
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
                            items = uiState.projects,
                            key = { _, item -> item.project.id.value },
                        ) { index, item ->
                            ProjectListRow(
                                item = item,
                                onClick = { selectedForSheet = item },
                            )
                            if (index < uiState.projects.lastIndex) {
                                HorizontalDivider(
                                    thickness = Dp.Hairline,
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                )
                            }
                        }
                    }
                }
            }

            FloatingBottomBar(
                visible = bottomBarVisibility.isVisible,
                modifier = Modifier.align(Alignment.BottomCenter),
                trailingContent = {
                    FloatingActionButton(onClick = onAddProject) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = stringResource(R.string.project_add),
                        )
                    }
                },
            )
        }
    }

    selectedForSheet?.let { item ->
        val liveItem = uiState.projects.firstOrNull { it.project.id == item.project.id } ?: item
        ProjectActionsBottomSheet(
            item = liveItem,
            onDismiss = { selectedForSheet = null },
            onViewTransactions = {
                selectedForSheet = null
                onViewTransactions(liveItem.project.id, liveItem.project.displayTitle())
            },
            onEdit = {
                selectedForSheet = null
                onEditProject(liveItem.project.id)
            },
            onToggleActive = {
                selectedForSheet = null
                onSetProjectActive(liveItem.project.id, !liveItem.project.isActive)
            },
            onDelete = {
                selectedForSheet = null
                pendingDelete = liveItem
            },
        )
    }

    pendingDelete?.let { item ->
        val usageSummary = formatProjectUsageSummary(
            transactionCount = item.transactionCount,
            budgetCount = item.budgetCount,
        )
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.project_delete_confirm_title)) },
            text = {
                Text(
                    if (usageSummary != null) {
                        stringResource(
                            R.string.project_delete_confirm_message_used,
                            item.project.displayTitle(),
                            usageSummary,
                        )
                    } else {
                        stringResource(
                            R.string.project_delete_confirm_message,
                            item.project.displayTitle(),
                        )
                    },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDelete = null
                        onDeleteProject(item.project.id)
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
}

@Composable
private fun formatProjectUsageSummary(
    transactionCount: Int,
    budgetCount: Int,
): String? {
    val parts = buildList {
        if (transactionCount > 0) {
            add(
                pluralStringResource(
                    R.plurals.project_usage_transactions,
                    transactionCount,
                    transactionCount,
                ),
            )
        }
        if (budgetCount > 0) {
            add(
                pluralStringResource(
                    R.plurals.project_usage_budgets,
                    budgetCount,
                    budgetCount,
                ),
            )
        }
    }
    return parts.takeIf(List<String>::isNotEmpty)?.joinToString(" · ")
}

@Composable
private fun ProjectIconBadge(
    isActive: Boolean,
    modifier: Modifier = Modifier,
) {
    val containerColor = if (isActive) {
        MaterialTheme.colorScheme.surfaceVariant
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val iconTint = if (isActive) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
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
            imageVector = Icons.Default.Folder,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun ProjectListRow(
    item: ProjectWithUsage,
    onClick: () -> Unit,
) {
    val project = item.project
    val isActive = project.isActive
    val usageText = formatProjectUsageSummary(
        transactionCount = item.transactionCount,
        budgetCount = item.budgetCount,
    ) ?: stringResource(R.string.project_usage_none)

    ListItem(
        onClick = onClick,
        leadingContent = {
            ProjectIconBadge(isActive = isActive)
        },
        supportingContent = {
            Text(
                text = usageText,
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
                        text = stringResource(R.string.project_inactive_badge),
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
            text = project.displayTitle(),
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
private fun ProjectActionsBottomSheet(
    item: ProjectWithUsage,
    onDismiss: () -> Unit,
    onViewTransactions: () -> Unit,
    onEdit: () -> Unit,
    onToggleActive: () -> Unit,
    onDelete: () -> Unit,
) {
    val project = item.project
    val usageText = formatProjectUsageSummary(
        transactionCount = item.transactionCount,
        budgetCount = item.budgetCount,
    ) ?: stringResource(R.string.project_usage_none)
    val headerSubtitle = if (project.isActive) {
        usageText
    } else {
        "${stringResource(R.string.project_inactive_badge)} · $usageText"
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
                ProjectIconBadge(isActive = project.isActive)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = project.displayTitle(),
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
                labelRes = R.string.project_action_view_transactions,
                icon = Icons.AutoMirrored.Filled.ReceiptLong,
                onClick = onViewTransactions,
            )
            SheetActionItem(
                labelRes = R.string.project_action_edit,
                icon = Icons.Default.Edit,
                onClick = onEdit,
            )
            SheetActionItem(
                labelRes = if (project.isActive) {
                    R.string.project_action_deactivate
                } else {
                    R.string.project_action_activate
                },
                icon = if (project.isActive) {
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
                labelRes = R.string.project_action_delete,
                icon = Icons.Default.Delete,
                onClick = onDelete,
                isDestructive = true,
            )
        }
    }
}

private val PREVIEW_PROJECTS: List<ProjectWithUsage> = listOf(
    ProjectWithUsage(
        project = Project(id = ProjectId(1), title = "Home Renovation", isActive = true, updateDatetime = null),
        transactionCount = 18,
        budgetCount = 2,
    ),
    ProjectWithUsage(
        project = Project(id = ProjectId(2), title = "Summer Trip", isActive = true, updateDatetime = null),
        transactionCount = 5,
        budgetCount = 0,
    ),
    ProjectWithUsage(
        project = Project(id = ProjectId(3), title = "2024 Taxes", isActive = false, updateDatetime = null),
        transactionCount = 0,
        budgetCount = 0,
    ),
)

@Preview(showBackground = true)
@Composable
private fun ProjectListScreenPreview() {
    FintozziTheme {
        Surface {
            ProjectListScreenContent(
                uiState = ProjectListUiState(
                    isLoading = false,
                    projects = PREVIEW_PROJECTS,
                    totalCount = PREVIEW_PROJECTS.size,
                    inactiveCount = 1,
                    showInactive = true,
                ),
                onNavigateBack = {},
                onSearchQueryChanged = {},
                onToggleShowInactive = {},
                onAddProject = {},
                onEditProject = {},
                onViewTransactions = { _, _ -> },
                onSetProjectActive = { _, _ -> },
                onDeleteProject = {},
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ProjectListEmptyPreview() {
    FintozziTheme {
        Surface {
            ProjectListScreenContent(
                uiState = ProjectListUiState(
                    isLoading = false,
                    projects = emptyList(),
                    totalCount = 0,
                ),
                onNavigateBack = {},
                onSearchQueryChanged = {},
                onToggleShowInactive = {},
                onAddProject = {},
                onEditProject = {},
                onViewTransactions = { _, _ -> },
                onSetProjectActive = { _, _ -> },
                onDeleteProject = {},
            )
        }
    }
}
