package dev.jmakovicka.fintozzi.ui.planner.impl

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.planner.PlannedItemSource
import dev.jmakovicka.fintozzi.data.planner.PlannerPeriod
import dev.jmakovicka.fintozzi.data.planner.PlannerPeriodPreset
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.data.setup.SetupBootstrapSnapshot
import dev.jmakovicka.fintozzi.data.setup.SetupRequirement
import dev.jmakovicka.fintozzi.ui.common.AmountSign
import dev.jmakovicka.fintozzi.ui.common.EmptyStatePlaceholder
import dev.jmakovicka.fintozzi.ui.common.SetupBootstrapGuide
import dev.jmakovicka.fintozzi.ui.common.SetupBootstrapViewModel
import dev.jmakovicka.fintozzi.ui.common.TopBarTotalPill
import dev.jmakovicka.fintozzi.ui.common.amountColor
import dev.jmakovicka.fintozzi.ui.common.indicatorColor
import dev.jmakovicka.fintozzi.ui.common.rememberSetupRestoreLauncher
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import dev.jmakovicka.fintozzi.ui.theme.LocalFintozziColors
import kotlinx.datetime.LocalDate
import java.time.Instant as JavaInstant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.time.Instant

@Composable
internal fun PlannerScreen(
    onNavigateBack: () -> Unit,
    onOpenTransaction: (TransactionId) -> Unit,
    onOpenTotals: (PlannerPeriod) -> Unit,
    onSetupCurrencies: () -> Unit,
    onSetupAccounts: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PlannerViewModel = hiltViewModel(),
    setupViewModel: SetupBootstrapViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val setupUiState by setupViewModel.uiState.collectAsStateWithLifecycle()
    val onRestoreBackup = rememberSetupRestoreLauncher(setupViewModel)

    PlannerScreenContent(
        uiState = uiState,
        onNavigateBack = onNavigateBack,
        onSelectPeriod = viewModel::selectPeriod,
        onRowClick = onOpenTransaction,
        onTotalClick = { onOpenTotals(uiState.period) },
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
internal fun PlannerScreenContent(
    uiState: PlannerUiState,
    onNavigateBack: () -> Unit,
    onSelectPeriod: (PlannerPeriod) -> Unit,
    onRowClick: (TransactionId) -> Unit,
    onTotalClick: () -> Unit,
    modifier: Modifier = Modifier,
    setupSnapshot: SetupBootstrapSnapshot = SetupBootstrapSnapshot.ALL_READY,
    isSetupLoading: Boolean = false,
    onSetupCurrencies: () -> Unit = {},
    onSetupAccounts: () -> Unit = {},
    onRestoreBackup: () -> Unit = {},
) {
    var showPeriodSheet by remember { mutableStateOf(false) }

    val locale = LocalLocale.current.platformLocale
    val resources = LocalResources.current
    val dateFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    }
    val dateTimeFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withLocale(locale)
            .withZone(ZoneId.systemDefault())
    }

    val periodBannerText = remember(uiState.period, uiState.dateRange, dateFormatter, resources) {
        formatPlannerPeriodBanner(
            period = uiState.period,
            range = uiState.dateRange,
            dateFormatter = dateFormatter,
            resources = resources,
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.planner_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.blotter_filter_back),
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showPeriodSheet = true }) {
                        Icon(
                            imageVector = Icons.Default.FilterList,
                            contentDescription = stringResource(R.string.planner_filter_period),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    uiState.total?.let { total ->
                        val (valueText, valueColor) = when (total) {
                            is PlannerTotalUiModel.Value -> total.formattedAmount to amountColor(total.sign)
                            PlannerTotalUiModel.MissingRate -> {
                                stringResource(R.string.account_total_not_available) to MaterialTheme.colorScheme.error
                            }
                        }
                        TopBarTotalPill(
                            valueText = valueText,
                            valueColor = valueColor,
                            contentDescription = stringResource(R.string.planner_total_content_description),
                            onClick = onTotalClick,
                            modifier = Modifier.padding(start = 4.dp, end = 12.dp),
                        )
                    }
                },
                windowInsets = WindowInsets(0),
            )
        },
    ) { innerPadding ->
        val needsSetup = !uiState.isLoading &&
            !isSetupLoading &&
            uiState.items.isEmpty() &&
            !setupSnapshot.isSatisfied(SetupRequirement.ACCOUNTS)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (!needsSetup) {
                // Compact clickable period banner
                Surface(
                    onClick = { showPeriodSheet = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(
                        width = Dp.Hairline,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.CalendarMonth,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = periodBannerText,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            HorizontalDivider(
                thickness = Dp.Hairline,
                color = MaterialTheme.colorScheme.outlineVariant,
            )

            when {
                uiState.isLoading || (isSetupLoading && uiState.items.isEmpty()) -> {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
                needsSetup -> {
                    SetupBootstrapGuide(
                        requirement = SetupRequirement.ACCOUNTS,
                        snapshot = setupSnapshot,
                        onSetupCurrencies = onSetupCurrencies,
                        onRestoreBackup = onRestoreBackup,
                        onSetupAccounts = onSetupAccounts,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                }
                uiState.items.isEmpty() -> {
                    EmptyStatePlaceholder(
                        icon = Icons.Default.DateRange,
                        title = stringResource(R.string.planner_empty_title),
                        subtitle = stringResource(R.string.planner_empty_subtitle),
                        action = {
                            OutlinedButton(onClick = { showPeriodSheet = true }) {
                                Text(text = stringResource(R.string.planner_empty_change_period))
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(bottom = 24.dp),
                    ) {
                        itemsIndexed(
                            items = uiState.items,
                            key = { _, item -> item.stableKey },
                        ) { index, item ->
                            val formattedDateTime = remember(item.plannedDatetime, dateTimeFormatter) {
                                dateTimeFormatter.format(
                                    JavaInstant.ofEpochMilli(item.plannedDatetime.toEpochMilliseconds()),
                                )
                            }
                            PlannerListRow(
                                item = item,
                                formattedDateTime = formattedDateTime,
                                onClick = { onRowClick(item.transactionId) },
                            )
                            if (index < uiState.items.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 26.dp, end = 16.dp),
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

    if (showPeriodSheet) {
        PlannerPeriodBottomSheet(
            currentPeriod = uiState.period,
            firstDayOfWeek = uiState.firstDayOfWeek,
            onApply = { updated ->
                showPeriodSheet = false
                onSelectPeriod(updated)
            },
            onDismiss = { showPeriodSheet = false },
        )
    }
}

@Composable
private fun PlannerListRow(
    item: PlannerItemUiModel,
    formattedDateTime: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isScheduled = item.source == PlannedItemSource.SCHEDULED
    val indicatorColor = if (isScheduled) {
        MaterialTheme.colorScheme.primary
    } else {
        item.status.indicatorColor()
    }
    val amountTextColor = if (item.isTransfer) {
        LocalFintozziColors.current.transferAmount
    } else {
        amountColor(item.amountSign)
    }

    val topLabel = when {
        item.isTransfer -> stringResource(R.string.blotter_transfer)
        else -> item.accountTitle.orEmpty()
    }
    val resolvedTitle = item.title.ifBlank {
        when {
            item.isSplit -> stringResource(R.string.blotter_split_transaction)
            item.isTransfer -> stringResource(R.string.blotter_transfer)
            else -> stringResource(R.string.blotter_transaction)
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 12.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(48.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(indicatorColor),
        )

        Spacer(modifier = Modifier.width(10.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            if (topLabel.isNotBlank()) {
                Text(
                    text = topLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = resolvedTitle,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (isScheduled) {
                    Icon(
                        imageVector = if (item.isRecurring) Icons.Default.Repeat else Icons.Default.Event,
                        contentDescription = stringResource(R.string.planner_badge_scheduled),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(13.dp),
                    )
                }
                Text(
                    text = formattedDateTime,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Text(
            text = item.formattedAmount,
            style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.SemiBold,
            color = amountTextColor,
            maxLines = 1,
        )
    }
}

private val PREVIEW_T1 = Instant.fromEpochMilliseconds(1_795_680_000_000L) // Nov 27, 2026
private val PREVIEW_T2 = Instant.fromEpochMilliseconds(1_796_112_000_000L) // Dec 2, 2026
private val PREVIEW_T3 = Instant.fromEpochMilliseconds(1_796_544_000_000L) // Dec 7, 2026

@Preview(showBackground = true)
@Composable
private fun PlannerScreenPreview() {
    FintozziTheme {
        Surface {
            PlannerScreenContent(
                uiState = PlannerUiState(
                    isLoading = false,
                    period = PlannerPeriod.Preset(PlannerPeriodPreset.THIS_AND_NEXT_MONTH),
                    dateRange = LocalDate(2026, 11, 1)..LocalDate(2026, 12, 31),
                    items = listOf(
                        PlannerItemUiModel(
                            stableKey = "s1",
                            transactionId = TransactionId(1),
                            source = PlannedItemSource.SCHEDULED,
                            isRecurring = true,
                            isTransfer = false,
                            isSplit = false,
                            accountTitle = "Main Checking",
                            title = "Rent (Landlord Co)",
                            formattedAmount = "-1,200.00 €",
                            amountSign = AmountSign.NEGATIVE,
                            plannedDatetime = PREVIEW_T1,
                            status = TransactionStatus.UNRECONCILED,
                        ),
                        PlannerItemUiModel(
                            stableKey = "r2",
                            transactionId = TransactionId(2),
                            source = PlannedItemSource.REGULAR,
                            isRecurring = false,
                            isTransfer = false,
                            isSplit = false,
                            accountTitle = "Main Checking",
                            title = "Salary (Acme Corp)",
                            formattedAmount = "+3,400.00 €",
                            amountSign = AmountSign.POSITIVE,
                            plannedDatetime = PREVIEW_T2,
                            status = TransactionStatus.PENDING,
                        ),
                        PlannerItemUiModel(
                            stableKey = "s3",
                            transactionId = TransactionId(3),
                            source = PlannedItemSource.SCHEDULED,
                            isRecurring = true,
                            isTransfer = true,
                            isSplit = false,
                            accountTitle = null,
                            title = "Main Checking » Savings",
                            formattedAmount = "500.00 €",
                            amountSign = AmountSign.ZERO,
                            plannedDatetime = PREVIEW_T3,
                            status = TransactionStatus.UNRECONCILED,
                        ),
                    ),
                    total = PlannerTotalUiModel.Value(
                        formattedAmount = "+2,200.00 €",
                        sign = AmountSign.POSITIVE,
                    ),
                ),
                onNavigateBack = {},
                onSelectPeriod = {},
                onRowClick = {},
                onTotalClick = {},
            )
        }
    }
}
