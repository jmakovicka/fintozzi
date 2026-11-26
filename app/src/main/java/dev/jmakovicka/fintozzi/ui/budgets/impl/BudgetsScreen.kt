package dev.jmakovicka.fintozzi.ui.budgets.impl

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.blotter.BlotterPeriod
import dev.jmakovicka.fintozzi.data.blotter.PeriodPreset
import dev.jmakovicka.fintozzi.data.budget.BudgetSortOrder
import dev.jmakovicka.fintozzi.db.entities.BudgetId
import dev.jmakovicka.fintozzi.ui.common.AmountSign
import dev.jmakovicka.fintozzi.data.setup.SetupBootstrapSnapshot
import dev.jmakovicka.fintozzi.data.setup.SetupRequirement
import dev.jmakovicka.fintozzi.ui.common.FloatingBottomBar
import dev.jmakovicka.fintozzi.ui.common.SetupBootstrapGuide
import dev.jmakovicka.fintozzi.ui.common.SetupBootstrapViewModel
import dev.jmakovicka.fintozzi.ui.common.TopBarTotalPill
import dev.jmakovicka.fintozzi.ui.common.amountColor
import dev.jmakovicka.fintozzi.ui.common.formatPeriodLabel
import dev.jmakovicka.fintozzi.ui.common.rememberScrollAwareVisibilityState
import dev.jmakovicka.fintozzi.ui.common.rememberSetupRestoreLauncher
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import dev.jmakovicka.fintozzi.ui.theme.LocalFintozziColors
import dev.jmakovicka.fintozzi.ui.theme.increaseFontSize
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.time.Instant

@Composable
internal fun BudgetsScreen(
    onBudgetClick: (BudgetId, String?) -> Unit,
    onCreateBudgetClick: () -> Unit,
    onEditBudgetClick: (BudgetId) -> Unit,
    onTotalClick: (BlotterPeriod?) -> Unit,
    onSetupCurrencies: () -> Unit,
    onSetupAccounts: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: BudgetsViewModel = hiltViewModel(),
    setupViewModel: SetupBootstrapViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val setupUiState by setupViewModel.uiState.collectAsStateWithLifecycle()
    val onRestoreBackup = rememberSetupRestoreLauncher(setupViewModel)

    BudgetsScreenContent(
        uiState = uiState,
        onBudgetClick = onBudgetClick,
        onCreateBudgetClick = onCreateBudgetClick,
        onEditBudgetClick = onEditBudgetClick,
        onTotalClick = { onTotalClick(uiState.period) },
        onSelectPeriod = viewModel::setPeriod,
        onSelectSortOrder = viewModel::setSortOrder,
        onDeleteOneEntry = viewModel::deleteBudgetOneEntry,
        onDeleteAllEntries = viewModel::deleteBudgetAllEntries,
        setupSnapshot = setupUiState.snapshot,
        isSetupLoading = setupUiState.isLoading,
        onSetupCurrencies = onSetupCurrencies,
        onSetupAccounts = onSetupAccounts,
        onRestoreBackup = onRestoreBackup,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BudgetsScreenContent(
    uiState: BudgetsListUiState,
    onBudgetClick: (BudgetId, String?) -> Unit,
    onCreateBudgetClick: () -> Unit,
    onEditBudgetClick: (BudgetId) -> Unit,
    onTotalClick: () -> Unit,
    onSelectPeriod: (BlotterPeriod?) -> Unit,
    onSelectSortOrder: (BudgetSortOrder) -> Unit,
    onDeleteOneEntry: (BudgetId) -> Unit,
    onDeleteAllEntries: (BudgetId) -> Unit,
    modifier: Modifier = Modifier,
    setupSnapshot: SetupBootstrapSnapshot = SetupBootstrapSnapshot.ALL_READY,
    isSetupLoading: Boolean = false,
    onSetupCurrencies: () -> Unit = {},
    onSetupAccounts: () -> Unit = {},
    onRestoreBackup: () -> Unit = {},
) {
    val locale = LocalLocale.current.platformLocale
    val dateFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            .withLocale(locale)
            .withZone(ZoneId.systemDefault())
    }
    val utcDateFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            .withLocale(locale)
            .withZone(ZoneOffset.UTC)
    }
    val listState = rememberLazyListState()
    val scrollVisibility = rememberScrollAwareVisibilityState(listState = listState)
    val isScrolled by remember(listState) {
        derivedStateOf { listState.canScrollBackward }
    }

    var showFilterSheet by remember { mutableStateOf(false) }
    var actionsBudget by remember { mutableStateOf<BudgetListItemUiModel?>(null) }
    var pendingDeleteBudget by remember { mutableStateOf<BudgetListItemUiModel?>(null) }

    val hasActiveFilter = uiState.period != null

    Column(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollVisibility.nestedScrollConnection),
    ) {
        TopAppBar(
            title = {
                Text(
                    text = stringResource(R.string.nav_budgets),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            actions = {
                IconButton(onClick = { showFilterSheet = true }) {
                    if (hasActiveFilter) {
                        BadgedBox(
                            badge = { Badge() },
                        ) {
                            Icon(
                                imageVector = Icons.Default.FilterList,
                                contentDescription = stringResource(R.string.budget_filter),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    } else {
                        Icon(
                            imageVector = Icons.Default.FilterList,
                            contentDescription = stringResource(R.string.budget_filter),
                        )
                    }
                }
                if (uiState.total != null) {
                    val (valueText, valueColor) = when (val total = uiState.total) {
                        is BudgetsTotalUiModel.Value -> total.formattedAmount to amountColor(total.sign)
                        BudgetsTotalUiModel.MissingRate -> {
                            stringResource(R.string.account_total_not_available) to MaterialTheme.colorScheme.error
                        }
                    }
                    TopBarTotalPill(
                        valueText = valueText,
                        valueColor = valueColor,
                        contentDescription = stringResource(R.string.budget_total_content_description),
                        onClick = onTotalClick,
                        modifier = Modifier.padding(start = 4.dp, end = 12.dp),
                    )
                }
            },
            windowInsets = WindowInsets(0),
        )

        val needsSetup = !uiState.isLoading &&
            !isSetupLoading &&
            uiState.budgets.isEmpty() &&
            !uiState.hasAnyBudgetsInDatabase &&
            !setupSnapshot.isSatisfied(SetupRequirement.ACCOUNTS)

        if (uiState.period != null && !needsSetup) {
            BudgetPeriodChipRow(
                period = uiState.period,
                dateFormatter = utcDateFormatter,
                onEditPeriod = { showFilterSheet = true },
                onClearPeriod = { onSelectPeriod(null) },
            )
        }

        if (isScrolled || (hasActiveFilter && !needsSetup)) {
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
                needsSetup -> {
                    SetupBootstrapGuide(
                        requirement = SetupRequirement.ACCOUNTS,
                        snapshot = setupSnapshot,
                        onSetupCurrencies = onSetupCurrencies,
                        onRestoreBackup = onRestoreBackup,
                        onSetupAccounts = onSetupAccounts,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                !uiState.isLoading && !isSetupLoading && uiState.budgets.isEmpty() -> {
                    EmptyBudgetsState(
                        isFiltered = uiState.hasAnyBudgetsInDatabase && uiState.period != null,
                        onClearFilter = { onSelectPeriod(null) },
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 32.dp)
                            .padding(bottom = 88.dp),
                    )
                }
                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 96.dp),
                    ) {
                        itemsIndexed(
                            items = uiState.budgets,
                            key = { _, item -> item.id.value },
                        ) { index, item ->
                            BudgetListRow(
                                item = item,
                                formattedDateRange = formatBudgetDateRange(
                                    startDate = item.startDate,
                                    endDate = item.endDate,
                                    formatter = dateFormatter,
                                ),
                                onClick = { onBudgetClick(item.id, item.title) },
                                onActionsClick = { actionsBudget = item },
                            )
                            if (index < uiState.budgets.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 68.dp, end = 16.dp),
                                    thickness = Dp.Hairline,
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                )
                            }
                        }
                    }
                }
            }

            if (!needsSetup) {
                FloatingBottomBar(
                    visible = scrollVisibility.isVisible,
                    modifier = Modifier.align(Alignment.BottomCenter),
                    trailingContent = {
                        FloatingActionButton(
                            onClick = onCreateBudgetClick,
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = stringResource(R.string.budget_create),
                            )
                        }
                    },
                )
            }
        }
    }

    if (showFilterSheet) {
        BudgetFilterBottomSheet(
            currentPeriod = uiState.period,
            currentSortOrder = uiState.sortOrder,
            onSelectPeriod = onSelectPeriod,
            onSelectSortOrder = onSelectSortOrder,
            onDismiss = { showFilterSheet = false },
        )
    }

    actionsBudget?.let { selected ->
        BudgetActionsBottomSheet(
            budget = selected,
            formattedDateRange = formatBudgetDateRange(
                startDate = selected.startDate,
                endDate = selected.endDate,
                formatter = dateFormatter,
            ),
            onDismiss = { actionsBudget = null },
            onActionClick = { action ->
                actionsBudget = null
                when (action) {
                    BudgetQuickAction.VIEW_TRANSACTIONS -> onBudgetClick(selected.id, selected.title)
                    BudgetQuickAction.EDIT -> onEditBudgetClick(selected.editTargetId)
                    BudgetQuickAction.DELETE -> pendingDeleteBudget = selected
                }
            },
        )
    }

    pendingDeleteBudget?.let { budgetToDelete ->
        DeleteBudgetDialog(
            budget = budgetToDelete,
            onDeleteOneEntry = {
                pendingDeleteBudget = null
                onDeleteOneEntry(budgetToDelete.id)
            },
            onDeleteAllEntries = {
                pendingDeleteBudget = null
                onDeleteAllEntries(budgetToDelete.id)
            },
            onDismiss = { pendingDeleteBudget = null },
        )
    }
}

@Composable
private fun BudgetPeriodChipRow(
    period: BlotterPeriod,
    dateFormatter: DateTimeFormatter,
    onEditPeriod: () -> Unit,
    onClearPeriod: () -> Unit,
) {
    val label = formatPeriodLabel(period, dateFormatter)
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "period") {
            InputChip(
                selected = true,
                onClick = onEditPeriod,
                label = {
                    Text(
                        text = label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.CalendarToday,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                trailingIcon = {
                    IconButton(
                        onClick = onClearPeriod,
                        modifier = Modifier.size(18.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.budget_show_all_periods),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                },
            )
        }
    }
}

@Composable
private fun BudgetListRow(
    item: BudgetListItemUiModel,
    formattedDateRange: String?,
    onClick: () -> Unit,
    onActionsClick: () -> Unit,
) {
    val title = item.title ?: stringResource(R.string.budget_untitled)
    val scopeLine = buildBudgetRowSubtitle(item)
    val dateCaption = buildList {
        if (item.isRecurring) add("#${item.recurNum + 1}")
        if (formattedDateRange != null) add(formattedDateRange)
    }.joinToString(" · ").takeIf(String::isNotEmpty)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onActionsClick,
            )
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BudgetTypeIconBadge(
                isSaving = item.isSaving,
                isOverBudget = item.isOverBudget,
                isGoalReached = item.isGoalReached,
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (dateCaption != null) {
                    Text(
                        text = dateCaption,
                        style = MaterialTheme.typography.labelSmall.increaseFontSize(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall.increaseFontSize(),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = scopeLine,
                            style = MaterialTheme.typography.bodySmall.increaseFontSize(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        Text(
                            text = item.formattedBalanceAmount,
                            style = MaterialTheme.typography.titleSmall.increaseFontSize().copy(
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum",
                            ),
                            color = amountColor(item.balanceSign),
                            maxLines = 1,
                            softWrap = false,
                        )
                        Text(
                            text = "${item.formattedSpentAmount} / ${item.formattedTargetAmount}",
                            style = MaterialTheme.typography.bodySmall.increaseFontSize().copy(
                                fontFeatureSettings = "tnum",
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }

            IconButton(
                onClick = onActionsClick,
                modifier = Modifier.padding(start = 2.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = stringResource(R.string.budget_more_actions),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        BudgetProgressBar(
            progress = item.progress,
            isSaving = item.isSaving,
            isOverBudget = item.isOverBudget,
            isGoalReached = item.isGoalReached,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 52.dp, end = 12.dp),
        )
    }
}

@Composable
internal fun BudgetTypeIconBadge(
    isSaving: Boolean,
    isOverBudget: Boolean,
    isGoalReached: Boolean,
    modifier: Modifier = Modifier,
) {
    val containerColor = when {
        isOverBudget -> MaterialTheme.colorScheme.errorContainer
        isGoalReached -> MaterialTheme.colorScheme.primaryContainer
        isSaving -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.secondaryContainer
    }
    val iconColor = when {
        isOverBudget -> MaterialTheme.colorScheme.onErrorContainer
        isGoalReached -> MaterialTheme.colorScheme.onPrimaryContainer
        isSaving -> MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.onSecondaryContainer
    }

    Box(modifier = modifier.size(40.dp)) {
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(containerColor),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (isSaving) Icons.Default.Savings else Icons.Default.PieChart,
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
internal fun BudgetProgressBar(
    progress: Float,
    isSaving: Boolean,
    isOverBudget: Boolean,
    isGoalReached: Boolean,
    modifier: Modifier = Modifier,
) {
    val indicatorColor = when {
        isOverBudget -> MaterialTheme.colorScheme.error
        isGoalReached -> LocalFintozziColors.current.positiveAmount
        isSaving -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }
    val trackColor = if (isOverBudget) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val displayProgress = if (isOverBudget) 1f else progress

    LinearProgressIndicator(
        progress = { displayProgress },
        modifier = modifier
            .height(4.dp)
            .clip(CircleShape),
        color = indicatorColor,
        trackColor = trackColor,
        strokeCap = StrokeCap.Round,
        drawStopIndicator = {},
    )
}

@Composable
private fun DeleteBudgetDialog(
    budget: BudgetListItemUiModel,
    onDeleteOneEntry: () -> Unit,
    onDeleteAllEntries: () -> Unit,
    onDismiss: () -> Unit,
) {
    val titleText = budget.title ?: stringResource(R.string.budget_untitled)
    when {
        budget.parentBudgetId != null -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                icon = { Icon(Icons.Default.Delete, contentDescription = null) },
                title = { Text(stringResource(R.string.budget_delete_recurring_title)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(R.string.budget_delete_recurring_message, titleText))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TextButton(
                                onClick = onDeleteOneEntry,
                                colors = ButtonDefaults.textButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error,
                                ),
                            ) {
                                Text(stringResource(R.string.budget_delete_one_entry))
                            }
                            TextButton(
                                onClick = onDeleteAllEntries,
                                colors = ButtonDefaults.textButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error,
                                ),
                            ) {
                                Text(stringResource(R.string.budget_delete_all_entries))
                            }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.action_cancel))
                    }
                },
            )
        }
        budget.isRecurring -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                icon = { Icon(Icons.Default.Delete, contentDescription = null) },
                title = { Text(stringResource(R.string.budget_delete_recurring_title)) },
                text = { Text(stringResource(R.string.budget_delete_recurring_root_message, titleText)) },
                confirmButton = {
                    TextButton(
                        onClick = onDeleteAllEntries,
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                    ) {
                        Text(stringResource(R.string.action_delete))
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.action_cancel))
                    }
                },
            )
        }
        else -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                icon = { Icon(Icons.Default.Delete, contentDescription = null) },
                title = { Text(stringResource(R.string.budget_delete_confirm_title)) },
                text = { Text(stringResource(R.string.budget_delete_confirm_message, titleText)) },
                confirmButton = {
                    TextButton(
                        onClick = onDeleteOneEntry,
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                    ) {
                        Text(stringResource(R.string.action_delete))
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.action_cancel))
                    }
                },
            )
        }
    }
}

@Composable
private fun EmptyBudgetsState(
    isFiltered: Boolean,
    onClearFilter: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Default.PieChart,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(48.dp),
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(
                if (isFiltered) R.string.budget_empty_filtered_title else R.string.budget_empty_title,
            ),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(
                if (isFiltered) R.string.budget_empty_filtered_subtitle else R.string.budget_empty_subtitle,
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (isFiltered) {
            Spacer(modifier = Modifier.height(12.dp))
            TextButton(onClick = onClearFilter) {
                Text(stringResource(R.string.budget_show_all_periods))
            }
        }
    }
}

@Composable
internal fun buildBudgetCategoriesLabel(
    categoryTitles: List<String>,
    includeSubcategories: Boolean,
): String {
    if (categoryTitles.isEmpty()) {
        return stringResource(R.string.budget_all_categories)
    }
    val base = categoryTitles.joinToString(", ")
    return if (includeSubcategories) "$base/*" else base
}

@Composable
internal fun buildBudgetScopeOwnerLabel(
    isCurrencyScope: Boolean,
    scopeAccountTitle: String?,
    scopeCurrencyCode: String?,
): String? = when {
    !isCurrencyScope && scopeAccountTitle != null -> scopeAccountTitle
    isCurrencyScope && scopeCurrencyCode != null -> stringResource(
        R.string.budget_all_accounts_in_currency,
        scopeCurrencyCode,
    )
    else -> null
}

@Composable
private fun buildBudgetRowSubtitle(item: BudgetListItemUiModel): String {
    val categories = buildBudgetCategoriesLabel(
        categoryTitles = item.categoryTitles,
        includeSubcategories = item.includeSubcategories,
    )
    val projects = item.projectTitles.joinToString(", ").takeIf(String::isNotEmpty)
    val owner = if (!item.isCurrencyScope) item.scopeAccountTitle else null
    return buildList {
        add(categories)
        if (projects != null) add(projects)
        if (owner != null) add(owner)
    }.joinToString(" · ")
}

internal fun formatBudgetDateRange(
    startDate: Instant?,
    endDate: Instant?,
    formatter: DateTimeFormatter,
): String? {
    val startText = startDate?.let { formatter.format(java.time.Instant.ofEpochMilli(it.toEpochMilliseconds())) }
    val endText = endDate?.let { formatter.format(java.time.Instant.ofEpochMilli(it.toEpochMilliseconds())) }
    return when {
        startText != null && endText != null && startText != endText -> "$startText – $endText"
        startText != null -> startText
        endText != null -> endText
        else -> null
    }
}

private val previewBudgetStart = Instant.parse("2026-11-01T00:00:00Z")
private val previewBudgetEnd = Instant.parse("2026-11-30T23:59:59Z")

@Preview(name = "Budgets List", showBackground = true)
@Composable
private fun BudgetsScreenPreview() {
    val sampleBudgets = listOf(
        BudgetListItemUiModel(
            id = BudgetId(1),
            parentBudgetId = null,
            title = "Groceries",
            isSaving = false,
            isRecurring = true,
            recurNum = 2,
            startDate = previewBudgetStart,
            endDate = previewBudgetEnd,
            scopeAccountTitle = null,
            scopeCurrencyCode = "USD",
            isCurrencyScope = true,
            categoryTitles = listOf("Groceries", "Bakery"),
            projectTitles = emptyList(),
            includeSubcategories = true,
            includeCredit = true,
            easeConditions = false,
            formattedTargetAmount = "600.00 $",
            formattedSpentAmount = "-415.50 $",
            spentSign = AmountSign.NEGATIVE,
            formattedBalanceAmount = "+184.50 $",
            balanceSign = AmountSign.POSITIVE,
            progress = 0.31f,
            isOverBudget = false,
            isGoalReached = false,
        ),
        BudgetListItemUiModel(
            id = BudgetId(2),
            parentBudgetId = null,
            title = "Dining Out",
            isSaving = false,
            isRecurring = false,
            recurNum = 0,
            startDate = previewBudgetStart,
            endDate = previewBudgetEnd,
            scopeAccountTitle = "Main Checking",
            scopeCurrencyCode = "USD",
            isCurrencyScope = false,
            categoryTitles = listOf("Restaurants"),
            projectTitles = listOf("Autumn Trip"),
            includeSubcategories = false,
            includeCredit = true,
            easeConditions = false,
            formattedTargetAmount = "200.00 $",
            formattedSpentAmount = "-245.00 $",
            spentSign = AmountSign.NEGATIVE,
            formattedBalanceAmount = "-45.00 $",
            balanceSign = AmountSign.NEGATIVE,
            progress = 0f,
            isOverBudget = true,
            isGoalReached = false,
        ),
        BudgetListItemUiModel(
            id = BudgetId(3),
            parentBudgetId = null,
            title = "Emergency Fund",
            isSaving = true,
            isRecurring = false,
            recurNum = 0,
            startDate = previewBudgetStart,
            endDate = previewBudgetEnd,
            scopeAccountTitle = "Savings",
            scopeCurrencyCode = "USD",
            isCurrencyScope = false,
            categoryTitles = emptyList(),
            projectTitles = emptyList(),
            includeSubcategories = true,
            includeCredit = true,
            easeConditions = false,
            formattedTargetAmount = "500.00 $",
            formattedSpentAmount = "+350.00 $",
            spentSign = AmountSign.POSITIVE,
            formattedBalanceAmount = "-150.00 $",
            balanceSign = AmountSign.NEGATIVE,
            progress = 0.7f,
            isOverBudget = false,
            isGoalReached = false,
        ),
    )
    FintozziTheme {
        Surface {
            BudgetsScreenContent(
                uiState = BudgetsListUiState(
                    isLoading = false,
                    budgets = sampleBudgets,
                    hasAnyBudgetsInDatabase = true,
                    period = BlotterPeriod.Preset(PeriodPreset.THIS_MONTH),
                    sortOrder = BudgetSortOrder.DATE,
                    total = BudgetsTotalUiModel.Value(
                        formattedAmount = "-10.50 $",
                        sign = AmountSign.NEGATIVE,
                    ),
                ),
                onBudgetClick = { _, _ -> },
                onCreateBudgetClick = {},
                onEditBudgetClick = {},
                onTotalClick = {},
                onSelectPeriod = {},
                onSelectSortOrder = {},
                onDeleteOneEntry = {},
                onDeleteAllEntries = {},
            )
        }
    }
}

@Preview(name = "Budgets Empty", showBackground = true)
@Composable
private fun BudgetsScreenEmptyPreview() {
    FintozziTheme {
        Surface {
            BudgetsScreenContent(
                uiState = BudgetsListUiState(
                    isLoading = false,
                    budgets = emptyList(),
                    hasAnyBudgetsInDatabase = false,
                    period = BlotterPeriod.Preset(PeriodPreset.THIS_MONTH),
                    total = null,
                ),
                onBudgetClick = { _, _ -> },
                onCreateBudgetClick = {},
                onEditBudgetClick = {},
                onTotalClick = {},
                onSelectPeriod = {},
                onSelectSortOrder = {},
                onDeleteOneEntry = {},
                onDeleteAllEntries = {},
            )
        }
    }
}
