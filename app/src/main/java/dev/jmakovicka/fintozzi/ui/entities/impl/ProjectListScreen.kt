package dev.jmakovicka.fintozzi.ui.entities.impl

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.db.entities.ProjectId
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme

private val ProjectListConfig = SimpleEntityListConfig(
    icon = Icons.Default.Folder,
    titleRes = R.string.projects_title,
    searchPlaceholderRes = R.string.project_search_placeholder,
    showInactiveRes = R.string.project_show_inactive,
    emptyTitleRes = R.string.project_empty_title,
    emptySubtitleRes = R.string.project_empty_subtitle,
    searchNoMatchesRes = R.string.project_search_no_matches,
    emptyActiveTitleRes = R.string.project_empty_active_title,
    emptyActiveSubtitleRes = R.string.project_empty_active_subtitle,
    showInactiveActionRes = R.string.project_show_inactive_action,
    addContentDescriptionRes = R.string.project_add,
    deleteConfirmTitleRes = R.string.project_delete_confirm_title,
    deleteConfirmMessageRes = R.string.project_delete_confirm_message,
    deleteConfirmMessageUsedRes = R.string.project_delete_confirm_message_used,
    usageNoneRes = R.string.project_usage_none,
    usageTransactionsPluralRes = R.plurals.project_usage_transactions,
    usageBudgetsPluralRes = R.plurals.project_usage_budgets,
    inactiveBadgeRes = R.string.project_inactive_badge,
    actionViewTransactionsRes = R.string.project_action_view_transactions,
    actionEditRes = R.string.project_action_edit,
    actionActivateRes = R.string.project_action_activate,
    actionDeactivateRes = R.string.project_action_deactivate,
    actionDeleteRes = R.string.project_action_delete,
)

@Composable
internal fun ProjectListScreen(
    onNavigateBack: () -> Unit,
    onAddProject: () -> Unit,
    onEditProject: (ProjectId) -> Unit,
    onViewTransactions: (ProjectId, String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ProjectListViewModel = hiltViewModel(),
) {
    SimpleEntityListScreen(
        viewModel = viewModel,
        config = ProjectListConfig,
        onNavigateBack = onNavigateBack,
        onAdd = onAddProject,
        onEdit = { id -> onEditProject(ProjectId(id)) },
        onViewTransactions = { id, title -> onViewTransactions(ProjectId(id), title) },
        modifier = modifier,
    )
}

private val PREVIEW_PROJECTS: List<SimpleEntityListItem> = listOf(
    SimpleEntityListItem(id = 1, title = "Home Renovation", isActive = true, transactionCount = 18, budgetCount = 2),
    SimpleEntityListItem(id = 2, title = "Summer Trip", isActive = true, transactionCount = 5, budgetCount = 0),
    SimpleEntityListItem(id = 3, title = "2024 Taxes", isActive = false, transactionCount = 0, budgetCount = 0),
)

@Preview(showBackground = true)
@Composable
private fun ProjectListScreenPreview() {
    FintozziTheme {
        Surface {
            SimpleEntityListScreenContent(
                uiState = SimpleEntityListUiState(
                    isLoading = false,
                    items = PREVIEW_PROJECTS,
                    totalCount = PREVIEW_PROJECTS.size,
                    inactiveCount = 1,
                    showInactive = true,
                ),
                config = ProjectListConfig,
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
private fun ProjectListEmptyPreview() {
    FintozziTheme {
        Surface {
            SimpleEntityListScreenContent(
                uiState = SimpleEntityListUiState(
                    isLoading = false,
                    items = emptyList(),
                    totalCount = 0,
                ),
                config = ProjectListConfig,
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
