package dev.jmakovicka.fintozzi.ui.reports.impl

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterCriteria
import dev.jmakovicka.fintozzi.data.blotter.BlotterPeriod
import dev.jmakovicka.fintozzi.data.format.MoneyFormatter
import dev.jmakovicka.fintozzi.data.reports.BarReportData
import dev.jmakovicka.fintozzi.data.reports.BarReportKind
import dev.jmakovicka.fintozzi.data.reports.ReportBarItem
import dev.jmakovicka.fintozzi.data.reports.ReportIncomeExpenseMode
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.ui.blotter.impl.ActiveFilterChipRow
import dev.jmakovicka.fintozzi.ui.blotter.impl.BlotterFilterBottomSheet
import dev.jmakovicka.fintozzi.ui.blotter.impl.BlotterFilterOptions
import dev.jmakovicka.fintozzi.ui.blotter.impl.BlotterFilterPage
import dev.jmakovicka.fintozzi.ui.common.AmountSign
import dev.jmakovicka.fintozzi.ui.common.TagColorDot
import dev.jmakovicka.fintozzi.ui.common.amountColor
import dev.jmakovicka.fintozzi.ui.common.labelRes
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import dev.jmakovicka.fintozzi.ui.theme.LocalFintozziColors
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@StringRes
private fun ReportIncomeExpenseMode.labelRes(): Int = when (this) {
    ReportIncomeExpenseMode.BOTH -> R.string.report_mode_both
    ReportIncomeExpenseMode.EXPENSE -> R.string.report_mode_expense
    ReportIncomeExpenseMode.INCOME -> R.string.report_mode_income
    ReportIncomeExpenseMode.SUMMARY -> R.string.report_mode_summary
}

@Composable
internal fun BarReportScreen(
    viewModel: BarReportViewModel,
    onNavigateBack: () -> Unit,
    onOpenSubCategories: (item: ReportBarItem, mode: ReportIncomeExpenseMode, filter: BlotterFilterCriteria) -> Unit,
    onOpenFilteredBlotter: (criteria: BlotterFilterCriteria, title: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val filterOptions by viewModel.filterOptions.collectAsStateWithLifecycle()
    val firstDayOfWeek by viewModel.firstDayOfWeek.collectAsStateWithLifecycle()
    val fiscalYearStart by viewModel.fiscalYearStart.collectAsStateWithLifecycle()
    var filterSheetPage by remember { mutableStateOf<BlotterFilterPage?>(null) }

    val showPeriodFilter = uiState.kind != BarReportKind.BY_PERIOD

    BarReportScreenContent(
        uiState = uiState,
        filterOptions = filterOptions,
        onNavigateBack = onNavigateBack,
        onSelectMode = viewModel::setMode,
        onOpenFilter = { filterSheetPage = BlotterFilterPage.OVERVIEW },
        onEditFilterPage = { filterSheetPage = it },
        onUpdateFilter = viewModel::applyFilter,
        onClearFilters = viewModel::clearFilter,
        onItemClick = { item, resolvedLabel ->
            if (uiState.kind == BarReportKind.BY_CATEGORY && item.hasSubCategories && item.entityId != null) {
                onOpenSubCategories(item, uiState.mode, uiState.filter)
            } else {
                val drillDownFilter = buildDrillDownFilter(
                    kind = uiState.kind,
                    baseFilter = uiState.filter,
                    item = item,
                )
                val drillDownTitle = if (uiState.kind == BarReportKind.BY_CATEGORY && item.entityId != null) {
                    filterOptions.categories.firstOrNull { it.id == CategoryId(item.entityId) }?.displayTitle
                        ?: resolvedLabel
                } else {
                    resolvedLabel
                }
                onOpenFilteredBlotter(drillDownFilter, drillDownTitle)
            }
        },
        modifier = modifier,
    )

    filterSheetPage?.let { initialPage ->
        BlotterFilterBottomSheet(
            currentFilter = uiState.filter,
            options = filterOptions,
            initialPage = initialPage,
            showPeriodFilter = showPeriodFilter,
            showSortOrder = false,
            firstDayOfWeek = firstDayOfWeek.resolveDayOfWeek(),
            fiscalYearStart = fiscalYearStart,
            onApply = { updated ->
                viewModel.applyFilter(updated)
                filterSheetPage = null
            },
            onDismiss = { filterSheetPage = null },
        )
    }
}

internal fun buildDrillDownFilter(
    kind: BarReportKind,
    baseFilter: BlotterFilterCriteria,
    item: ReportBarItem,
): BlotterFilterCriteria = when (kind) {
    BarReportKind.BY_PERIOD -> {
        val preset = item.periodPreset
        if (preset != null) baseFilter.copy(period = BlotterPeriod.Preset(preset)) else baseFilter
    }
    BarReportKind.BY_CATEGORY -> {
        val id = item.entityId
        if (id != null) {
            baseFilter.copy(
                categoryIds = setOf(CategoryId(id)),
                includeNoCategory = false,
            )
        } else {
            baseFilter
        }
    }
    BarReportKind.BY_PAYEE -> {
        val id = item.entityId
        if (id != null) {
            baseFilter.copy(
                payeeIds = setOf(PayeeId(id)),
                includeNoPayee = false,
            )
        } else {
            baseFilter
        }
    }
    BarReportKind.BY_TAG -> {
        val id = item.entityId
        if (id != null) baseFilter.copy(tagIds = setOf(TagId(id))) else baseFilter
    }
}.copy(reportsOnly = true)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BarReportScreenContent(
    uiState: BarReportUiState,
    filterOptions: BlotterFilterOptions,
    onNavigateBack: () -> Unit,
    onSelectMode: (ReportIncomeExpenseMode) -> Unit,
    onOpenFilter: () -> Unit,
    onEditFilterPage: (BlotterFilterPage) -> Unit,
    onUpdateFilter: (BlotterFilterCriteria) -> Unit,
    onClearFilters: () -> Unit,
    onItemClick: (item: ReportBarItem, resolvedLabel: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalLocale.current.platformLocale
    val dateFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            .withLocale(locale)
            .withZone(ZoneId.systemDefault())
    }

    val screenTitle = uiState.parentCategoryTitle ?: stringResource(uiState.kind.titleRes())
    val showPeriodFilter = uiState.kind != BarReportKind.BY_PERIOD
    val data = uiState.data
    val resolvedLabels = data.items.map { item ->
        item.periodPreset?.let { stringResource(it.labelRes()) } ?: item.label
    }
    val maxMagnitude = remember(data.items) {
        data.items.maxOfOrNull { it.maxMagnitude }?.coerceAtLeast(Amount(1L)) ?: Amount(1L)
    }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            navigationIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.report_navigate_back),
                    )
                }
            },
            title = {
                Text(
                    text = screenTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            actions = {
                IconButton(onClick = onOpenFilter) {
                    if (uiState.filter.isActive) {
                        BadgedBox(
                            badge = {
                                Badge {
                                    Text(text = uiState.filter.activeCount.toString())
                                }
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Default.FilterList,
                                contentDescription = stringResource(R.string.report_filter),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    } else {
                        Icon(
                            imageVector = Icons.Default.FilterList,
                            contentDescription = stringResource(R.string.report_filter),
                        )
                    }
                }
            },
            windowInsets = WindowInsets(0),
        )

        ModeSelectorRow(
            selectedMode = uiState.mode,
            onSelectMode = onSelectMode,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
        )

        if (uiState.filter.isActive) {
            ActiveFilterChipRow(
                filter = uiState.filter,
                options = filterOptions,
                dateFormatter = dateFormatter,
                onEditPage = onEditFilterPage,
                onUpdateFilter = onUpdateFilter,
                onClearAll = onClearFilters,
                showPeriodFilter = showPeriodFilter,
                showSortOrder = false,
            )
        }

        HorizontalDivider(
            thickness = Dp.Hairline,
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        when {
            uiState.isLoading && data.items.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }
            data.items.isEmpty() -> {
                EmptyReportState(
                    isFiltered = uiState.filter.isActive,
                    onClearFilters = onClearFilters,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 32.dp),
                )
            }
            else -> {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = 12.dp),
                ) {
                    if (data.hasMissingExchangeRates) {
                        item(key = "missing_rates_notice") {
                            MissingExchangeRatesBanner(
                                currencyName = data.currency?.name.orEmpty(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 16.dp, top = 12.dp),
                            )
                        }
                    }

                    if (data.showTotals) {
                        item(key = "totals_card") {
                            ReportSummaryCard(
                                data = data,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 16.dp, top = 12.dp),
                            )
                        }
                    }

                    item(key = "breakdown_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.report_breakdown_header),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            data.currency?.name?.takeIf(String::isNotEmpty)?.let { code ->
                                Text(
                                    text = code,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    itemsIndexed(
                        items = data.items,
                        key = { _, item -> item.key },
                    ) { index, item ->
                        val resolvedLabel = resolvedLabels[index]
                        ReportBreakdownRow(
                            item = item,
                            label = resolvedLabel,
                            mode = uiState.mode,
                            currency = data.currency,
                            maxMagnitude = maxMagnitude,
                            onClick = { onItemClick(item, resolvedLabel) },
                        )
                        if (index < data.items.lastIndex) {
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
}

@Composable
private fun ModeSelectorRow(
    selectedMode: ReportIncomeExpenseMode,
    onSelectMode: (ReportIncomeExpenseMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val modes = ReportIncomeExpenseMode.entries
    SingleChoiceSegmentedButtonRow(modifier = modifier) {
        modes.forEachIndexed { index, mode ->
            SegmentedButton(
                selected = mode == selectedMode,
                onClick = { onSelectMode(mode) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                icon = {},
            ) {
                Text(
                    text = stringResource(mode.labelRes()),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ReportSummaryCard(
    data: BarReportData,
    modifier: Modifier = Modifier,
) {
    val incomeColor = LocalFintozziColors.current.positiveAmount
    val expenseColor = LocalFintozziColors.current.negativeAmount
    val netColor = amountColor(AmountSign.of(data.totalNet))

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        tonalElevation = 2.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SummaryMetricColumn(
                label = stringResource(R.string.report_summary_income),
                value = MoneyFormatter.formatAmount(data.totalIncome, data.currency, addPlus = data.totalIncome.isPositive),
                valueColor = if (data.totalIncome.isZero) MaterialTheme.colorScheme.onSurfaceVariant else incomeColor,
                modifier = Modifier.weight(1f),
            )
            SummaryMetricColumn(
                label = stringResource(R.string.report_summary_expense),
                value = MoneyFormatter.formatAmount(data.totalExpense, data.currency),
                valueColor = if (data.totalExpense.isZero) MaterialTheme.colorScheme.onSurfaceVariant else expenseColor,
                modifier = Modifier.weight(1f),
            )
            SummaryMetricColumn(
                label = stringResource(R.string.report_summary_net),
                value = MoneyFormatter.formatAmount(data.totalNet, data.currency, addPlus = data.totalNet.isPositive),
                valueColor = netColor,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun SummaryMetricColumn(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun MissingExchangeRatesBanner(
    currencyName: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Default.WarningAmber,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = stringResource(R.string.report_missing_exchange_rates, currencyName),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun ReportBreakdownRow(
    item: ReportBarItem,
    label: String,
    mode: ReportIncomeExpenseMode,
    currency: Currency?,
    maxMagnitude: Amount,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val incomeColor = LocalFintozziColors.current.positiveAmount
    val expenseColor = LocalFintozziColors.current.negativeAmount
    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (item.color != null) {
                    TagColorDot(colorArgb = item.color, size = 10.dp)
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = pluralStringResource(
                        R.plurals.report_transaction_count,
                        item.transactionCount,
                        item.transactionCount,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (item.hasSubCategories) {
                    Text(
                        text = "· ${stringResource(R.string.report_subcategories_badge)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            ProportionalBarIndicators(
                item = item,
                mode = mode,
                maxMagnitude = maxMagnitude,
                incomeColor = incomeColor,
                expenseColor = expenseColor,
                trackColor = trackColor,
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(horizontalAlignment = Alignment.End) {
            when (mode) {
                ReportIncomeExpenseMode.BOTH -> {
                    if (!item.income.isZero) {
                        Text(
                            text = MoneyFormatter.formatAmount(item.income, currency, addPlus = true),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = incomeColor,
                        )
                    }
                    if (!item.expense.isZero) {
                        Text(
                            text = MoneyFormatter.formatAmount(item.expense, currency),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = expenseColor,
                        )
                    }
                }
                ReportIncomeExpenseMode.EXPENSE -> {
                    Text(
                        text = MoneyFormatter.formatAmount(item.expense, currency),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = expenseColor,
                    )
                }
                ReportIncomeExpenseMode.INCOME -> {
                    Text(
                        text = MoneyFormatter.formatAmount(item.income, currency, addPlus = true),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = incomeColor,
                    )
                }
                ReportIncomeExpenseMode.SUMMARY -> {
                    Text(
                        text = MoneyFormatter.formatAmount(item.netAmount, currency, addPlus = item.netAmount.isPositive),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = amountColor(AmountSign.of(item.netAmount)),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(4.dp))

        Icon(
            imageVector = Icons.Default.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun ProportionalBarIndicators(
    item: ReportBarItem,
    mode: ReportIncomeExpenseMode,
    maxMagnitude: Amount,
    incomeColor: Color,
    expenseColor: Color,
    trackColor: Color,
) {
    val denominator = maxMagnitude.value.coerceAtLeast(1L).toFloat()
    when (mode) {
        ReportIncomeExpenseMode.BOTH -> {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (item.income.isPositive) {
                    ProportionalBarTrack(
                        fraction = (item.income.value.toFloat() / denominator).coerceIn(0.02f, 1f),
                        barColor = incomeColor,
                        trackColor = trackColor,
                    )
                }
                if (item.expense.isNegative) {
                    ProportionalBarTrack(
                        fraction = (item.expenseMagnitude.value.toFloat() / denominator).coerceIn(0.02f, 1f),
                        barColor = expenseColor,
                        trackColor = trackColor,
                    )
                }
            }
        }
        ReportIncomeExpenseMode.EXPENSE -> {
            ProportionalBarTrack(
                fraction = (item.expenseMagnitude.value.toFloat() / denominator).coerceIn(0.02f, 1f),
                barColor = expenseColor,
                trackColor = trackColor,
            )
        }
        ReportIncomeExpenseMode.INCOME -> {
            ProportionalBarTrack(
                fraction = (item.income.value.toFloat() / denominator).coerceIn(0.02f, 1f),
                barColor = incomeColor,
                trackColor = trackColor,
            )
        }
        ReportIncomeExpenseMode.SUMMARY -> {
            val net = item.netAmount
            val color = if (!net.isNegative) incomeColor else expenseColor
            ProportionalBarTrack(
                fraction = (net.abs().value.toFloat() / denominator).coerceIn(0.02f, 1f),
                barColor = color,
                trackColor = trackColor,
            )
        }
    }
}

@Composable
private fun ProportionalBarTrack(
    fraction: Float,
    barColor: Color,
    trackColor: Color,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(5.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(trackColor),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .fillMaxHeight()
                .clip(RoundedCornerShape(3.dp))
                .background(barColor),
        )
    }
}

@Composable
private fun EmptyReportState(
    isFiltered: Boolean,
    onClearFilters: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Default.BarChart,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(48.dp),
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.report_empty_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.report_empty_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (isFiltered) {
            Spacer(modifier = Modifier.height(16.dp))
            FilledTonalButton(onClick = onClearFilters) {
                Text(text = stringResource(R.string.report_empty_filtered_action))
            }
        }
    }
}

internal val previewBarReportState = BarReportUiState(
    kind = BarReportKind.BY_CATEGORY,
    mode = ReportIncomeExpenseMode.BOTH,
    data = BarReportData(
        kind = BarReportKind.BY_CATEGORY,
        mode = ReportIncomeExpenseMode.BOTH,
        currency = Currency(
            id = CurrencyId(1L),
            name = "EUR",
            title = "Euro",
            symbol = "€",
            isDefault = true,
        ),
        items = listOf(
            ReportBarItem(
                key = "category:1",
                entityId = 1L,
                label = "Groceries",
                income = Amount.ZERO,
                expense = Amount(-48_500L),
                hasSubCategories = true,
                transactionCount = 14,
            ),
            ReportBarItem(
                key = "category:2",
                entityId = 2L,
                label = "Salary",
                income = Amount(320_000L),
                expense = Amount.ZERO,
                hasSubCategories = false,
                transactionCount = 1,
            ),
            ReportBarItem(
                key = "category:3",
                entityId = 3L,
                label = "Housing",
                income = Amount(15_000L),
                expense = Amount(-125_000L),
                hasSubCategories = true,
                transactionCount = 4,
            ),
        ),
        totalIncome = Amount(335_000L),
        totalExpense = Amount(-173_500L),
        showTotals = true,
        hasMissingExchangeRates = false,
    ),
    isLoading = false,
)

@Preview(showBackground = true)
@Composable
private fun BarReportScreenPreview() {
    FintozziTheme {
        Surface {
            BarReportScreenContent(
                uiState = previewBarReportState,
                filterOptions = BlotterFilterOptions(),
                onNavigateBack = {},
                onSelectMode = {},
                onOpenFilter = {},
                onEditFilterPage = {},
                onUpdateFilter = {},
                onClearFilters = {},
                onItemClick = { _, _ -> },
            )
        }
    }
}
