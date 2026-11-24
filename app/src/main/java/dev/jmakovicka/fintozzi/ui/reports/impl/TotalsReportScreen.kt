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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLocale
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
import dev.jmakovicka.fintozzi.data.format.MoneyFormatter
import dev.jmakovicka.fintozzi.data.reports.BalancePoint
import dev.jmakovicka.fintozzi.data.reports.TotalsAccountOption
import dev.jmakovicka.fintozzi.data.reports.TotalsChartData
import dev.jmakovicka.fintozzi.data.reports.TotalsSeriesSelection
import dev.jmakovicka.fintozzi.data.reports.TotalsTimeRange
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.AccountType
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.ui.account.impl.icon
import dev.jmakovicka.fintozzi.ui.account.impl.labelRes
import dev.jmakovicka.fintozzi.ui.common.AmountSign
import dev.jmakovicka.fintozzi.ui.common.amountColor
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import dev.jmakovicka.fintozzi.ui.theme.LocalFintozziColors
import kotlinx.datetime.LocalDate
import kotlin.time.Instant

@StringRes
private fun TotalsTimeRange.labelRes(): Int = when (this) {
    TotalsTimeRange.ONE_MONTH -> R.string.report_totals_range_1m
    TotalsTimeRange.THREE_MONTHS -> R.string.report_totals_range_3m
    TotalsTimeRange.SIX_MONTHS -> R.string.report_totals_range_6m
    TotalsTimeRange.ONE_YEAR -> R.string.report_totals_range_1y
    TotalsTimeRange.FIVE_YEARS -> R.string.report_totals_range_5y
    TotalsTimeRange.ALL -> R.string.report_totals_range_all
}

@Composable
internal fun TotalsReportScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TotalsReportViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    TotalsReportScreenContent(
        uiState = uiState,
        onNavigateBack = onNavigateBack,
        onSelectRange = viewModel::selectRange,
        onSelectTotalNetWorth = viewModel::selectTotalNetWorth,
        onSelectAccount = viewModel::selectAccount,
        modifier = modifier,
    )
}

@Composable
internal fun TotalsReportScreenContent(
    uiState: TotalsReportUiState,
    onNavigateBack: () -> Unit,
    onSelectRange: (TotalsTimeRange) -> Unit,
    onSelectTotalNetWorth: () -> Unit,
    onSelectAccount: (AccountId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalLocale.current.platformLocale
    val selectedAccountOption = (uiState.selection as? TotalsSeriesSelection.SingleAccount)?.let { sel ->
        uiState.accounts.firstOrNull { it.account.id == sel.accountId }
    }
    val chartData = uiState.chartData
    val seriesTitle = selectedAccountOption?.account?.title
        ?: stringResource(R.string.report_totals_net_worth)
    val seriesSubtitle = if (selectedAccountOption != null) {
        buildAccountSubtitle(selectedAccountOption)
    } else {
        val countText = pluralStringResource(
            R.plurals.report_totals_included_accounts,
            uiState.includedActiveAccountCount,
            uiState.includedActiveAccountCount,
        )
        val currencyCode = chartData.currency?.name?.takeIf(String::isNotEmpty)
        if (currencyCode != null) "$countText · $currencyCode" else countText
    }
    val lineColor = if (chartData.currentAmount < 0L) {
        LocalFintozziColors.current.negativeAmount
    } else {
        MaterialTheme.colorScheme.primary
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
                    text = stringResource(R.string.report_totals_title),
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

        if (uiState.isLoading && uiState.accounts.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 12.dp),
            ) {
                item(key = "hero_chart_card") {
                    OutlinedCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                        ) {
                            Text(
                                text = seriesTitle,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = seriesSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )

                            Spacer(modifier = Modifier.height(6.dp))

                            Text(
                                text = MoneyFormatter.formatAmount(
                                    amountMinorUnits = chartData.currentAmount,
                                    currency = chartData.currency,
                                    locale = locale,
                                ),
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontFeatureSettings = "tnum",
                                ),
                                fontWeight = FontWeight.SemiBold,
                                color = amountColor(AmountSign.of(chartData.currentAmount)),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )

                            if (chartData.points.size >= 2) {
                                Spacer(modifier = Modifier.height(2.dp))
                                PeriodDeltaRow(
                                    deltaAmount = chartData.deltaAmount,
                                    deltaPercent = chartData.deltaPercent,
                                    currency = chartData.currency,
                                    range = uiState.range,
                                )
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            if (chartData.points.isNotEmpty()) {
                                TotalsLineChart(
                                    points = chartData.points,
                                    range = uiState.range,
                                    currency = chartData.currency,
                                    lineColor = lineColor,
                                )
                            } else {
                                EmptyChartPlaceholder()
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            TimeRangeSelectorRow(
                                selectedRange = uiState.range,
                                onSelectRange = onSelectRange,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                if (chartData.hasMissingExchangeRates) {
                    item(key = "missing_rates_notice") {
                        TotalsMissingRatesBanner(
                            currencyName = chartData.currency?.name.orEmpty(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, top = 12.dp),
                        )
                    }
                }

                item(key = "net_worth_selector") {
                    Spacer(modifier = Modifier.height(12.dp))
                    SeriesSelectorRow(
                        icon = Icons.AutoMirrored.Filled.ShowChart,
                        title = stringResource(R.string.report_totals_net_worth),
                        subtitle = pluralStringResource(
                            R.plurals.report_totals_included_accounts,
                            uiState.includedActiveAccountCount,
                            uiState.includedActiveAccountCount,
                        ),
                        formattedBalance = uiState.netWorthAmount?.let { amount ->
                            MoneyFormatter.formatAmount(
                                amountMinorUnits = amount,
                                currency = uiState.netWorthCurrency,
                                locale = locale,
                            )
                        } ?: stringResource(R.string.account_total_not_available),
                        balanceColor = uiState.netWorthAmount?.let { amount ->
                            amountColor(AmountSign.of(amount))
                        } ?: MaterialTheme.colorScheme.error,
                        selected = uiState.selection is TotalsSeriesSelection.TotalNetWorth,
                        onClick = onSelectTotalNetWorth,
                    )
                }

                if (uiState.accounts.isNotEmpty()) {
                    item(key = "accounts_header") {
                        Text(
                            text = stringResource(R.string.report_totals_accounts_header),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
                        )
                    }

                    itemsIndexed(
                        items = uiState.accounts,
                        key = { _, option -> option.account.id.value },
                    ) { index, option ->
                        val isSelected =
                            (uiState.selection as? TotalsSeriesSelection.SingleAccount)?.accountId == option.account.id
                        SeriesSelectorRow(
                            icon = option.account.type.icon(),
                            title = option.account.title,
                            subtitle = buildAccountSubtitle(option),
                            formattedBalance = MoneyFormatter.formatAmount(
                                amountMinorUnits = option.account.totalAmount,
                                currency = option.currency,
                                locale = locale,
                            ),
                            balanceColor = amountColor(
                                sign = AmountSign.of(option.account.totalAmount),
                                muted = !option.account.isActive,
                            ),
                            selected = isSelected,
                            onClick = { onSelectAccount(option.account.id) },
                        )
                        if (index < uiState.accounts.lastIndex) {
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
private fun buildAccountSubtitle(option: TotalsAccountOption): String {
    val parts = mutableListOf(stringResource(option.account.type.labelRes()))
    option.currency?.name?.takeIf(String::isNotEmpty)?.let(parts::add)
    if (!option.account.isActive) {
        parts.add(stringResource(R.string.account_closed_label))
    } else if (!option.account.isIncludeIntoTotals) {
        parts.add(stringResource(R.string.report_totals_excluded_badge))
    }
    return parts.joinToString(" · ")
}

@Composable
private fun PeriodDeltaRow(
    deltaAmount: Long,
    deltaPercent: Double?,
    currency: Currency?,
    range: TotalsTimeRange,
) {
    val locale = LocalLocale.current.platformLocale
    val deltaColor = amountColor(AmountSign.of(deltaAmount))
    val formattedDelta = MoneyFormatter.formatAmount(
        amountMinorUnits = deltaAmount,
        currency = currency,
        addPlus = deltaAmount > 0L,
        locale = locale,
    )
    val percentText = deltaPercent?.let { pct ->
        val sign = if (pct > 0.0) "+" else ""
        " ($sign${String.format(locale, "%.1f", pct)}%)"
    }.orEmpty()

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = "$formattedDelta$percentText",
            style = MaterialTheme.typography.bodySmall.copy(
                fontFeatureSettings = "tnum",
            ),
            fontWeight = FontWeight.Medium,
            color = deltaColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "· ${stringResource(range.labelRes())}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TimeRangeSelectorRow(
    selectedRange: TotalsTimeRange,
    onSelectRange: (TotalsTimeRange) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ranges = TotalsTimeRange.entries
    SingleChoiceSegmentedButtonRow(modifier = modifier) {
        ranges.forEachIndexed { index, range ->
            SegmentedButton(
                selected = range == selectedRange,
                onClick = { onSelectRange(range) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = ranges.size),
                icon = {},
            ) {
                Text(
                    text = stringResource(range.labelRes()),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun SeriesSelectorRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    formattedBalance: String,
    balanceColor: Color,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
    } else {
        Color.Transparent
    }
    val iconContainerColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val iconTint = if (selected) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(containerColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(iconContainerColor),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (selected) Icons.Default.Check else icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp),
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Text(
            text = formattedBalance,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontFeatureSettings = "tnum",
            ),
            fontWeight = FontWeight.Medium,
            color = balanceColor,
            maxLines = 1,
        )
    }
}

@Composable
private fun EmptyChartPlaceholder() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(180.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.ShowChart,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(36.dp),
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.report_totals_empty_title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = stringResource(R.string.report_totals_empty_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun TotalsMissingRatesBanner(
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

private val PREVIEW_EPOCH_INSTANT: Instant = Instant.fromEpochMilliseconds(0)

@Preview(showBackground = true)
@Composable
private fun TotalsReportScreenPreview() {
    val eur = Currency(
        id = CurrencyId(1L),
        name = "EUR",
        title = "Euro",
        symbol = "€",
        isDefault = true,
    )
    val bank = Account(
        id = AccountId(1L),
        title = "Checking",
        creationDatetime = PREVIEW_EPOCH_INSTANT,
        currencyId = CurrencyId(1L),
        totalAmount = 1_250_000L,
        type = AccountType.BANK,
    )
    val savings = Account(
        id = AccountId(2L),
        title = "Investments",
        creationDatetime = PREVIEW_EPOCH_INSTANT,
        currencyId = CurrencyId(1L),
        totalAmount = 3_400_000L,
        type = AccountType.ASSET,
    )
    val samplePoints = listOf(
        BalancePoint(LocalDate(2026, 1, 1), 3_800_000L),
        BalancePoint(LocalDate(2026, 3, 1), 4_050_000L),
        BalancePoint(LocalDate(2026, 6, 1), 4_200_000L),
        BalancePoint(LocalDate(2026, 9, 1), 4_480_000L),
        BalancePoint(LocalDate(2026, 11, 23), 4_650_000L),
    )

    FintozziTheme {
        Surface {
            TotalsReportScreenContent(
                uiState = TotalsReportUiState(
                    isLoading = false,
                    selection = TotalsSeriesSelection.TotalNetWorth,
                    range = TotalsTimeRange.ONE_YEAR,
                    chartData = TotalsChartData(
                        selection = TotalsSeriesSelection.TotalNetWorth,
                        range = TotalsTimeRange.ONE_YEAR,
                        currency = eur,
                        points = samplePoints,
                        currentAmount = 4_650_000L,
                        startAmount = 3_800_000L,
                        hasMissingExchangeRates = false,
                        includedAccountCount = 2,
                    ),
                    netWorthAmount = 4_650_000L,
                    netWorthCurrency = eur,
                    includedActiveAccountCount = 2,
                    accounts = listOf(
                        TotalsAccountOption(bank, eur, includedInNetWorth = true),
                        TotalsAccountOption(savings, eur, includedInNetWorth = true),
                    ),
                ),
                onNavigateBack = {},
                onSelectRange = {},
                onSelectTotalNetWorth = {},
                onSelectAccount = {},
            )
        }
    }
}
