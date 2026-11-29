package dev.jmakovicka.fintozzi.ui.entities.impl

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.ui.common.TAG_COLOR_PALETTE
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme

private val TagListConfig = SimpleEntityListConfig(
    icon = Icons.AutoMirrored.Filled.Label,
    titleRes = R.string.tags_title,
    searchPlaceholderRes = R.string.tag_search_placeholder,
    showInactiveRes = R.string.tag_show_inactive,
    emptyTitleRes = R.string.tag_empty_title,
    emptySubtitleRes = R.string.tag_empty_subtitle,
    searchNoMatchesRes = R.string.tag_search_no_matches,
    emptyActiveTitleRes = R.string.tag_empty_active_title,
    emptyActiveSubtitleRes = R.string.tag_empty_active_subtitle,
    showInactiveActionRes = R.string.tag_show_inactive_action,
    addContentDescriptionRes = R.string.tag_add,
    deleteConfirmTitleRes = R.string.tag_delete_confirm_title,
    deleteConfirmMessageRes = R.string.tag_delete_confirm_message,
    deleteConfirmMessageUsedRes = R.string.tag_delete_confirm_message_used,
    usageNoneRes = R.string.tag_usage_none,
    usageTransactionsPluralRes = R.plurals.tag_usage_transactions,
    usageBudgetsPluralRes = R.plurals.tag_usage_budgets,
    inactiveBadgeRes = R.string.tag_inactive_badge,
    actionViewTransactionsRes = R.string.tag_action_view_transactions,
    actionEditRes = R.string.tag_action_edit,
    actionActivateRes = R.string.tag_action_activate,
    actionDeactivateRes = R.string.tag_action_deactivate,
    actionDeleteRes = R.string.tag_action_delete,
)

@Composable
internal fun TagListScreen(
    onNavigateBack: () -> Unit,
    onAddTag: () -> Unit,
    onEditTag: (TagId) -> Unit,
    onViewTransactions: (TagId, String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TagListViewModel = hiltViewModel(),
) {
    SimpleEntityListScreen(
        viewModel = viewModel,
        config = TagListConfig,
        onNavigateBack = onNavigateBack,
        onAdd = onAddTag,
        onEdit = { id -> onEditTag(TagId(id)) },
        onViewTransactions = { id, title -> onViewTransactions(TagId(id), title) },
        modifier = modifier,
    )
}

private val PREVIEW_TAGS: List<SimpleEntityListItem> = listOf(
    SimpleEntityListItem(
        id = 1,
        title = "Home Renovation",
        isActive = true,
        transactionCount = 18,
        budgetCount = 2,
        colorArgb = TAG_COLOR_PALETTE[5],
    ),
    SimpleEntityListItem(
        id = 2,
        title = "Summer Trip",
        isActive = true,
        transactionCount = 5,
        budgetCount = 0,
        colorArgb = TAG_COLOR_PALETTE[3],
    ),
    SimpleEntityListItem(
        id = 3,
        title = "Reimbursable",
        isActive = true,
        transactionCount = 3,
        budgetCount = 0,
        colorArgb = null,
    ),
    SimpleEntityListItem(
        id = 4,
        title = "2024 Taxes",
        isActive = false,
        transactionCount = 0,
        budgetCount = 0,
        colorArgb = TAG_COLOR_PALETTE[0],
    ),
)

@Preview(showBackground = true)
@Composable
private fun TagListScreenPreview() {
    FintozziTheme {
        Surface {
            SimpleEntityListScreenContent(
                uiState = SimpleEntityListUiState(
                    isLoading = false,
                    items = PREVIEW_TAGS,
                    totalCount = PREVIEW_TAGS.size,
                    inactiveCount = 1,
                    showInactive = true,
                ),
                config = TagListConfig,
                onNavigateBack = {},
                onSearchQueryChanged = {},
                onToggleShowInactive = {},
                onAdd = {},
                onEdit = {},
                onViewTransactions = { _, _ -> },
                onSetActive = { _, _ -> },
                onDelete = {},
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun TagListEmptyPreview() {
    FintozziTheme {
        Surface {
            SimpleEntityListScreenContent(
                uiState = SimpleEntityListUiState(
                    isLoading = false,
                    items = emptyList(),
                    totalCount = 0,
                ),
                config = TagListConfig,
                onNavigateBack = {},
                onSearchQueryChanged = {},
                onToggleShowInactive = {},
                onAdd = {},
                onEdit = {},
                onViewTransactions = { _, _ -> },
                onSetActive = { _, _ -> },
                onDelete = {},
            )
        }
    }
}
