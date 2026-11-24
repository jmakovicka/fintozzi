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
import androidx.compose.material.icons.filled.Person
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
import dev.jmakovicka.fintozzi.db.dao.PayeeWithUsage
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.ui.common.EmptyStatePlaceholder
import dev.jmakovicka.fintozzi.ui.common.ExpandedModalBottomSheet
import dev.jmakovicka.fintozzi.ui.common.FloatingBottomBar
import dev.jmakovicka.fintozzi.ui.common.PickerSearchField
import dev.jmakovicka.fintozzi.ui.common.SheetActionItem
import dev.jmakovicka.fintozzi.ui.common.rememberScrollAwareVisibilityState
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme

@Composable
internal fun PayeeListScreen(
    onNavigateBack: () -> Unit,
    onAddPayee: () -> Unit,
    onEditPayee: (PayeeId) -> Unit,
    onViewTransactions: (PayeeId, String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PayeeListViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    PayeeListScreenContent(
        uiState = uiState,
        onNavigateBack = onNavigateBack,
        onSearchQueryChanged = viewModel::onSearchQueryChanged,
        onToggleShowInactive = viewModel::onToggleShowInactive,
        onAddPayee = onAddPayee,
        onEditPayee = onEditPayee,
        onViewTransactions = onViewTransactions,
        onSetPayeeActive = viewModel::setPayeeActive,
        onDeletePayee = viewModel::deletePayee,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PayeeListScreenContent(
    uiState: PayeeListUiState,
    onNavigateBack: () -> Unit,
    onSearchQueryChanged: (String) -> Unit,
    onToggleShowInactive: () -> Unit,
    onAddPayee: () -> Unit,
    onEditPayee: (PayeeId) -> Unit,
    onViewTransactions: (PayeeId, String) -> Unit,
    onSetPayeeActive: (PayeeId, Boolean) -> Unit,
    onDeletePayee: (PayeeId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val bottomBarVisibility = rememberScrollAwareVisibilityState(listState = listState)

    var selectedForSheet by remember { mutableStateOf<PayeeWithUsage?>(null) }
    var pendingDelete by remember { mutableStateOf<PayeeWithUsage?>(null) }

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
                    text = stringResource(R.string.payees_title),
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
                placeholder = stringResource(R.string.payee_search_placeholder),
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
                                    R.string.payee_show_inactive,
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
                        icon = Icons.Default.Person,
                        title = stringResource(R.string.payee_empty_title),
                        subtitle = stringResource(R.string.payee_empty_subtitle),
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                uiState.payees.isEmpty() && uiState.searchQuery.isNotBlank() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.payee_search_no_matches),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                uiState.payees.isEmpty() -> {
                    EmptyStatePlaceholder(
                        icon = Icons.Default.Person,
                        title = stringResource(R.string.payee_empty_active_title),
                        subtitle = stringResource(R.string.payee_empty_active_subtitle),
                        modifier = Modifier.fillMaxSize(),
                        action = if (uiState.inactiveCount > 0 && !uiState.showInactive) {
                            {
                                FilledTonalButton(onClick = onToggleShowInactive) {
                                    Text(stringResource(R.string.payee_show_inactive_action))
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
                            items = uiState.payees,
                            key = { _, item -> item.payee.id.value },
                        ) { index, item ->
                            PayeeListRow(
                                item = item,
                                onClick = { selectedForSheet = item },
                            )
                            if (index < uiState.payees.lastIndex) {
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
                    FloatingActionButton(onClick = onAddPayee) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = stringResource(R.string.payee_add),
                        )
                    }
                },
            )
        }
    }

    selectedForSheet?.let { item ->
        val liveItem = uiState.payees.firstOrNull { it.payee.id == item.payee.id } ?: item
        PayeeActionsBottomSheet(
            item = liveItem,
            onDismiss = { selectedForSheet = null },
            onViewTransactions = {
                selectedForSheet = null
                onViewTransactions(liveItem.payee.id, liveItem.payee.displayTitle())
            },
            onEdit = {
                selectedForSheet = null
                onEditPayee(liveItem.payee.id)
            },
            onToggleActive = {
                selectedForSheet = null
                onSetPayeeActive(liveItem.payee.id, !liveItem.payee.isActive)
            },
            onDelete = {
                selectedForSheet = null
                pendingDelete = liveItem
            },
        )
    }

    pendingDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.payee_delete_confirm_title)) },
            text = {
                Text(
                    if (item.transactionCount > 0) {
                        val txText = pluralStringResource(
                            R.plurals.payee_usage_transactions,
                            item.transactionCount,
                            item.transactionCount,
                        )
                        stringResource(
                            R.string.payee_delete_confirm_message_used,
                            item.payee.displayTitle(),
                            txText,
                        )
                    } else {
                        stringResource(
                            R.string.payee_delete_confirm_message,
                            item.payee.displayTitle(),
                        )
                    },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDelete = null
                        onDeletePayee(item.payee.id)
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
private fun PayeeIconBadge(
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
            imageVector = Icons.Default.Person,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun PayeeListRow(
    item: PayeeWithUsage,
    onClick: () -> Unit,
) {
    val payee = item.payee
    val isActive = payee.isActive
    val usageText = if (item.transactionCount > 0) {
        pluralStringResource(
            R.plurals.payee_usage_transactions,
            item.transactionCount,
            item.transactionCount,
        )
    } else {
        stringResource(R.string.payee_usage_none)
    }

    ListItem(
        onClick = onClick,
        leadingContent = {
            PayeeIconBadge(isActive = isActive)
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
                        text = stringResource(R.string.payee_inactive_badge),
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
            text = payee.displayTitle(),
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
private fun PayeeActionsBottomSheet(
    item: PayeeWithUsage,
    onDismiss: () -> Unit,
    onViewTransactions: () -> Unit,
    onEdit: () -> Unit,
    onToggleActive: () -> Unit,
    onDelete: () -> Unit,
) {
    val payee = item.payee
    val usageText = if (item.transactionCount > 0) {
        pluralStringResource(
            R.plurals.payee_usage_transactions,
            item.transactionCount,
            item.transactionCount,
        )
    } else {
        stringResource(R.string.payee_usage_none)
    }
    val headerSubtitle = if (payee.isActive) {
        usageText
    } else {
        "${stringResource(R.string.payee_inactive_badge)} · $usageText"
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
                PayeeIconBadge(isActive = payee.isActive)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = payee.displayTitle(),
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
                labelRes = R.string.payee_action_view_transactions,
                icon = Icons.AutoMirrored.Filled.ReceiptLong,
                onClick = onViewTransactions,
            )
            SheetActionItem(
                labelRes = R.string.payee_action_edit,
                icon = Icons.Default.Edit,
                onClick = onEdit,
            )
            SheetActionItem(
                labelRes = if (payee.isActive) {
                    R.string.payee_action_deactivate
                } else {
                    R.string.payee_action_activate
                },
                icon = if (payee.isActive) {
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
                labelRes = R.string.payee_action_delete,
                icon = Icons.Default.Delete,
                onClick = onDelete,
                isDestructive = true,
            )
        }
    }
}

private val PREVIEW_PAYEES: List<PayeeWithUsage> = listOf(
    PayeeWithUsage(
        payee = Payee(id = PayeeId(1), title = "Albert", updateDatetime = null, isActive = true),
        transactionCount = 24,
    ),
    PayeeWithUsage(
        payee = Payee(id = PayeeId(2), title = "City Coffee", updateDatetime = null, isActive = true),
        transactionCount = 1,
    ),
    PayeeWithUsage(
        payee = Payee(id = PayeeId(3), title = "Old Landlord", updateDatetime = null, isActive = false),
        transactionCount = 0,
    ),
)

@Preview(showBackground = true)
@Composable
private fun PayeeListScreenPreview() {
    FintozziTheme {
        Surface {
            PayeeListScreenContent(
                uiState = PayeeListUiState(
                    isLoading = false,
                    payees = PREVIEW_PAYEES,
                    totalCount = PREVIEW_PAYEES.size,
                    inactiveCount = 1,
                    showInactive = true,
                ),
                onNavigateBack = {},
                onSearchQueryChanged = {},
                onToggleShowInactive = {},
                onAddPayee = {},
                onEditPayee = {},
                onViewTransactions = { _, _ -> },
                onSetPayeeActive = { _, _ -> },
                onDeletePayee = {},
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun PayeeListEmptyPreview() {
    FintozziTheme {
        Surface {
            PayeeListScreenContent(
                uiState = PayeeListUiState(
                    isLoading = false,
                    payees = emptyList(),
                    totalCount = 0,
                ),
                onNavigateBack = {},
                onSearchQueryChanged = {},
                onToggleShowInactive = {},
                onAddPayee = {},
                onEditPayee = {},
                onViewTransactions = { _, _ -> },
                onSetPayeeActive = { _, _ -> },
                onDeletePayee = {},
            )
        }
    }
}
