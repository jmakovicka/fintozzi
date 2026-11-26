package dev.jmakovicka.fintozzi.ui.budgets.impl

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.db.entities.BudgetId
import dev.jmakovicka.fintozzi.ui.common.AmountSign
import dev.jmakovicka.fintozzi.ui.common.ExpandedModalBottomSheet
import dev.jmakovicka.fintozzi.ui.common.SheetActionItem
import dev.jmakovicka.fintozzi.ui.common.amountColor
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import dev.jmakovicka.fintozzi.ui.theme.increaseFontSize
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.time.Instant

internal enum class BudgetQuickAction {
    VIEW_TRANSACTIONS,
    EDIT,
    DELETE,
}

@Composable
internal fun BudgetActionsBottomSheet(
    budget: BudgetListItemUiModel,
    formattedDateRange: String?,
    onDismiss: () -> Unit,
    onActionClick: (BudgetQuickAction) -> Unit,
) {
    ExpandedModalBottomSheet(onDismissRequest = onDismiss) {
        BudgetActionsSheetContent(
            budget = budget,
            formattedDateRange = formattedDateRange,
            onActionClick = onActionClick,
        )
    }
}

@Composable
internal fun BudgetActionsSheetContent(
    budget: BudgetListItemUiModel,
    formattedDateRange: String?,
    onActionClick: (BudgetQuickAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = budget.title ?: stringResource(R.string.budget_untitled)
    val typeLabel = stringResource(
        if (budget.isSaving) R.string.budget_type_saving_label else R.string.budget_type_spending_label,
    )
    val scopeLabel = buildBudgetScopeOwnerLabel(
        isCurrencyScope = budget.isCurrencyScope,
        scopeAccountTitle = budget.scopeAccountTitle,
        scopeCurrencyCode = budget.scopeCurrencyCode,
    )
    val categoriesLabel = buildBudgetCategoriesLabel(
        categoryTitles = budget.categoryTitles,
        includeSubcategories = budget.includeSubcategories,
    )
    val projectsLabel = budget.projectTitles.joinToString(", ").takeIf(String::isNotEmpty)
    val optionsSummary = buildList {
        if (budget.includeSubcategories && budget.categoryTitles.isNotEmpty()) {
            add(stringResource(R.string.budget_option_include_subcategories))
        }
        if (budget.includeCredit) {
            add(stringResource(R.string.budget_option_include_credit))
        }
        if (budget.easeConditions && budget.categoryTitles.isNotEmpty() && budget.projectTitles.isNotEmpty()) {
            add(stringResource(R.string.budget_option_ease_conditions))
        }
    }.joinToString(" · ").takeIf(String::isNotEmpty)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(bottom = 16.dp),
    ) {
        // Budget summary header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BudgetTypeIconBadge(
                    isSaving = budget.isSaving,
                    isOverBudget = budget.isOverBudget,
                    isGoalReached = budget.isGoalReached,
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (formattedDateRange != null) {
                        Text(
                            text = formattedDateRange,
                            style = MaterialTheme.typography.labelSmall.increaseFontSize(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleMedium.increaseFontSize(),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = buildList {
                                    add(typeLabel)
                                    if (budget.isRecurring) add("#${budget.recurNum + 1}")
                                }.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall.increaseFontSize(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = budget.formattedBalanceAmount,
                                style = MaterialTheme.typography.titleMedium.increaseFontSize().copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = amountColor(budget.balanceSign),
                                maxLines = 1,
                                softWrap = false,
                            )
                            Text(
                                text = "${budget.formattedSpentAmount} / ${budget.formattedTargetAmount}",
                                style = MaterialTheme.typography.bodySmall.increaseFontSize().copy(
                                    fontFeatureSettings = "tnum",
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                textAlign = TextAlign.End,
                            )
                        }
                    }
                }
            }

            BudgetProgressBar(
                progress = budget.progress,
                isSaving = budget.isSaving,
                isOverBudget = budget.isOverBudget,
                isGoalReached = budget.isGoalReached,
                modifier = Modifier.fillMaxWidth(),
            )

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (scopeLabel != null) {
                    BudgetInfoDetailRow(
                        label = stringResource(R.string.budget_info_scope),
                        value = scopeLabel,
                    )
                }
                BudgetInfoDetailRow(
                    label = stringResource(R.string.budget_info_categories),
                    value = categoriesLabel,
                )
                if (projectsLabel != null) {
                    BudgetInfoDetailRow(
                        label = stringResource(R.string.budget_info_projects),
                        value = projectsLabel,
                    )
                }
                if (optionsSummary != null) {
                    BudgetInfoDetailRow(
                        label = stringResource(R.string.budget_info_options),
                        value = optionsSummary,
                    )
                }
            }
        }

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 8.dp),
            thickness = Dp.Hairline,
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        SheetActionItem(
            labelRes = R.string.budget_action_view_transactions,
            icon = Icons.AutoMirrored.Filled.ReceiptLong,
            onClick = { onActionClick(BudgetQuickAction.VIEW_TRANSACTIONS) },
        )
        SheetActionItem(
            labelRes = R.string.budget_action_edit,
            icon = Icons.Default.Edit,
            onClick = { onActionClick(BudgetQuickAction.EDIT) },
        )

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 8.dp),
            thickness = Dp.Hairline,
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        SheetActionItem(
            labelRes = R.string.budget_action_delete,
            icon = Icons.Default.Delete,
            isDestructive = true,
            onClick = { onActionClick(BudgetQuickAction.DELETE) },
        )
    }
}

@Composable
private fun BudgetInfoDetailRow(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.increaseFontSize(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.32f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.increaseFontSize(),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.68f),
        )
    }
}

private val previewBudgetActionStart = Instant.parse("2026-11-01T00:00:00Z")
private val previewBudgetActionEnd = Instant.parse("2026-11-30T23:59:59Z")

@Preview(name = "Budget Actions Sheet", showBackground = true)
@Composable
private fun BudgetActionsSheetPreview() {
    val formatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
        .withLocale(Locale.US)
        .withZone(ZoneId.of("UTC"))
    val sample = BudgetListItemUiModel(
        id = BudgetId(1),
        parentBudgetId = null,
        title = "Monthly Groceries",
        isSaving = false,
        isRecurring = true,
        recurNum = 2,
        startDate = previewBudgetActionStart,
        endDate = previewBudgetActionEnd,
        scopeAccountTitle = null,
        scopeCurrencyCode = "USD",
        isCurrencyScope = true,
        categoryTitles = listOf("Groceries", "Dining"),
        projectTitles = listOf("Household"),
        includeSubcategories = true,
        includeCredit = true,
        easeConditions = false,
        formattedTargetAmount = "600.00 $",
        formattedSpentAmount = "-415.50 $",
        spentSign = AmountSign.NEGATIVE,
        formattedBalanceAmount = "+184.50 $",
        balanceSign = AmountSign.POSITIVE,
        progress = 0.3075f,
        isOverBudget = false,
        isGoalReached = false,
    )
    FintozziTheme {
        Surface {
            BudgetActionsSheetContent(
                budget = sample,
                formattedDateRange = formatBudgetDateRange(sample.startDate, sample.endDate, formatter),
                onActionClick = {},
            )
        }
    }
}
