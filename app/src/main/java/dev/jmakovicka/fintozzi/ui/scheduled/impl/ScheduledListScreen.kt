package dev.jmakovicka.fintozzi.ui.scheduled.impl

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalResources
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
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledFrequency
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledMonthlyPattern
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledRecurrence
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.data.setup.SetupBootstrapSnapshot
import dev.jmakovicka.fintozzi.data.setup.SetupRequirement
import dev.jmakovicka.fintozzi.ui.common.AmountSign
import dev.jmakovicka.fintozzi.ui.common.EmptyStatePlaceholder
import dev.jmakovicka.fintozzi.ui.common.FloatingBottomBar
import dev.jmakovicka.fintozzi.ui.common.FuzzySearchMatcher
import dev.jmakovicka.fintozzi.ui.common.PickerSearchField
import dev.jmakovicka.fintozzi.ui.common.SetupBootstrapGuide
import dev.jmakovicka.fintozzi.ui.common.SetupBootstrapViewModel
import dev.jmakovicka.fintozzi.ui.common.TransactionEntryKind
import dev.jmakovicka.fintozzi.ui.common.amountColor
import dev.jmakovicka.fintozzi.ui.common.formatScheduledRecurrenceShort
import dev.jmakovicka.fintozzi.ui.common.rememberScrollAwareVisibilityState
import dev.jmakovicka.fintozzi.ui.common.rememberSetupRestoreLauncher
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import dev.jmakovicka.fintozzi.ui.theme.LocalFintozziColors
import dev.jmakovicka.fintozzi.ui.theme.increaseFontSize
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import java.time.Instant as JavaInstant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.time.Instant

@Composable
internal fun ScheduledListScreen(
    onNavigateBack: () -> Unit,
    onNewScheduledTransaction: () -> Unit,
    onNewScheduledTransfer: () -> Unit,
    onEditScheduledTransaction: (TransactionId) -> Unit,
    onSetupCurrencies: () -> Unit,
    onSetupAccounts: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ScheduledListViewModel = hiltViewModel(),
    setupViewModel: SetupBootstrapViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val setupUiState by setupViewModel.uiState.collectAsStateWithLifecycle()
    val onRestoreBackup = rememberSetupRestoreLauncher(setupViewModel)
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                ScheduledUiEvent.TransactionPostedNow -> {
                    snackbarHostState.showSnackbar(resources.getString(R.string.scheduled_post_now_success))
                }
                ScheduledUiEvent.ActionFailed -> {
                    snackbarHostState.showSnackbar(resources.getString(R.string.scheduled_action_error))
                }
            }
        }
    }

    ScheduledListScreenContent(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onNavigateBack = onNavigateBack,
        onToggleSearch = viewModel::toggleSearch,
        onSearchQueryChanged = viewModel::onSearchQueryChanged,
        onRowClick = viewModel::onRowClick,
        onDismissDetails = viewModel::dismissDetails,
        onNewScheduledTransaction = onNewScheduledTransaction,
        onNewScheduledTransfer = onNewScheduledTransfer,
        onEditScheduledTransaction = { id ->
            viewModel.dismissDetails()
            onEditScheduledTransaction(id)
        },
        onPostNow = viewModel::postTransactionNow,
        onDeleteScheduledTransaction = viewModel::deleteScheduledTransaction,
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
internal fun ScheduledListScreenContent(
    uiState: ScheduledListUiState,
    snackbarHostState: SnackbarHostState,
    onNavigateBack: () -> Unit,
    onToggleSearch: () -> Unit,
    onSearchQueryChanged: (String) -> Unit,
    onRowClick: (TransactionId) -> Unit,
    onDismissDetails: () -> Unit,
    onNewScheduledTransaction: () -> Unit,
    onNewScheduledTransfer: () -> Unit,
    onEditScheduledTransaction: (TransactionId) -> Unit,
    onPostNow: (TransactionId) -> Unit,
    onDeleteScheduledTransaction: (TransactionId) -> Unit,
    modifier: Modifier = Modifier,
    setupSnapshot: SetupBootstrapSnapshot = SetupBootstrapSnapshot.ALL_READY,
    isSetupLoading: Boolean = false,
    onSetupCurrencies: () -> Unit = {},
    onSetupAccounts: () -> Unit = {},
    onRestoreBackup: () -> Unit = {},
) {
    val listState = rememberLazyListState()
    val scrollVisibility = rememberScrollAwareVisibilityState(listState)
    var pendingDeleteId by remember { mutableStateOf<TransactionId?>(null) }

    val locale = LocalLocale.current.platformLocale
    val resources = LocalResources.current
    val dateTimeFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withLocale(locale)
            .withZone(ZoneId.systemDefault())
    }

    val displayedItems = remember(uiState.items, uiState.searchQuery) {
        FuzzySearchMatcher.filterAndRank(
            items = uiState.items,
            query = uiState.searchQuery,
            primaryText = { it.title },
            secondaryText = { it.searchMetadata },
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.scheduled_title),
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
                    if (uiState.items.isNotEmpty() || uiState.isSearchVisible) {
                        IconButton(onClick = onToggleSearch) {
                            Icon(
                                imageVector = if (uiState.isSearchVisible) Icons.Default.Close else Icons.Default.Search,
                                contentDescription = stringResource(R.string.scheduled_search_hint),
                            )
                        }
                    }
                },
                windowInsets = WindowInsets(0),
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .nestedScroll(scrollVisibility.nestedScrollConnection),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                HorizontalDivider(
                    thickness = Dp.Hairline,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )

                if (uiState.isSearchVisible) {
                    PickerSearchField(
                        query = uiState.searchQuery,
                        onQueryChange = onSearchQueryChanged,
                        placeholder = stringResource(R.string.scheduled_search_hint),
                    )
                }

                val needsSetup = !uiState.isLoading &&
                    !isSetupLoading &&
                    uiState.items.isEmpty() &&
                    !setupSnapshot.isSatisfied(SetupRequirement.ACCOUNTS)

                when {
                    uiState.isLoading || (isSetupLoading && uiState.items.isEmpty()) -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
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
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    uiState.items.isEmpty() -> {
                        EmptyStatePlaceholder(
                            icon = Icons.Default.Schedule,
                            title = stringResource(R.string.scheduled_empty_title),
                            subtitle = stringResource(R.string.scheduled_empty_subtitle),
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    displayedItems.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.scheduled_no_matches),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                    else -> {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 96.dp),
                        ) {
                            itemsIndexed(
                                items = displayedItems,
                                key = { _, item -> item.id.value },
                            ) { index, item ->
                                val scheduleText = remember(item, dateTimeFormatter, resources, locale) {
                                    formatScheduledRowSubtitle(item, dateTimeFormatter, resources, locale)
                                }
                                ScheduledListRow(
                                    item = item,
                                    scheduleSubtitle = scheduleText,
                                    onClick = { onRowClick(item.id) },
                                )
                                if (index < displayedItems.lastIndex) {
                                    HorizontalDivider(
                                        thickness = Dp.Hairline,
                                        color = MaterialTheme.colorScheme.outlineVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val showFab = uiState.items.isNotEmpty() ||
                (!isSetupLoading && setupSnapshot.isSatisfied(SetupRequirement.ACCOUNTS))
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
            ) {
                SnackbarHost(hostState = snackbarHostState)
                if (showFab) {
                    FloatingBottomBar(
                        visible = scrollVisibility.isVisible,
                        trailingContent = {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SmallFloatingActionButton(
                                    onClick = onNewScheduledTransfer,
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.SwapHoriz,
                                        contentDescription = stringResource(R.string.scheduled_new_transfer),
                                    )
                                }
                                FloatingActionButton(onClick = onNewScheduledTransaction) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = stringResource(R.string.scheduled_new_transaction),
                                    )
                                }
                            }
                        },
                    )
                }
            }
        }
    }

    uiState.selectedDetails?.let { details ->
        ScheduledActionsBottomSheet(
            details = details,
            onDismiss = onDismissDetails,
            onActionClick = { action ->
                when (action) {
                    ScheduledQuickAction.EDIT -> onEditScheduledTransaction(details.id)
                    ScheduledQuickAction.POST_NOW -> onPostNow(details.id)
                    ScheduledQuickAction.DELETE -> {
                        onDismissDetails()
                        pendingDeleteId = details.id
                    }
                }
            },
        )
    }

    pendingDeleteId?.let { idToDelete ->
        AlertDialog(
            onDismissRequest = { pendingDeleteId = null },
            title = { Text(stringResource(R.string.scheduled_delete_title)) },
            text = { Text(stringResource(R.string.scheduled_delete_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteId = null
                        onDeleteScheduledTransaction(idToDelete)
                    },
                ) {
                    Text(
                        text = stringResource(R.string.blotter_action_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteId = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun ScheduledListRow(
    item: ScheduledListItemUiModel,
    scheduleSubtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val overline = item.accountTitle ?: stringResource(R.string.blotter_transfer)
    val hasExplicitTitle = item.title.isNotEmpty()
    val displayTitle = when {
        hasExplicitTitle -> item.title
        item.kind == TransactionEntryKind.SPLIT -> stringResource(R.string.blotter_split_transaction)
        else -> stringResource(R.string.blotter_no_category)
    }
    val titleColor = if (hasExplicitTitle || item.kind == TransactionEntryKind.SPLIT) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val indicatorColor = if (item.isUpcoming) {
        LocalFintozziColors.current.futureDate
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }
    val scheduleTextColor = if (item.isUpcoming) {
        LocalFintozziColors.current.futureDate
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val amountTextColor = if (item.isTransfer) {
        LocalFintozziColors.current.transferAmount
    } else {
        amountColor(item.amountSign)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clickable(onClick = onClick)
            .padding(start = 12.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .fillMaxHeight()
                .padding(vertical = 1.dp)
                .clip(CircleShape)
                .background(indicatorColor),
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 10.dp, end = 10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = overline,
                    style = MaterialTheme.typography.labelSmall.increaseFontSize(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.recurrence != null) {
                    Icon(
                        imageVector = Icons.Default.Repeat,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(12.dp),
                    )
                }
            }
            Text(
                text = displayTitle,
                style = MaterialTheme.typography.titleSmall.increaseFontSize(),
                color = titleColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = scheduleSubtitle,
                style = MaterialTheme.typography.bodySmall.increaseFontSize().copy(
                    fontWeight = if (item.isUpcoming) FontWeight.Medium else FontWeight.Normal,
                ),
                color = scheduleTextColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                val icon = item.kind.icon()
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = item.kind.iconColor(),
                        modifier = Modifier.size(15.dp),
                    )
                }
                Text(
                    text = item.formattedAmount,
                    style = MaterialTheme.typography.titleSmall.increaseFontSize().copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = amountTextColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    softWrap = false,
                )
            }
            if (!item.isNotificationsEnabled) {
                Icon(
                    imageVector = Icons.Default.NotificationsOff,
                    contentDescription = stringResource(R.string.scheduled_notifications_off),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

private fun formatScheduledRowSubtitle(
    item: ScheduledListItemUiModel,
    formatter: DateTimeFormatter,
    resources: android.content.res.Resources,
    locale: Locale,
): String {
    val next = item.nextOccurrence
    val datePart = when {
        next == null -> resources.getString(R.string.scheduled_expired)
        item.recurrence != null -> {
            val formatted = formatter.format(JavaInstant.ofEpochMilli(next.toEpochMilliseconds()))
            resources.getString(R.string.scheduled_next_run, formatted)
        }
        item.isUpcoming -> {
            val formatted = formatter.format(JavaInstant.ofEpochMilli(next.toEpochMilliseconds()))
            resources.getString(R.string.scheduled_one_time_at, formatted)
        }
        else -> {
            val formatted = formatter.format(JavaInstant.ofEpochMilli(next.toEpochMilliseconds()))
            resources.getString(R.string.scheduled_past_due, formatted)
        }
    }
    return if (item.recurrence != null) {
        val shortRule = formatScheduledRecurrenceShort(item.recurrence, resources, locale)
        "$datePart \u2022 $shortRule"
    } else {
        datePart
    }
}

private val PreviewInstantNext1 = Instant.fromEpochMilliseconds(1_796_115_600_000L) // 2026-12-01 09:00 UTC
private val PreviewInstantNext2 = Instant.fromEpochMilliseconds(1_797_325_200_000L) // 2026-12-15 09:00 UTC
private val PreviewInstantPast = Instant.fromEpochMilliseconds(1_760_000_000_000L)

@Preview(showBackground = true)
@Composable
private fun ScheduledListScreenPreview() {
    val sampleItems = listOf(
        ScheduledListItemUiModel(
            id = TransactionId(1L),
            kind = TransactionEntryKind.EXPENSE,
            accountTitle = "Main Checking",
            title = "Rent (Landlord Co: Apartment)",
            formattedAmount = "-1,200.00 €",
            amountSign = AmountSign.NEGATIVE,
            isTransfer = false,
            datetime = PreviewInstantNext1,
            nextOccurrence = PreviewInstantNext1,
            isUpcoming = true,
            recurrence = ScheduledRecurrence(
                frequency = ScheduledFrequency.MONTHLY,
                startDate = LocalDate(2026, 12, 1),
                startTime = LocalTime(9, 0),
                monthlyPattern = ScheduledMonthlyPattern.EVERY_NTH_DAY,
                monthlyDayOfMonth = 1,
            ),
            isNotificationsEnabled = true,
            status = TransactionStatus.UNRECONCILED,
            searchMetadata = "",
        ),
        ScheduledListItemUiModel(
            id = TransactionId(2L),
            kind = TransactionEntryKind.TRANSFER,
            accountTitle = null,
            title = "Main Checking » Savings",
            formattedAmount = "500.00 €",
            amountSign = AmountSign.NEGATIVE,
            isTransfer = true,
            datetime = PreviewInstantNext2,
            nextOccurrence = PreviewInstantNext2,
            isUpcoming = true,
            recurrence = ScheduledRecurrence(
                frequency = ScheduledFrequency.MONTHLY,
                startDate = LocalDate(2026, 12, 15),
                startTime = LocalTime(9, 0),
                monthlyPattern = ScheduledMonthlyPattern.EVERY_NTH_DAY,
                monthlyDayOfMonth = 15,
            ),
            isNotificationsEnabled = false,
            status = TransactionStatus.PENDING,
            searchMetadata = "",
        ),
        ScheduledListItemUiModel(
            id = TransactionId(3L),
            kind = TransactionEntryKind.INCOME,
            accountTitle = "Main Checking",
            title = "Bonus (Acme Corp)",
            formattedAmount = "+850.00 €",
            amountSign = AmountSign.POSITIVE,
            isTransfer = false,
            datetime = PreviewInstantPast,
            nextOccurrence = null,
            isUpcoming = false,
            recurrence = null,
            isNotificationsEnabled = true,
            status = TransactionStatus.UNRECONCILED,
            searchMetadata = "",
        ),
    )

    FintozziTheme {
        Surface {
            ScheduledListScreenContent(
                uiState = ScheduledListUiState(isLoading = false, items = sampleItems),
                snackbarHostState = remember { SnackbarHostState() },
                onNavigateBack = {},
                onToggleSearch = {},
                onSearchQueryChanged = {},
                onRowClick = {},
                onDismissDetails = {},
                onNewScheduledTransaction = {},
                onNewScheduledTransfer = {},
                onEditScheduledTransaction = {},
                onPostNow = {},
                onDeleteScheduledTransaction = {},
            )
        }
    }
}
