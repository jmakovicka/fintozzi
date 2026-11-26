package dev.jmakovicka.fintozzi.ui.budgets.impl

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.BudgetId
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.ui.common.AmountSign
import dev.jmakovicka.fintozzi.ui.common.FloatingBottomBar
import dev.jmakovicka.fintozzi.ui.common.LazyColumnFastScrollbar
import dev.jmakovicka.fintozzi.ui.common.TopBarTotalPill
import dev.jmakovicka.fintozzi.ui.common.amountColor
import dev.jmakovicka.fintozzi.ui.common.indicatorColor
import dev.jmakovicka.fintozzi.ui.common.rememberScrollAwareVisibilityState
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import dev.jmakovicka.fintozzi.ui.theme.increaseFontSize
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.time.Instant

@Composable
internal fun BudgetBlotterScreen(
    viewModel: BudgetBlotterViewModel,
    initialTitle: String?,
    onNavigateBack: () -> Unit,
    onTransactionClick: (TransactionId) -> Unit,
    onNewTransactionClick: (AccountId?) -> Unit,
    onTotalClick: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    BudgetBlotterScreenContent(
        uiState = uiState,
        initialTitle = initialTitle,
        onNavigateBack = onNavigateBack,
        onTransactionClick = onTransactionClick,
        onNewTransactionClick = { onNewTransactionClick(uiState.preselectedAccountId) },
        onTotalClick = { onTotalClick(uiState.budget?.title ?: initialTitle) },
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BudgetBlotterScreenContent(
    uiState: BudgetBlotterUiState,
    initialTitle: String?,
    onNavigateBack: () -> Unit,
    onTransactionClick: (TransactionId) -> Unit,
    onNewTransactionClick: () -> Unit,
    onTotalClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalLocale.current.platformLocale
    val dateFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            .withLocale(locale)
            .withZone(ZoneId.systemDefault())
    }
    val dateTimeFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT)
            .withLocale(locale)
            .withZone(ZoneId.systemDefault())
    }
    val listState = rememberLazyListState()
    val scrollVisibility = rememberScrollAwareVisibilityState(listState = listState)
    val isScrolled by remember(listState) {
        derivedStateOf { listState.canScrollBackward }
    }

    val budget = uiState.budget
    val title = budget?.title ?: initialTitle ?: stringResource(R.string.budget_untitled)
    val dateRangeText = budget?.let {
        formatBudgetDateRange(it.startDate, it.endDate, dateFormatter)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollVisibility.nestedScrollConnection),
    ) {
        TopAppBar(
            navigationIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                    )
                }
            },
            title = {
                Column {
                    Text(
                        text = title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (dateRangeText != null) {
                        Text(
                            text = dateRangeText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            },
            actions = {
                if (budget != null) {
                    TopBarTotalPill(
                        valueText = budget.formattedSpentAmount,
                        valueColor = amountColor(budget.spentSign),
                        contentDescription = stringResource(R.string.budget_blotter_total_content_description),
                        onClick = onTotalClick,
                        modifier = Modifier.padding(end = 12.dp),
                    )
                }
            },
            windowInsets = WindowInsets(0),
        )

        if (isScrolled) {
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
                    CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
                uiState.notFound || budget == null -> {
                    Text(
                        text = stringResource(R.string.budget_blotter_not_found),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp),
                    )
                }
                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 96.dp),
                    ) {
                        item(key = "summary_header") {
                            BudgetBlotterSummaryHeader(budget = budget)
                            HorizontalDivider(
                                thickness = Dp.Hairline,
                                color = MaterialTheme.colorScheme.outlineVariant,
                            )
                        }

                        if (uiState.transactions.isEmpty()) {
                            item(key = "empty") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 32.dp, vertical = 48.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ReceiptLong,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(44.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.budget_blotter_empty_title),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        textAlign = TextAlign.Center,
                                    )
                                    Text(
                                        text = stringResource(R.string.budget_blotter_empty_subtitle),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        } else {
                            itemsIndexed(
                                items = uiState.transactions,
                                key = { _, row -> row.key },
                            ) { index, row ->
                                BudgetBlotterTransactionRow(
                                    row = row,
                                    formattedDateTime = dateTimeFormatter.format(
                                        java.time.Instant.ofEpochMilli(row.datetime.toEpochMilliseconds()),
                                    ),
                                    onClick = { onTransactionClick(row.transactionId) },
                                )
                                if (index < uiState.transactions.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(start = 26.dp, end = 16.dp),
                                        thickness = Dp.Hairline,
                                        color = MaterialTheme.colorScheme.outlineVariant,
                                    )
                                }
                            }
                        }
                    }

                    if (uiState.transactions.isNotEmpty()) {
                        LazyColumnFastScrollbar(
                            listState = listState,
                            onDraggingChanged = { dragging ->
                                if (dragging) scrollVisibility.hide()
                            },
                        )
                    }

                    FloatingBottomBar(
                        visible = scrollVisibility.isVisible,
                        modifier = Modifier.align(Alignment.BottomCenter),
                        trailingContent = {
                            FloatingActionButton(
                                onClick = onNewTransactionClick,
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = stringResource(R.string.blotter_new_transaction),
                                )
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun BudgetBlotterSummaryHeader(
    budget: BudgetListItemUiModel,
) {
    val spentLabel = stringResource(
        if (budget.isSaving) R.string.budget_metric_saved else R.string.budget_metric_spent,
    )
    val targetLabel = stringResource(
        if (budget.isSaving) R.string.budget_metric_goal else R.string.budget_metric_target,
    )
    val remainingLabel = stringResource(
        if (budget.isOverBudget) R.string.budget_metric_over else R.string.budget_metric_remaining,
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            SummaryMetricColumn(
                label = spentLabel,
                value = budget.formattedSpentAmount,
                valueColor = amountColor(budget.spentSign),
                alignment = Alignment.Start,
            )
            SummaryMetricColumn(
                label = targetLabel,
                value = budget.formattedTargetAmount,
                valueColor = MaterialTheme.colorScheme.onSurface,
                alignment = Alignment.CenterHorizontally,
            )
            SummaryMetricColumn(
                label = remainingLabel,
                value = budget.formattedBalanceAmount,
                valueColor = amountColor(budget.balanceSign),
                alignment = Alignment.End,
            )
        }

        BudgetProgressBar(
            progress = budget.progress,
            isSaving = budget.isSaving,
            isOverBudget = budget.isOverBudget,
            isGoalReached = budget.isGoalReached,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SummaryMetricColumn(
    label: String,
    value: String,
    valueColor: Color,
    alignment: Alignment.Horizontal,
) {
    Column(
        horizontalAlignment = alignment,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.increaseFontSize(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall.increaseFontSize().copy(
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = valueColor,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun BudgetBlotterTransactionRow(
    row: BudgetBlotterRowUiModel,
    formattedDateTime: String,
    onClick: () -> Unit,
) {
    val displayTitle = row.title ?: when {
        row.isTransfer -> stringResource(R.string.blotter_transfer)
        else -> stringResource(R.string.blotter_no_category)
    }
    val statusColor = row.status.indicatorColor()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(36.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(statusColor),
        )

        Spacer(modifier = Modifier.width(10.dp))

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = displayTitle,
                style = MaterialTheme.typography.titleSmall.increaseFontSize(),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (row.subtitle != null) {
                Text(
                    text = row.subtitle,
                    style = MaterialTheme.typography.bodySmall.increaseFontSize(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = "${row.accountLabel} · $formattedDateTime",
                style = MaterialTheme.typography.labelSmall.increaseFontSize(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Text(
            text = row.formattedAmount,
            style = MaterialTheme.typography.titleSmall.increaseFontSize().copy(
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = amountColor(row.amountSign),
            maxLines = 1,
            softWrap = false,
        )
    }
}

private val previewBudgetBlotterStart = Instant.parse("2026-11-01T00:00:00Z")
private val previewBudgetBlotterEnd = Instant.parse("2026-11-30T23:59:59Z")
private val previewBudgetBlotterTx1 = Instant.parse("2026-11-18T14:30:00Z")
private val previewBudgetBlotterTx2 = Instant.parse("2026-11-15T09:15:00Z")

@Preview(name = "Budget Blotter", showBackground = true)
@Composable
private fun BudgetBlotterScreenPreview() {
    val sampleBudget = BudgetListItemUiModel(
        id = BudgetId(1),
        parentBudgetId = null,
        title = "Groceries",
        isSaving = false,
        isRecurring = true,
        recurNum = 0,
        startDate = previewBudgetBlotterStart,
        endDate = previewBudgetBlotterEnd,
        scopeAccountTitle = null,
        scopeCurrencyCode = "USD",
        isCurrencyScope = true,
        categoryTitles = listOf("Groceries"),
        projectTitles = emptyList(),
        includeSubcategories = true,
        includeCredit = true,
        easeConditions = false,
        formattedTargetAmount = "500.00 $",
        formattedSpentAmount = "-128.40 $",
        spentSign = AmountSign.NEGATIVE,
        formattedBalanceAmount = "+371.60 $",
        balanceSign = AmountSign.POSITIVE,
        progress = 0.743f,
        isOverBudget = false,
        isGoalReached = false,
    )
    val rows = listOf(
        BudgetBlotterRowUiModel(
            key = "1_out",
            transactionId = TransactionId(1),
            title = "Trader Joe's",
            subtitle = "Groceries · Weekly produce",
            accountLabel = "Main Checking",
            isTransfer = false,
            isSplitChild = false,
            status = TransactionStatus.CLEARED,
            datetime = previewBudgetBlotterTx1,
            formattedAmount = "-84.20 $",
            amountSign = AmountSign.NEGATIVE,
        ),
        BudgetBlotterRowUiModel(
            key = "2_out",
            transactionId = TransactionId(2),
            title = "Corner Bakery",
            subtitle = "Groceries",
            accountLabel = "Cash",
            isTransfer = false,
            isSplitChild = false,
            status = TransactionStatus.UNRECONCILED,
            datetime = previewBudgetBlotterTx2,
            formattedAmount = "-44.20 $",
            amountSign = AmountSign.NEGATIVE,
        ),
    )
    FintozziTheme {
        Surface {
            BudgetBlotterScreenContent(
                uiState = BudgetBlotterUiState(
                    isLoading = false,
                    budget = sampleBudget,
                    transactions = rows,
                ),
                initialTitle = "Groceries",
                onNavigateBack = {},
                onTransactionClick = {},
                onNewTransactionClick = {},
                onTotalClick = {},
            )
        }
    }
}
