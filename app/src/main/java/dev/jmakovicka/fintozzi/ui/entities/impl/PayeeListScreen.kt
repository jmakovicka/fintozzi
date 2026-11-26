package dev.jmakovicka.fintozzi.ui.entities.impl

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme

private val PayeeListConfig = SimpleEntityListConfig(
    icon = Icons.Default.Person,
    titleRes = R.string.payees_title,
    searchPlaceholderRes = R.string.payee_search_placeholder,
    showInactiveRes = R.string.payee_show_inactive,
    emptyTitleRes = R.string.payee_empty_title,
    emptySubtitleRes = R.string.payee_empty_subtitle,
    searchNoMatchesRes = R.string.payee_search_no_matches,
    emptyActiveTitleRes = R.string.payee_empty_active_title,
    emptyActiveSubtitleRes = R.string.payee_empty_active_subtitle,
    showInactiveActionRes = R.string.payee_show_inactive_action,
    addContentDescriptionRes = R.string.payee_add,
    deleteConfirmTitleRes = R.string.payee_delete_confirm_title,
    deleteConfirmMessageRes = R.string.payee_delete_confirm_message,
    deleteConfirmMessageUsedRes = R.string.payee_delete_confirm_message_used,
    usageNoneRes = R.string.payee_usage_none,
    usageTransactionsPluralRes = R.plurals.payee_usage_transactions,
    inactiveBadgeRes = R.string.payee_inactive_badge,
    actionViewTransactionsRes = R.string.payee_action_view_transactions,
    actionEditRes = R.string.payee_action_edit,
    actionActivateRes = R.string.payee_action_activate,
    actionDeactivateRes = R.string.payee_action_deactivate,
    actionDeleteRes = R.string.payee_action_delete,
    cleanupConfig = SimpleEntityCleanupConfig(
        actionContentDescriptionRes = R.string.payee_cleanup_unused,
        confirmTitleRes = R.string.payee_cleanup_confirm_title,
        confirmMessagePluralRes = R.plurals.payee_cleanup_confirm_message,
    ),
)

@Composable
internal fun PayeeListScreen(
    onNavigateBack: () -> Unit,
    onAddPayee: () -> Unit,
    onEditPayee: (PayeeId) -> Unit,
    onViewTransactions: (PayeeId, String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PayeeListViewModel = hiltViewModel(),
) {
    SimpleEntityListScreen(
        viewModel = viewModel,
        config = PayeeListConfig,
        onNavigateBack = onNavigateBack,
        onAdd = onAddPayee,
        onEdit = { id -> onEditPayee(PayeeId(id)) },
        onViewTransactions = { id, title -> onViewTransactions(PayeeId(id), title) },
        modifier = modifier,
    )
}

private val PREVIEW_PAYEES: List<SimpleEntityListItem> = listOf(
    SimpleEntityListItem(id = 1, title = "Albert", isActive = true, transactionCount = 24),
    SimpleEntityListItem(id = 2, title = "City Coffee", isActive = true, transactionCount = 1),
    SimpleEntityListItem(id = 3, title = "Old Landlord", isActive = false, transactionCount = 0),
)

@Preview(showBackground = true)
@Composable
private fun PayeeListScreenPreview() {
    FintozziTheme {
        Surface {
            SimpleEntityListScreenContent(
                uiState = SimpleEntityListUiState(
                    isLoading = false,
                    items = PREVIEW_PAYEES,
                    totalCount = PREVIEW_PAYEES.size,
                    inactiveCount = 1,
                    unusedCount = 1,
                    showInactive = true,
                ),
                config = PayeeListConfig,
                onNavigateBack = {},
                onSearchQueryChanged = {},
                onToggleShowInactive = {},
                onAdd = {},
                onEdit = {},
                onViewTransactions = { _, _ -> },
                onSetActive = { _, _ -> },
                onDelete = {},
                onCleanupUnused = {},
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun PayeeListEmptyPreview() {
    FintozziTheme {
        Surface {
            SimpleEntityListScreenContent(
                uiState = SimpleEntityListUiState(
                    isLoading = false,
                    items = emptyList(),
                    totalCount = 0,
                ),
                config = PayeeListConfig,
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
