package dev.jmakovicka.fintozzi.ui.blotter.impl

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterCriteria
import dev.jmakovicka.fintozzi.data.blotter.BlotterFormatting
import dev.jmakovicka.fintozzi.data.blotter.BlotterPeriod
import dev.jmakovicka.fintozzi.data.blotter.PeriodPreset
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.ui.common.FloatingBottomBar
import dev.jmakovicka.fintozzi.ui.common.LazyColumnFastScrollbar
import dev.jmakovicka.fintozzi.ui.common.TopBarTotalPill
import dev.jmakovicka.fintozzi.ui.common.formatPeriodLabel
import dev.jmakovicka.fintozzi.ui.common.indicatorColor
import dev.jmakovicka.fintozzi.ui.common.rememberScrollAwareVisibilityState
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import dev.jmakovicka.fintozzi.ui.theme.LocalFintozziColors
import dev.jmakovicka.fintozzi.ui.theme.increaseFontSize
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.time.Clock
import kotlin.time.Instant

@Composable
internal fun BlotterScreen(
    viewModel: BlotterViewModel,
    onEditTransactionClick: (TransactionId) -> Unit,
    onNewTransactionClick: (AccountId?) -> Unit,
    onNewTransferClick: (AccountId?) -> Unit,
    onNewTemplateClick: (AccountId?) -> Unit,
    onTotalClick: (BlotterFilterCriteria, String?) -> Unit,
    modifier: Modifier = Modifier,
    initialAccountTitle: String? = null,
    isFilterEnabled: Boolean = viewModel.isFilterEditable,
    onNavigateBack: (() -> Unit)? = null,
) {
    val pagingItems = viewModel.items.collectAsLazyPagingItems()
    val total by viewModel.total.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val selectedAccountTitle by viewModel.selectedAccountTitle.collectAsStateWithLifecycle()
    val selectedTransactionInfo by viewModel.selectedTransactionInfo.collectAsStateWithLifecycle()
    val templates by viewModel.templates.collectAsStateWithLifecycle()
    val filterOptions = if (isFilterEnabled) {
        viewModel.filterOptions.collectAsStateWithLifecycle().value
    } else {
        BlotterFilterOptions()
    }
    val isInitialLoading = pagingItems.loadState.refresh is LoadState.Loading
    val now = remember(pagingItems.loadState.refresh) { Clock.System.now() }

    var filterSheetPage by remember { mutableStateOf<BlotterFilterPage?>(null) }
    var showTemplatePicker by remember { mutableStateOf(false) }
    var pendingSaveAsTemplate by remember { mutableStateOf<BlotterTransactionInfoUiModel?>(null) }
    var pendingDeleteTransaction by remember { mutableStateOf<BlotterTransactionInfoUiModel?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current

    LaunchedEffect(viewModel) {
        var snackbarJob: Job? = null
        viewModel.uiEvents.collect { event ->
            when (event) {
                is BlotterUiEvent.OpenTransactionEditor -> {
                    onEditTransactionClick(event.transactionId)
                }
                is BlotterUiEvent.TransactionDuplicated,
                is BlotterUiEvent.SavedAsTemplate,
                is BlotterUiEvent.CreatedFromTemplate -> {
                    snackbarJob?.cancel()
                    snackbarHostState.currentSnackbarData?.dismiss()
                    val (messageRes, targetId) = when (event) {
                        is BlotterUiEvent.TransactionDuplicated -> {
                            R.string.blotter_duplicate_success to event.transactionId
                        }
                        is BlotterUiEvent.SavedAsTemplate -> {
                            R.string.blotter_save_as_template_success to event.templateId
                        }
                        is BlotterUiEvent.CreatedFromTemplate -> {
                            R.string.blotter_created_from_template_success to event.transactionId
                        }
                    }
                    snackbarJob = this@LaunchedEffect.launch {
                        val result = snackbarHostState.showSnackbar(
                            message = resources.getString(messageRes),
                            actionLabel = resources.getString(R.string.blotter_action_edit),
                            duration = SnackbarDuration.Short,
                        )
                        if (result == SnackbarResult.ActionPerformed) {
                            onEditTransactionClick(targetId)
                        }
                    }
                }
            }
        }
    }

    BlotterScreenContent(
        itemCount = pagingItems.itemCount,
        itemKey = pagingItems.itemKey { it.id.value },
        itemAt = { index -> pagingItems[index] },
        isInitialLoading = isInitialLoading,
        total = total,
        filter = filter,
        filterOptions = filterOptions,
        now = now,
        accountTitle = selectedAccountTitle ?: initialAccountTitle,
        isFilterEnabled = isFilterEnabled,
        onNavigateBack = onNavigateBack,
        snackbarHostState = snackbarHostState,
        onTransactionClick = viewModel::selectTransaction,
        onSearchClick = {},
        onFilterClick = {
            if (isFilterEnabled) {
                filterSheetPage = BlotterFilterPage.OVERVIEW
            }
        },
        onEditFilterPage = { page ->
            if (isFilterEnabled) {
                filterSheetPage = page
            }
        },
        onUpdateFilter = viewModel::applyFilter,
        onClearFilters = viewModel::clearFilter,
        onTotalClick = { onTotalClick(filter, selectedAccountTitle ?: initialAccountTitle) },
        onNewTransactionClick = { onNewTransactionClick(filter.accountId) },
        onNewTransferClick = { onNewTransferClick(filter.accountId) },
        onNewFromTemplateClick = { showTemplatePicker = true },
        modifier = modifier,
    )

    selectedTransactionInfo?.let { transactionInfo ->
        BlotterActionsBottomSheet(
            transaction = transactionInfo,
            now = now,
            onDismiss = viewModel::dismissTransactionActions,
            onActionClick = { action ->
                viewModel.dismissTransactionActions()
                when (action) {
                    BlotterQuickAction.EDIT -> onEditTransactionClick(transactionInfo.id)
                    BlotterQuickAction.DUPLICATE -> viewModel.duplicateTransaction(transactionInfo.id)
                    BlotterQuickAction.SAVE_AS_TEMPLATE -> pendingSaveAsTemplate = transactionInfo
                    BlotterQuickAction.CLEAR -> viewModel.clearTransaction(transactionInfo.id)
                    BlotterQuickAction.RECONCILE -> viewModel.reconcileTransaction(transactionInfo.id)
                    BlotterQuickAction.DELETE -> pendingDeleteTransaction = transactionInfo
                }
            },
        )
    }

    pendingSaveAsTemplate?.let { txForTemplate ->
        val defaultName = suggestTemplateName(
            transaction = txForTemplate,
            transferFallback = stringResource(R.string.blotter_transfer),
            splitFallback = stringResource(R.string.blotter_split_transaction),
            transactionFallback = stringResource(R.string.blotter_transaction),
        )
        SaveAsTemplateDialog(
            initialName = defaultName,
            onConfirm = { templateName ->
                pendingSaveAsTemplate = null
                viewModel.saveAsTemplate(txForTemplate.id, templateName)
            },
            onDismiss = { pendingSaveAsTemplate = null },
        )
    }

    pendingDeleteTransaction?.let { txToDelete ->
        val titleRes = when (txToDelete.kind) {
            BlotterEntryKind.TRANSFER -> R.string.blotter_delete_transfer_confirm_title
            BlotterEntryKind.SPLIT -> R.string.blotter_delete_split_confirm_title
            else -> R.string.blotter_delete_confirm_title
        }
        val messageRes = if (txToDelete.kind == BlotterEntryKind.SPLIT) {
            R.string.blotter_delete_split_confirm_message
        } else {
            R.string.blotter_delete_confirm_message
        }

        AlertDialog(
            onDismissRequest = { pendingDeleteTransaction = null },
            icon = {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            },
            title = {
                Text(text = stringResource(titleRes))
            },
            text = {
                Text(
                    text = stringResource(
                        messageRes,
                        txToDelete.formattedPrimaryAmount,
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteTransaction = null
                        viewModel.deleteTransaction(txToDelete.id)
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Text(text = stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteTransaction = null }) {
                    Text(text = stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (showTemplatePicker) {
        SelectTemplateBottomSheet(
            templates = templates,
            onSelectTemplate = { templateId, editAfterCreation ->
                showTemplatePicker = false
                viewModel.createFromTemplate(
                    templateId = templateId,
                    editAfterCreation = editAfterCreation,
                )
            },
            onEditTemplate = { templateId ->
                showTemplatePicker = false
                onEditTransactionClick(templateId)
            },
            onCreateTemplate = {
                showTemplatePicker = false
                onNewTemplateClick(filter.accountId)
            },
            onDismiss = { showTemplatePicker = false },
        )
    }

    if (isFilterEnabled) {
        filterSheetPage?.let { initialPage ->
            BlotterFilterBottomSheet(
                currentFilter = filter,
                options = filterOptions,
                initialPage = initialPage,
                onApply = { updated ->
                    viewModel.applyFilter(updated)
                    filterSheetPage = null
                },
                onDismiss = { filterSheetPage = null },
            )
        }
    }
}

internal fun suggestTemplateName(
    transaction: BlotterTransactionInfoUiModel,
    transferFallback: String,
    splitFallback: String,
    transactionFallback: String,
): String {
    transaction.note?.trim()?.takeIf(String::isNotEmpty)?.let { return it }
    transaction.payeeTitle?.trim()?.takeIf(String::isNotEmpty)?.let { return it }
    if (transaction.kind == BlotterEntryKind.TRANSFER) {
        val from = transaction.fromAccountTitle?.trim().orEmpty()
        val to = transaction.toAccountTitle?.trim().orEmpty()
        if (from.isNotEmpty() && to.isNotEmpty()) {
            return BlotterFormatting.formatTransferTitle(from, to)
        }
    }
    transaction.categoryTitle?.trim()?.takeIf(String::isNotEmpty)?.let { return it }
    transaction.headerTitle?.trim()?.takeIf(String::isNotEmpty)?.let { return it }
    return when (transaction.kind) {
        BlotterEntryKind.TRANSFER -> transferFallback
        BlotterEntryKind.SPLIT -> splitFallback
        else -> transactionFallback
    }
}

@Composable
private fun SaveAsTemplateDialog(
    initialName: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    var showError by remember { mutableStateOf(false) }

    fun submit() {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            showError = true
        } else {
            onConfirm(trimmed)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Default.BookmarkAdd,
                contentDescription = null,
            )
        },
        title = {
            Text(text = stringResource(R.string.blotter_action_save_as_template))
        },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it
                    if (showError) showError = false
                },
                label = { Text(stringResource(R.string.transaction_edit_template_name_label)) },
                singleLine = true,
                isError = showError,
                supportingText = if (showError) {
                    { Text(stringResource(R.string.transaction_edit_template_name_error)) }
                } else {
                    null
                },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = ::submit) {
                Text(text = stringResource(R.string.transaction_edit_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_cancel))
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BlotterScreenContent(
    itemCount: Int,
    itemKey: (Int) -> Any,
    itemAt: (Int) -> BlotterListItemUiModel?,
    isInitialLoading: Boolean,
    total: BlotterTotalUiModel?,
    filter: BlotterFilterCriteria,
    filterOptions: BlotterFilterOptions,
    now: Instant,
    onTransactionClick: (BlotterListItemUiModel) -> Unit,
    onSearchClick: () -> Unit,
    onFilterClick: () -> Unit,
    onEditFilterPage: (BlotterFilterPage) -> Unit,
    onUpdateFilter: (BlotterFilterCriteria) -> Unit,
    onClearFilters: () -> Unit,
    onTotalClick: () -> Unit,
    onNewTransactionClick: () -> Unit,
    onNewTransferClick: () -> Unit,
    onNewFromTemplateClick: () -> Unit,
    modifier: Modifier = Modifier,
    accountTitle: String? = null,
    isFilterEnabled: Boolean = true,
    onNavigateBack: (() -> Unit)? = null,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    val locale = LocalLocale.current.platformLocale
    val dateTimeFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withLocale(locale)
            .withZone(ZoneId.systemDefault())
    }
    val dateFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            .withLocale(locale)
            .withZone(ZoneId.systemDefault())
    }
    val listState = rememberLazyListState()
    val scrollVisibility = rememberScrollAwareVisibilityState(listState = listState)
    val isScrolled by remember(listState) {
        derivedStateOf { listState.canScrollBackward }
    }

    val selectedAccountTitle = remember(accountTitle, filter.accountId, filterOptions.accounts) {
        accountTitle ?: filter.accountId?.let { id ->
            filterOptions.accounts.firstOrNull { it.id == id }?.title
        }
    }
    val headingTitle = selectedAccountTitle ?: stringResource(R.string.nav_blotter)
    val showActiveFilterChips = isFilterEnabled && filter.isActive

    Column(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollVisibility.nestedScrollConnection),
    ) {
        TopAppBar(
            navigationIcon = {
                if (onNavigateBack != null) {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.totals_breakdown_back),
                        )
                    }
                }
            },
            title = {
                Text(
                    text = headingTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            actions = {
                IconButton(onClick = onSearchClick) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = stringResource(R.string.blotter_search),
                    )
                }
                if (isFilterEnabled) {
                    IconButton(onClick = onFilterClick) {
                        if (filter.isActive) {
                            BadgedBox(
                                badge = {
                                    Badge {
                                        Text(text = filter.activeCount.toString())
                                    }
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Default.FilterList,
                                    contentDescription = stringResource(R.string.blotter_filter),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        } else {
                            Icon(
                                imageVector = Icons.Default.FilterList,
                                contentDescription = stringResource(R.string.blotter_filter),
                            )
                        }
                    }
                }
                if (total != null) {
                    val (valueText, valueColor) = when (total) {
                        is BlotterTotalUiModel.Value -> total.formattedAmount to blotterAmountColor(total.tone)
                        BlotterTotalUiModel.MissingRate -> {
                            stringResource(R.string.account_total_not_available) to MaterialTheme.colorScheme.error
                        }
                    }
                    TopBarTotalPill(
                        valueText = valueText,
                        valueColor = valueColor,
                        contentDescription = stringResource(R.string.blotter_total_content_description),
                        onClick = onTotalClick,
                        modifier = Modifier.padding(start = 4.dp, end = 12.dp),
                    )
                }
            },
            windowInsets = WindowInsets(0),
        )

        if (showActiveFilterChips) {
            ActiveFilterChipRow(
                filter = filter,
                options = filterOptions,
                dateFormatter = dateFormatter,
                onEditPage = onEditFilterPage,
                onUpdateFilter = onUpdateFilter,
                onClearAll = onClearFilters,
            )
        }

        if (isScrolled || showActiveFilterChips) {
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
            if (!isInitialLoading && itemCount == 0) {
                EmptyBlotterState(
                    isFiltered = showActiveFilterChips,
                    onClearFilters = onClearFilters,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 32.dp)
                        .padding(bottom = 88.dp),
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 96.dp),
                ) {
                    items(
                        count = itemCount,
                        key = itemKey,
                    ) { index ->
                        val item = itemAt(index)
                        if (item != null) {
                            BlotterListRow(
                                item = item,
                                formattedDateTime = formatBlotterDateTime(item.datetime, dateTimeFormatter),
                                isFuture = item.datetime > now,
                                onClick = { onTransactionClick(item) },
                            )
                        } else {
                            BlotterPlaceholderRow()
                        }
                        if (index < itemCount - 1) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 26.dp, end = 16.dp),
                                thickness = Dp.Hairline,
                                color = MaterialTheme.colorScheme.outlineVariant,
                            )
                        }
                    }
                }

                LazyColumnFastScrollbar(
                    listState = listState,
                    onDraggingChanged = { dragging ->
                        if (dragging) scrollVisibility.hide()
                    },
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
            ) {
                SnackbarHost(hostState = snackbarHostState)
                FloatingBottomBar(
                    visible = scrollVisibility.isVisible,
                    trailingContent = {
                        BlotterFloatingActions(
                            onNewTransactionClick = onNewTransactionClick,
                            onNewTransferClick = onNewTransferClick,
                            onNewFromTemplateClick = onNewFromTemplateClick,
                        )
                    },
                )
            }
        }
    }
}

private data class ActiveFilterChipModel(
    val key: String,
    val label: String,
    val page: BlotterFilterPage,
    val onRemove: () -> Unit,
)

@Composable
internal fun ActiveFilterChipRow(
    filter: BlotterFilterCriteria,
    options: BlotterFilterOptions,
    dateFormatter: DateTimeFormatter,
    onEditPage: (BlotterFilterPage) -> Unit,
    onUpdateFilter: (BlotterFilterCriteria) -> Unit,
    onClearAll: () -> Unit,
    showPeriodFilter: Boolean = true,
) {
    val chips = buildList {
        if (showPeriodFilter) {
            filter.period?.let { period ->
                add(
                    ActiveFilterChipModel(
                        key = "period",
                        label = formatPeriodLabel(period, dateFormatter),
                        page = BlotterFilterPage.PERIOD,
                        onRemove = { onUpdateFilter(filter.copy(period = null)) },
                    ),
                )
            }
        }
        filter.accountId?.let { id ->
            val label = options.accounts.firstOrNull { it.id == id }?.title
                ?: stringResource(R.string.blotter_filter_account)
            add(
                ActiveFilterChipModel(
                    key = "account",
                    label = label,
                    page = BlotterFilterPage.ACCOUNT,
                    onRemove = { onUpdateFilter(filter.copy(accountId = null)) },
                ),
            )
        }
        filter.currencyId?.let { id ->
            val label = options.currencies.firstOrNull { it.id == id }?.name
                ?: stringResource(R.string.blotter_filter_currency)
            add(
                ActiveFilterChipModel(
                    key = "currency",
                    label = label,
                    page = BlotterFilterPage.CURRENCY,
                    onRemove = { onUpdateFilter(filter.copy(currencyId = null)) },
                ),
            )
        }
        if (filter.categoryIds.isNotEmpty()) {
            val label = formatMultiSelectSummary(
                options.categories.filter { it.id in filter.categoryIds }.map { it.title },
            ) ?: stringResource(R.string.blotter_filter_categories)
            add(
                ActiveFilterChipModel(
                    key = "categories",
                    label = label,
                    page = BlotterFilterPage.CATEGORIES,
                    onRemove = { onUpdateFilter(filter.copy(categoryIds = emptySet())) },
                ),
            )
        }
        if (filter.payeeIds.isNotEmpty()) {
            val label = formatMultiSelectSummary(
                options.payees.filter { it.id in filter.payeeIds }.map { it.title },
            ) ?: stringResource(R.string.blotter_filter_payees)
            add(
                ActiveFilterChipModel(
                    key = "payees",
                    label = label,
                    page = BlotterFilterPage.PAYEES,
                    onRemove = { onUpdateFilter(filter.copy(payeeIds = emptySet())) },
                ),
            )
        }
        if (filter.projectIds.isNotEmpty()) {
            val label = formatMultiSelectSummary(
                options.projects.filter { it.id in filter.projectIds }.map { it.title },
            ) ?: stringResource(R.string.blotter_filter_projects)
            add(
                ActiveFilterChipModel(
                    key = "projects",
                    label = label,
                    page = BlotterFilterPage.PROJECTS,
                    onRemove = { onUpdateFilter(filter.copy(projectIds = emptySet())) },
                ),
            )
        }
        if (filter.locationIds.isNotEmpty()) {
            val label = formatMultiSelectSummary(
                options.locations.filter { it.id in filter.locationIds }.map { it.name },
            ) ?: stringResource(R.string.blotter_filter_locations)
            add(
                ActiveFilterChipModel(
                    key = "locations",
                    label = label,
                    page = BlotterFilterPage.LOCATIONS,
                    onRemove = { onUpdateFilter(filter.copy(locationIds = emptySet())) },
                ),
            )
        }
        filter.normalizedNoteQuery?.let { note ->
            add(
                ActiveFilterChipModel(
                    key = "note",
                    label = stringResource(R.string.blotter_filter_note_summary, note),
                    page = BlotterFilterPage.NOTE,
                    onRemove = { onUpdateFilter(filter.copy(noteQuery = null)) },
                ),
            )
        }
        filter.status?.let { status ->
            add(
                ActiveFilterChipModel(
                    key = "status",
                    label = stringResource(status.labelRes()),
                    page = BlotterFilterPage.STATUS,
                    onRemove = { onUpdateFilter(filter.copy(status = null)) },
                ),
            )
        }
    }

    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(chips, key = { it.key }) { chip ->
            InputChip(
                selected = true,
                onClick = { onEditPage(chip.page) },
                label = {
                    Text(
                        text = chip.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                trailingIcon = {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.blotter_filter_remove),
                        modifier = Modifier
                            .size(16.dp)
                            .clickable(onClick = chip.onRemove),
                    )
                },
            )
        }
        if (chips.size > 1) {
            item(key = "clear_all") {
                TextButton(onClick = onClearAll) {
                    Text(text = stringResource(R.string.blotter_filter_clear_all))
                }
            }
        }
    }
}

@Composable
private fun BlotterFloatingActions(
    onNewTransactionClick: () -> Unit,
    onNewTransferClick: () -> Unit,
    onNewFromTemplateClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SmallFloatingActionButton(
            onClick = onNewFromTemplateClick,
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ) {
            Icon(
                imageVector = Icons.Default.Bookmarks,
                contentDescription = stringResource(R.string.blotter_new_from_template),
            )
        }
        SmallFloatingActionButton(
            onClick = onNewTransferClick,
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ) {
            Icon(
                imageVector = Icons.Default.SwapHoriz,
                contentDescription = stringResource(R.string.blotter_new_transfer),
            )
        }
        FloatingActionButton(
            onClick = onNewTransactionClick,
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = stringResource(R.string.blotter_new_transaction),
            )
        }
    }
}

@Composable
private fun BlotterListRow(
    item: BlotterListItemUiModel,
    formattedDateTime: String,
    isFuture: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val overline = item.accountTitle ?: stringResource(R.string.blotter_transfer)
    val hasExplicitTitle = item.title.isNotEmpty()
    val displayTitle = when {
        hasExplicitTitle -> item.title
        item.kind == BlotterEntryKind.SPLIT -> stringResource(R.string.blotter_split_transaction)
        else -> stringResource(R.string.blotter_no_category)
    }
    val titleColor = if (hasExplicitTitle || item.kind == BlotterEntryKind.SPLIT) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val dateColor = if (isFuture) {
        LocalFintozziColors.current.futureDate
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clickable(onClick = onClick)
            .padding(start = 12.dp, end = 16.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .fillMaxHeight()
                .padding(vertical = 1.dp)
                .clip(CircleShape)
                .background(item.status.indicatorColor()),
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 10.dp, end = 10.dp),
        ) {
            Text(
                text = overline,
                style = MaterialTheme.typography.labelSmall.increaseFontSize(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = displayTitle,
                style = MaterialTheme.typography.titleSmall.increaseFontSize(),
                color = titleColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = formattedDateTime,
                style = MaterialTheme.typography.bodySmall.increaseFontSize().copy(
                    fontWeight = if (isFuture) FontWeight.Medium else FontWeight.Normal,
                ),
                color = dateColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Column(
            horizontalAlignment = Alignment.End,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                item.kind.icon()?.let { icon ->
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = entryKindIconColor(item.kind),
                        modifier = Modifier.size(15.dp),
                    )
                }
                Text(
                    text = item.formattedAmount,
                    style = MaterialTheme.typography.titleSmall.increaseFontSize().copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = blotterAmountColor(item.amountTone),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    softWrap = false,
                )
            }

            if (item.formattedBalance != null) {
                Text(
                    text = item.formattedBalance,
                    style = MaterialTheme.typography.bodySmall.increaseFontSize().copy(
                        fontFeatureSettings = "tnum",
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun BlotterPlaceholderRow(
    modifier: Modifier = Modifier,
) {
    val placeholderColor = MaterialTheme.colorScheme.surfaceContainerHighest
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(62.dp)
            .padding(start = 12.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(placeholderColor),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 10.dp, end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(72.dp)
                    .height(10.dp)
                    .clip(CircleShape)
                    .background(placeholderColor),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.65f)
                    .height(13.dp)
                    .clip(CircleShape)
                    .background(placeholderColor),
            )
            Box(
                modifier = Modifier
                    .width(110.dp)
                    .height(10.dp)
                    .clip(CircleShape)
                    .background(placeholderColor),
            )
        }
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(68.dp)
                    .height(13.dp)
                    .clip(CircleShape)
                    .background(placeholderColor),
            )
            Box(
                modifier = Modifier
                    .width(54.dp)
                    .height(10.dp)
                    .clip(CircleShape)
                    .background(placeholderColor),
            )
        }
    }
}

@Composable
private fun EmptyBlotterState(
    isFiltered: Boolean,
    onClearFilters: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (isFiltered) Icons.Default.FilterList else Icons.AutoMirrored.Filled.ReceiptLong,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(32.dp),
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(
                if (isFiltered) R.string.blotter_empty_filtered_title else R.string.blotter_empty_title,
            ),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(
                if (isFiltered) R.string.blotter_empty_filtered_subtitle else R.string.blotter_empty_subtitle,
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (isFiltered) {
            Spacer(modifier = Modifier.height(16.dp))
            FilledTonalButton(onClick = onClearFilters) {
                Text(text = stringResource(R.string.blotter_filter_clear_all))
            }
        }
    }
}

@Composable
internal fun blotterAmountColor(tone: BlotterAmountTone): Color = when (tone) {
    BlotterAmountTone.POSITIVE -> LocalFintozziColors.current.positiveAmount
    BlotterAmountTone.NEGATIVE -> LocalFintozziColors.current.negativeAmount
    BlotterAmountTone.ZERO -> MaterialTheme.colorScheme.onSurfaceVariant
    BlotterAmountTone.TRANSFER -> LocalFintozziColors.current.transferAmount
}

@Composable
internal fun entryKindIconColor(kind: BlotterEntryKind): Color = when (kind) {
    BlotterEntryKind.INCOME -> LocalFintozziColors.current.positiveAmount
    BlotterEntryKind.EXPENSE -> LocalFintozziColors.current.negativeAmount
    BlotterEntryKind.TRANSFER -> LocalFintozziColors.current.transferAmount
    BlotterEntryKind.SPLIT -> LocalFintozziColors.current.splitIndicator
    BlotterEntryKind.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
}

internal fun BlotterEntryKind.icon(): ImageVector? = when (this) {
    BlotterEntryKind.INCOME -> Icons.Default.ArrowUpward
    BlotterEntryKind.EXPENSE -> Icons.Default.ArrowDownward
    BlotterEntryKind.TRANSFER -> Icons.Default.SwapHoriz
    BlotterEntryKind.SPLIT -> Icons.AutoMirrored.Filled.CallSplit
    BlotterEntryKind.NEUTRAL -> null
}

internal fun formatBlotterDateTime(instant: Instant, formatter: DateTimeFormatter): String {
    val javaInstant = java.time.Instant.ofEpochMilli(instant.toEpochMilliseconds())
    return formatter.format(javaInstant)
}

private val previewNow = Instant.fromEpochMilliseconds(1_763_700_000_000L)

private val previewBlotterItems = listOf(
    BlotterListItemUiModel(
        id = TransactionId(1),
        accountTitle = "Main Checking",
        title = "Rent (Landlord Co: December rent)",
        kind = BlotterEntryKind.EXPENSE,
        status = TransactionStatus.PENDING,
        datetime = Instant.fromEpochMilliseconds(1_764_564_000_000L),
        formattedAmount = "-1,200.00 €",
        amountTone = BlotterAmountTone.NEGATIVE,
        formattedBalance = "3,620.00 €",
    ),
    BlotterListItemUiModel(
        id = TransactionId(2),
        accountTitle = "Wallet",
        title = "Groceries (Fresh Market: Weekly basket)",
        kind = BlotterEntryKind.EXPENSE,
        status = TransactionStatus.UNRECONCILED,
        datetime = Instant.fromEpochMilliseconds(1_763_683_200_000L),
        formattedAmount = "-48.90 €",
        amountTone = BlotterAmountTone.NEGATIVE,
        formattedBalance = "245.50 €",
    ),
    BlotterListItemUiModel(
        id = TransactionId(3),
        accountTitle = null,
        title = "Main Checking » Travel Credit Card",
        kind = BlotterEntryKind.TRANSFER,
        status = TransactionStatus.CLEARED,
        datetime = Instant.fromEpochMilliseconds(1_763_650_000_000L),
        formattedAmount = "350.00 €",
        amountTone = BlotterAmountTone.TRANSFER,
        formattedBalance = "4,820.00 € » -350.00 €",
    ),
    BlotterListItemUiModel(
        id = TransactionId(4),
        accountTitle = "Main Checking",
        title = "[Superstore...] Household & garden",
        kind = BlotterEntryKind.SPLIT,
        status = TransactionStatus.RECONCILED,
        datetime = Instant.fromEpochMilliseconds(1_763_596_800_000L),
        formattedAmount = "-126.40 €",
        amountTone = BlotterAmountTone.NEGATIVE,
        formattedBalance = "5,170.00 €",
    ),
    BlotterListItemUiModel(
        id = TransactionId(5),
        accountTitle = "Main Checking",
        title = "Salary (Acme Corp)",
        kind = BlotterEntryKind.INCOME,
        status = TransactionStatus.RECONCILED,
        datetime = Instant.fromEpochMilliseconds(1_763_510_400_000L),
        formattedAmount = "+3,400.00 €",
        amountTone = BlotterAmountTone.POSITIVE,
        formattedBalance = "5,296.40 €",
    ),
    BlotterListItemUiModel(
        id = TransactionId(6),
        accountTitle = "Travel Credit Card",
        title = "Dining (Airport Cafe)",
        kind = BlotterEntryKind.EXPENSE,
        status = TransactionStatus.RESTORED,
        datetime = Instant.fromEpochMilliseconds(1_763_424_000_000L),
        formattedAmount = "-$18.50 (-17.10 €)",
        amountTone = BlotterAmountTone.NEGATIVE,
        formattedBalance = "-700.00 €",
    ),
)

private val previewBlotterTotal = BlotterTotalUiModel.Value(
    formattedAmount = "4,715.50 €",
    tone = BlotterAmountTone.POSITIVE,
)

@Preview(name = "Blotter Light", showBackground = true)
@Composable
private fun BlotterScreenLightPreview() {
    FintozziTheme(darkTheme = false, dynamicColor = false) {
        Surface {
            BlotterScreenContent(
                itemCount = previewBlotterItems.size,
                itemKey = { previewBlotterItems[it].id.value },
                itemAt = { previewBlotterItems[it] },
                isInitialLoading = false,
                total = previewBlotterTotal,
                filter = BlotterFilterCriteria.EMPTY,
                filterOptions = BlotterFilterOptions(),
                now = previewNow,
                onTransactionClick = {},
                onSearchClick = {},
                onFilterClick = {},
                onEditFilterPage = {},
                onUpdateFilter = {},
                onClearFilters = {},
                onTotalClick = {},
                onNewTransactionClick = {},
                onNewTransferClick = {},
                onNewFromTemplateClick = {},
            )
        }
    }
}

@Preview(name = "Blotter Filtered Account", showBackground = true)
@Composable
private fun BlotterScreenFilteredPreview() {
    val options = BlotterFilterOptions(
        accounts = listOf(AccountFilterOption(AccountId(1), "Main Checking", "€", true)),
        categories = listOf(
            CategoryFilterOption(CategoryId(1), "Food", 0, CategoryType.EXPENSE, true),
            CategoryFilterOption(CategoryId(2), "Rent", 0, CategoryType.EXPENSE, true),
        ),
    )
    val activeFilter = BlotterFilterCriteria(
        period = BlotterPeriod.Preset(PeriodPreset.THIS_MONTH),
        accountId = AccountId(1),
        categoryIds = setOf(CategoryId(1), CategoryId(2)),
    )
    FintozziTheme(darkTheme = false, dynamicColor = false) {
        Surface {
            BlotterScreenContent(
                itemCount = previewBlotterItems.size,
                itemKey = { previewBlotterItems[it].id.value },
                itemAt = { previewBlotterItems[it] },
                isInitialLoading = false,
                total = previewBlotterTotal,
                filter = activeFilter,
                filterOptions = options,
                now = previewNow,
                onTransactionClick = {},
                onSearchClick = {},
                onFilterClick = {},
                onEditFilterPage = {},
                onUpdateFilter = {},
                onClearFilters = {},
                onTotalClick = {},
                onNewTransactionClick = {},
                onNewTransferClick = {},
                onNewFromTemplateClick = {},
            )
        }
    }
}

@Preview(name = "Blotter Dark", showBackground = true)
@Composable
private fun BlotterScreenDarkPreview() {
    FintozziTheme(darkTheme = true, dynamicColor = false) {
        Surface {
            BlotterScreenContent(
                itemCount = previewBlotterItems.size,
                itemKey = { previewBlotterItems[it].id.value },
                itemAt = { previewBlotterItems[it] },
                isInitialLoading = false,
                total = previewBlotterTotal,
                filter = BlotterFilterCriteria.EMPTY,
                filterOptions = BlotterFilterOptions(),
                now = previewNow,
                onTransactionClick = {},
                onSearchClick = {},
                onFilterClick = {},
                onEditFilterPage = {},
                onUpdateFilter = {},
                onClearFilters = {},
                onTotalClick = {},
                onNewTransactionClick = {},
                onNewTransferClick = {},
                onNewFromTemplateClick = {},
            )
        }
    }
}

@Preview(name = "Blotter Empty", showBackground = true)
@Composable
private fun BlotterScreenEmptyPreview() {
    FintozziTheme(darkTheme = false, dynamicColor = false) {
        Surface {
            BlotterScreenContent(
                itemCount = 0,
                itemKey = { it },
                itemAt = { null },
                isInitialLoading = false,
                total = null,
                filter = BlotterFilterCriteria.EMPTY,
                filterOptions = BlotterFilterOptions(),
                now = previewNow,
                onTransactionClick = {},
                onSearchClick = {},
                onFilterClick = {},
                onEditFilterPage = {},
                onUpdateFilter = {},
                onClearFilters = {},
                onTotalClick = {},
                onNewTransactionClick = {},
                onNewTransferClick = {},
                onNewFromTemplateClick = {},
            )
        }
    }
}

@Preview(name = "Account Blotter", showBackground = true)
@Composable
private fun AccountBlotterScreenPreview() {
    FintozziTheme(darkTheme = false, dynamicColor = false) {
        Surface {
            BlotterScreenContent(
                itemCount = previewBlotterItems.size,
                itemKey = { previewBlotterItems[it].id.value },
                itemAt = { previewBlotterItems[it] },
                isInitialLoading = false,
                total = previewBlotterTotal,
                filter = BlotterFilterCriteria(accountId = AccountId(1)),
                filterOptions = BlotterFilterOptions(),
                now = previewNow,
                accountTitle = "Main Checking",
                isFilterEnabled = false,
                onTransactionClick = {},
                onSearchClick = {},
                onFilterClick = {},
                onEditFilterPage = {},
                onUpdateFilter = {},
                onClearFilters = {},
                onTotalClick = {},
                onNewTransactionClick = {},
                onNewTransferClick = {},
                onNewFromTemplateClick = {},
            )
        }
    }
}

@Preview(name = "Account Blotter Empty", showBackground = true)
@Composable
private fun AccountBlotterScreenEmptyPreview() {
    FintozziTheme(darkTheme = false, dynamicColor = false) {
        Surface {
            BlotterScreenContent(
                itemCount = 0,
                itemKey = { it },
                itemAt = { null },
                isInitialLoading = false,
                total = null,
                filter = BlotterFilterCriteria(accountId = AccountId(1)),
                filterOptions = BlotterFilterOptions(),
                now = previewNow,
                accountTitle = "Main Checking",
                isFilterEnabled = false,
                onTransactionClick = {},
                onSearchClick = {},
                onFilterClick = {},
                onEditFilterPage = {},
                onUpdateFilter = {},
                onClearFilters = {},
                onTotalClick = {},
                onNewTransactionClick = {},
                onNewTransferClick = {},
                onNewFromTemplateClick = {},
            )
        }
    }
}
