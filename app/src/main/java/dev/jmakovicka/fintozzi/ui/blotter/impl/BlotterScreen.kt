package dev.jmakovicka.fintozzi.ui.blotter.impl

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Deselect
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterCriteria
import dev.jmakovicka.fintozzi.data.blotter.BlotterFormatting
import dev.jmakovicka.fintozzi.data.blotter.BlotterMassOperation
import dev.jmakovicka.fintozzi.data.blotter.BlotterMassSelectionState
import dev.jmakovicka.fintozzi.data.blotter.BlotterPeriod
import dev.jmakovicka.fintozzi.data.blotter.BlotterSortOrder
import dev.jmakovicka.fintozzi.data.blotter.PeriodPreset
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.ui.common.FloatingBottomBar
import dev.jmakovicka.fintozzi.ui.common.LazyColumnFastScrollbar
import dev.jmakovicka.fintozzi.ui.common.PickerSearchField
import dev.jmakovicka.fintozzi.ui.common.TopBarTotalPill
import dev.jmakovicka.fintozzi.ui.common.TransactionEntryKind
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import dev.jmakovicka.fintozzi.data.setup.SetupBootstrapSnapshot
import dev.jmakovicka.fintozzi.data.setup.SetupRequirement
import dev.jmakovicka.fintozzi.ui.common.SetupBootstrapGuide
import dev.jmakovicka.fintozzi.ui.common.SetupBootstrapViewModel
import dev.jmakovicka.fintozzi.ui.common.TagPill
import dev.jmakovicka.fintozzi.ui.common.formatPeriodLabel
import dev.jmakovicka.fintozzi.ui.common.indicatorColor
import dev.jmakovicka.fintozzi.ui.common.rememberScrollAwareVisibilityState
import dev.jmakovicka.fintozzi.ui.common.rememberSetupRestoreLauncher
import dev.jmakovicka.fintozzi.ui.common.statusLabelRes
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import dev.jmakovicka.fintozzi.ui.theme.LocalFintozziColors
import dev.jmakovicka.fintozzi.ui.theme.increaseFontSize
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.abs
import kotlin.time.Clock
import kotlin.time.Instant

@Composable
internal fun BlotterScreen(
    viewModel: BlotterViewModel,
    onEditTransactionClick: (TransactionId) -> Unit,
    onNewTransactionClick: (AccountId?) -> Unit,
    onNewTransferClick: (AccountId?) -> Unit,
    onNewTemplateClick: (AccountId?) -> Unit,
    onTotalClick: (BlotterFilterCriteria, String?, String?) -> Unit,
    onSetupCurrencies: () -> Unit,
    onSetupAccounts: () -> Unit,
    modifier: Modifier = Modifier,
    initialAccountTitle: String? = null,
    isFilterEnabled: Boolean = viewModel.isFilterEditable,
    isMassOperationsMode: Boolean = viewModel.isMassOperationsMode,
    onNavigateBack: (() -> Unit)? = null,
    setupViewModel: SetupBootstrapViewModel = hiltViewModel(),
) {
    val pagingItems = viewModel.items.collectAsLazyPagingItems()
    val setupUiState by setupViewModel.uiState.collectAsStateWithLifecycle()
    val onRestoreBackup = rememberSetupRestoreLauncher(setupViewModel)
    val total by viewModel.total.collectAsStateWithLifecycle()
    val itemsBeforeTodayCount by viewModel.itemsBeforeTodayCount.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val firstDayOfWeek by viewModel.firstDayOfWeek.collectAsStateWithLifecycle()
    val fiscalYearStart by viewModel.fiscalYearStart.collectAsStateWithLifecycle()
    val isSearchVisible by viewModel.isSearchVisible.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedAccountTitle by viewModel.selectedAccountTitle.collectAsStateWithLifecycle()
    val selectedTransactionInfo by viewModel.selectedTransactionInfo.collectAsStateWithLifecycle()
    val selection by viewModel.selection.collectAsStateWithLifecycle()
    val isExecutingMassOp by viewModel.isExecutingMassOp.collectAsStateWithLifecycle()
    val isSubtotalMode by viewModel.isSubtotalMode.collectAsStateWithLifecycle()
    val subtotalSelectedIds by viewModel.subtotalSelectedIds.collectAsStateWithLifecycle()
    val subtotal by viewModel.subtotal.collectAsStateWithLifecycle()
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
    var pendingMassOperation by remember { mutableStateOf<BlotterMassOperation?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current

    BackHandler(enabled = !isMassOperationsMode && isSubtotalMode) {
        viewModel.exitSubtotalMode()
    }

    BackHandler(enabled = !isMassOperationsMode && !isSubtotalMode && isSearchVisible) {
        viewModel.closeSearch()
    }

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
                is BlotterUiEvent.MassOperationCompleted -> {
                    snackbarJob?.cancel()
                    snackbarHostState.currentSnackbarData?.dismiss()
                    val pluralRes = when (event.operation) {
                        BlotterMassOperation.CLEAR -> R.plurals.mass_op_clear_success
                        BlotterMassOperation.RECONCILE -> R.plurals.mass_op_reconcile_success
                        BlotterMassOperation.DELETE -> R.plurals.mass_op_delete_success
                    }
                    val message = resources.getQuantityString(
                        pluralRes,
                        event.affectedCount,
                        event.affectedCount,
                    )
                    snackbarJob = this@LaunchedEffect.launch {
                        snackbarHostState.showSnackbar(
                            message = message,
                            duration = SnackbarDuration.Short,
                        )
                    }
                }
                BlotterUiEvent.MassOperationFailed -> {
                    snackbarJob?.cancel()
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarJob = this@LaunchedEffect.launch {
                        snackbarHostState.showSnackbar(
                            message = resources.getString(R.string.mass_op_error),
                            duration = SnackbarDuration.Short,
                        )
                    }
                }
            }
        }
    }

    BlotterScreenContent(
        itemCount = { pagingItems.itemCount },
        itemKey = remember(pagingItems) { pagingItems.itemKey { it.id.value } },
        itemAt = { index -> pagingItems[index] },
        isInitialLoading = isInitialLoading,
        total = total,
        itemsBeforeTodayCount = itemsBeforeTodayCount,
        filter = filter,
        filterOptions = filterOptions,
        now = now,
        accountTitle = selectedAccountTitle ?: initialAccountTitle,
        isFilterEnabled = isFilterEnabled,
        isMassOperationsMode = isMassOperationsMode,
        selection = selection,
        isExecutingMassOp = isExecutingMassOp,
        isSubtotalMode = isSubtotalMode,
        subtotalSelectedIds = subtotalSelectedIds,
        subtotal = subtotal,
        onNavigateBack = onNavigateBack,
        snackbarHostState = snackbarHostState,
        onTransactionClick = viewModel::selectTransaction,
        onToggleSelection = viewModel::toggleSelection,
        onSelectAll = viewModel::selectAll,
        onClearSelection = viewModel::clearSelection,
        onEnterSubtotalMode = viewModel::enterSubtotalMode,
        onToggleSubtotalSelection = viewModel::toggleSubtotalSelection,
        onClearSubtotalSelection = viewModel::clearSubtotalSelection,
        onExitSubtotalMode = viewModel::exitSubtotalMode,
        onMassOperationClick = { op ->
            if (selection.selectedCount(pagingItems.itemCount) > 0) {
                pendingMassOperation = op
            }
        },
        isSearchVisible = isSearchVisible,
        searchQuery = searchQuery,
        onSearchClick = viewModel::toggleSearch,
        onSearchQueryChange = viewModel::setSearchQuery,
        onClearSearch = viewModel::clearSearch,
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
        onTotalClick = {
            onTotalClick(
                filter,
                selectedAccountTitle ?: initialAccountTitle,
                searchQuery.trim().takeIf(String::isNotEmpty),
            )
        },
        onNewTransactionClick = { onNewTransactionClick(filter.accountId) },
        onNewTransferClick = { onNewTransferClick(filter.accountId) },
        onNewFromTemplateClick = { showTemplatePicker = true },
        setupSnapshot = setupUiState.snapshot,
        isSetupLoading = setupUiState.isLoading,
        onSetupCurrencies = onSetupCurrencies,
        onSetupAccounts = onSetupAccounts,
        onRestoreBackup = onRestoreBackup,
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
                    BlotterQuickAction.SUBTOTAL -> viewModel.enterSubtotalMode(transactionInfo.id)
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
            TransactionEntryKind.TRANSFER -> R.string.blotter_delete_transfer_confirm_title
            TransactionEntryKind.SPLIT -> R.string.blotter_delete_split_confirm_title
            else -> R.string.blotter_delete_confirm_title
        }
        val messageRes = if (txToDelete.kind == TransactionEntryKind.SPLIT) {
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

    if (isMassOperationsMode) {
        pendingMassOperation?.let { operation ->
            val selectedCount = selection.selectedCount(pagingItems.itemCount)
            if (selectedCount <= 0) {
                pendingMassOperation = null
            } else {
                MassOperationConfirmDialog(
                    operation = operation,
                    selectedCount = selectedCount,
                    onConfirm = {
                        pendingMassOperation = null
                        viewModel.executeMassOperation(operation)
                    },
                    onDismiss = { pendingMassOperation = null },
                )
            }
        }
    }
}

@Composable
private fun MassOperationConfirmDialog(
    operation: BlotterMassOperation,
    selectedCount: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val isDestructive = operation == BlotterMassOperation.DELETE
    val icon = when (operation) {
        BlotterMassOperation.CLEAR -> Icons.Default.Check
        BlotterMassOperation.RECONCILE -> Icons.Default.DoneAll
        BlotterMassOperation.DELETE -> Icons.Default.Delete
    }
    val titleRes = when (operation) {
        BlotterMassOperation.CLEAR -> R.string.mass_op_confirm_clear_title
        BlotterMassOperation.RECONCILE -> R.string.mass_op_confirm_reconcile_title
        BlotterMassOperation.DELETE -> R.string.mass_op_confirm_delete_title
    }
    val messageRes = when (operation) {
        BlotterMassOperation.CLEAR -> R.plurals.mass_op_confirm_clear_message
        BlotterMassOperation.RECONCILE -> R.plurals.mass_op_confirm_reconcile_message
        BlotterMassOperation.DELETE -> R.plurals.mass_op_confirm_delete_message
    }
    val confirmRes = when (operation) {
        BlotterMassOperation.CLEAR -> R.string.mass_op_clear
        BlotterMassOperation.RECONCILE -> R.string.mass_op_reconcile
        BlotterMassOperation.DELETE -> R.string.mass_op_delete
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isDestructive) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.primary
                },
            )
        },
        title = {
            Text(text = stringResource(titleRes))
        },
        text = {
            Text(
                text = pluralStringResource(
                    messageRes,
                    selectedCount,
                    selectedCount,
                ),
            )
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = if (isDestructive) {
                    ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    )
                } else {
                    ButtonDefaults.textButtonColors()
                },
            ) {
                Text(text = stringResource(confirmRes))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_cancel))
            }
        },
    )
}

internal fun suggestTemplateName(
    transaction: BlotterTransactionInfoUiModel,
    transferFallback: String,
    splitFallback: String,
    transactionFallback: String,
): String {
    transaction.note?.trim()?.takeIf(String::isNotEmpty)?.let { return it }
    transaction.payeeTitle?.trim()?.takeIf(String::isNotEmpty)?.let { return it }
    if (transaction.kind == TransactionEntryKind.TRANSFER) {
        val from = transaction.fromAccountTitle?.trim().orEmpty()
        val to = transaction.toAccountTitle?.trim().orEmpty()
        if (from.isNotEmpty() && to.isNotEmpty()) {
            return BlotterFormatting.formatTransferTitle(from, to)
        }
    }
    transaction.categoryTitle?.trim()?.takeIf(String::isNotEmpty)?.let { return it }
    transaction.headerTitle?.trim()?.takeIf(String::isNotEmpty)?.let { return it }
    return when (transaction.kind) {
        TransactionEntryKind.TRANSFER -> transferFallback
        TransactionEntryKind.SPLIT -> splitFallback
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
    itemCount: () -> Int,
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
    itemsBeforeTodayCount: Int = 0,
    isSearchVisible: Boolean = false,
    searchQuery: String = "",
    onSearchQueryChange: (String) -> Unit = {},
    onClearSearch: () -> Unit = {},
    accountTitle: String? = null,
    isFilterEnabled: Boolean = true,
    isMassOperationsMode: Boolean = false,
    selection: BlotterMassSelectionState = BlotterMassSelectionState.EMPTY,
    isExecutingMassOp: Boolean = false,
    onToggleSelection: (TransactionId) -> Unit = {},
    onSelectAll: () -> Unit = {},
    onClearSelection: () -> Unit = {},
    onMassOperationClick: (BlotterMassOperation) -> Unit = {},
    isSubtotalMode: Boolean = false,
    subtotalSelectedIds: Set<TransactionId> = emptySet(),
    subtotal: BlotterTotalUiModel? = null,
    onEnterSubtotalMode: (TransactionId) -> Unit = {},
    onToggleSubtotalSelection: (TransactionId) -> Unit = {},
    onClearSubtotalSelection: () -> Unit = {},
    onExitSubtotalMode: () -> Unit = {},
    onNavigateBack: (() -> Unit)? = null,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    setupSnapshot: SetupBootstrapSnapshot = SetupBootstrapSnapshot.ALL_READY,
    isSetupLoading: Boolean = false,
    onSetupCurrencies: () -> Unit = {},
    onSetupAccounts: () -> Unit = {},
    onRestoreBackup: () -> Unit = {},
) {
    val locale = LocalLocale.current.platformLocale
    val focusManager = LocalFocusManager.current
    val searchFocusRequester = remember { FocusRequester() }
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
    val coroutineScope = rememberCoroutineScope()
    val scrollVisibility = rememberScrollAwareVisibilityState(listState = listState)
    val isScrolled by remember(listState) {
        derivedStateOf { listState.canScrollBackward }
    }

    val isSubtotalActive = !isMassOperationsMode && isSubtotalMode
    val isSelectionActive = isMassOperationsMode || isSubtotalActive

    LaunchedEffect(isSearchVisible, isSubtotalActive) {
        if (isSearchVisible && !isSubtotalActive && searchQuery.isEmpty()) {
            searchFocusRequester.requestFocus()
        }
    }

    val currentItemCount = itemCount()
    val todayJumpIndex = computeTodayJumpIndex(
        itemsBeforeTodayCount = itemsBeforeTodayCount,
        totalItemCount = currentItemCount,
    )
    val showGoToToday by remember(listState, todayJumpIndex, isSelectionActive) {
        derivedStateOf {
            !isSelectionActive && shouldShowGoToTodayButton(
                todayJumpIndex = todayJumpIndex,
                firstVisibleItemIndex = listState.firstVisibleItemIndex,
                firstVisibleItemScrollOffset = listState.firstVisibleItemScrollOffset,
                canScrollForward = listState.canScrollForward,
                hasMeasuredLayout = listState.layoutInfo.visibleItemsInfo.isNotEmpty(),
            )
        }
    }
    val hasActiveSearch = !isSelectionActive && searchQuery.isNotBlank()
    val selectedCount = if (isMassOperationsMode) selection.selectedCount(currentItemCount) else 0
    val allEffectivelySelected = isMassOperationsMode && selection.isAllEffectivelySelected(currentItemCount)

    val selectedAccountTitle = remember(accountTitle, filter.accountId, filterOptions.accounts) {
        accountTitle ?: filter.accountId?.let { id ->
            filterOptions.accounts.firstOrNull { it.id == id }?.title
        }
    }
    val headingTitle = when {
        isSubtotalActive && subtotalSelectedIds.isNotEmpty() -> stringResource(
            R.string.mass_op_selected_count,
            subtotalSelectedIds.size,
        )
        isSubtotalActive -> stringResource(R.string.blotter_subtotal_title)
        isMassOperationsMode && selectedCount > 0 -> stringResource(
            R.string.mass_op_selected_count,
            selectedCount,
        )
        isMassOperationsMode -> stringResource(R.string.mass_op_title)
        else -> selectedAccountTitle ?: stringResource(R.string.nav_blotter)
    }
    val isFiltered = isFilterEnabled && filter.isActive
    val showActiveFilterChips = !isSubtotalActive && isFilterEnabled && (filter.isActive || filter.isSortAscending)

    Column(
        modifier = modifier
            .fillMaxSize()
            .then(
                if (isSelectionActive) {
                    Modifier
                } else {
                    Modifier.nestedScroll(scrollVisibility.nestedScrollConnection)
                },
            ),
    ) {
        TopAppBar(
            navigationIcon = {
                if (isSubtotalActive) {
                    IconButton(onClick = onExitSubtotalMode) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.blotter_subtotal_exit),
                        )
                    }
                } else if (onNavigateBack != null) {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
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
                if (isSubtotalActive) {
                    if (subtotalSelectedIds.isNotEmpty()) {
                        IconButton(onClick = onClearSubtotalSelection) {
                            Icon(
                                imageVector = Icons.Default.Deselect,
                                contentDescription = stringResource(R.string.blotter_subtotal_clear),
                            )
                        }
                    }
                    if (subtotal != null) {
                        val (valueText, valueColor) = when (subtotal) {
                            is BlotterTotalUiModel.Value -> subtotal.formattedAmount to blotterAmountColor(subtotal.tone)
                            BlotterTotalUiModel.MissingRate -> {
                                stringResource(R.string.account_total_not_available) to MaterialTheme.colorScheme.error
                            }
                        }
                        TopBarTotalPill(
                            valueText = valueText,
                            valueColor = valueColor,
                            contentDescription = stringResource(R.string.blotter_subtotal_content_description),
                            onClick = null,
                            modifier = Modifier.padding(start = 4.dp, end = 12.dp),
                        )
                    }
                } else if (isMassOperationsMode) {
                    if (currentItemCount > 0) {
                        IconButton(
                            onClick = {
                                if (allEffectivelySelected) {
                                    onClearSelection()
                                } else {
                                    onSelectAll()
                                }
                            },
                            enabled = !isExecutingMassOp,
                        ) {
                            Icon(
                                imageVector = if (allEffectivelySelected) {
                                    Icons.Default.Deselect
                                } else {
                                    Icons.Default.SelectAll
                                },
                                contentDescription = stringResource(
                                    if (allEffectivelySelected) {
                                        R.string.mass_op_deselect_all
                                    } else {
                                        R.string.mass_op_select_all
                                    },
                                ),
                            )
                        }
                    }
                } else {
                    IconButton(onClick = onSearchClick) {
                        Icon(
                            imageVector = if (isSearchVisible) Icons.Default.Close else Icons.Default.Search,
                            contentDescription = stringResource(
                                if (isSearchVisible) R.string.blotter_search_close else R.string.blotter_search,
                            ),
                            tint = if (isSearchVisible || hasActiveSearch) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
                if (!isSubtotalActive && isFilterEnabled) {
                    IconButton(
                        onClick = onFilterClick,
                        enabled = !isExecutingMassOp,
                    ) {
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
                        } else if (filter.isSortAscending) {
                            Icon(
                                imageVector = Icons.Default.FilterList,
                                contentDescription = stringResource(R.string.blotter_filter),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.FilterList,
                                contentDescription = stringResource(R.string.blotter_filter),
                            )
                        }
                    }
                }
                if (!isSelectionActive && total != null) {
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

        if (!isSelectionActive && isSearchVisible) {
            PickerSearchField(
                query = searchQuery,
                onQueryChange = onSearchQueryChange,
                placeholder = stringResource(R.string.blotter_search_placeholder),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = { focusManager.clearFocus() },
                ),
                modifier = Modifier.focusRequester(searchFocusRequester),
            )
        }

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

        if (isScrolled || showActiveFilterChips || (!isSelectionActive && isSearchVisible)) {
            HorizontalDivider(
                thickness = Dp.Hairline,
                color = MaterialTheme.colorScheme.outlineVariant,
            )
        }

        val needsSetup = !isInitialLoading &&
            !isSetupLoading &&
            currentItemCount == 0 &&
            !isMassOperationsMode &&
            !isFiltered &&
            !hasActiveSearch &&
            !setupSnapshot.isSatisfied(SetupRequirement.ACCOUNTS)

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
                !isInitialLoading && !isSetupLoading && currentItemCount == 0 -> {
                    EmptyBlotterState(
                        isFiltered = isFiltered,
                        isSearched = hasActiveSearch,
                        onClearFilters = onClearFilters,
                        onClearSearch = onClearSearch,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 32.dp)
                            .padding(bottom = if (isMassOperationsMode) 24.dp else 88.dp),
                    )
                }
                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = if (isMassOperationsMode) 16.dp else 96.dp),
                    ) {
                        val lazyItemCount = itemCount()
                        items(
                            count = lazyItemCount,
                            key = itemKey,
                        ) { index ->
                            val item = itemAt(index)
                            if (item != null) {
                                val isSelected = when {
                                    isMassOperationsMode -> selection.isSelected(item.id)
                                    isSubtotalActive -> item.id in subtotalSelectedIds
                                    else -> false
                                }
                                BlotterListRow(
                                    item = item,
                                    formattedDateTime = formatBlotterDateTime(item.datetime, dateTimeFormatter),
                                    isFuture = item.datetime > now,
                                    onClick = {
                                        when {
                                            isMassOperationsMode -> onToggleSelection(item.id)
                                            isSubtotalActive -> onToggleSubtotalSelection(item.id)
                                            else -> onTransactionClick(item)
                                        }
                                    },
                                    onLongClick = if (!isSelectionActive) {
                                        { onEnterSubtotalMode(item.id) }
                                    } else {
                                        null
                                    },
                                    showSelectionCheckbox = isSelectionActive,
                                    isSelected = isSelected,
                                )
                            } else {
                                BlotterPlaceholderRow(showSelectionCheckbox = isSelectionActive)
                            }
                            if (index < lazyItemCount - 1) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(
                                        start = if (isSelectionActive) 60.dp else 26.dp,
                                        end = 16.dp,
                                    ),
                                    thickness = Dp.Hairline,
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                )
                            }
                        }
                    }

                    LazyColumnFastScrollbar(
                        listState = listState,
                        onDraggingChanged = { dragging ->
                            if (dragging && !isSelectionActive) scrollVisibility.hide()
                        },
                    )
                }
            }

            if (isSelectionActive) {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            } else {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth(),
                ) {
                    SnackbarHost(hostState = snackbarHostState)
                    if (!needsSetup) {
                        FloatingBottomBar(
                            visible = scrollVisibility.isVisible,
                            leadingContent = {
                                AnimatedVisibility(
                                    visible = showGoToToday,
                                    enter = fadeIn() + scaleIn(initialScale = 0.85f),
                                    exit = fadeOut() + scaleOut(targetScale = 0.85f),
                                ) {
                                    GoToTodayButton(
                                        onClick = {
                                            val target = todayJumpIndex ?: return@GoToTodayButton
                                            coroutineScope.launch {
                                                if (abs(target - listState.firstVisibleItemIndex) <= GO_TO_TODAY_ANIMATE_THRESHOLD) {
                                                    listState.animateScrollToItem(target)
                                                } else {
                                                    listState.scrollToItem(target)
                                                }
                                            }
                                        },
                                    )
                                }
                            },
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

        if (isMassOperationsMode) {
            MassOperationsBottomBar(
                enabled = selectedCount > 0 && !isExecutingMassOp,
                isExecuting = isExecutingMassOp,
                onOperationClick = onMassOperationClick,
            )
        }
    }
}

@Composable
private fun MassOperationsBottomBar(
    enabled: Boolean,
    isExecuting: Boolean,
    onOperationClick: (BlotterMassOperation) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        tonalElevation = 3.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            if (isExecuting) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            } else {
                HorizontalDivider(
                    thickness = Dp.Hairline,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = { onOperationClick(BlotterMassOperation.CLEAR) },
                    enabled = enabled,
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.mass_op_clear),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                TextButton(
                    onClick = { onOperationClick(BlotterMassOperation.RECONCILE) },
                    enabled = enabled,
                ) {
                    Icon(
                        imageVector = Icons.Default.DoneAll,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.mass_op_reconcile),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                TextButton(
                    onClick = { onOperationClick(BlotterMassOperation.DELETE) },
                    enabled = enabled,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.mass_op_delete),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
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
    showSortOrder: Boolean = true,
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
        if (filter.hasCategoryFilter) {
            val label = formatSelectedCategoriesSummary(
                filter = filter,
                categories = options.categories,
            ) ?: stringResource(R.string.blotter_filter_categories)
            add(
                ActiveFilterChipModel(
                    key = "categories",
                    label = label,
                    page = BlotterFilterPage.CATEGORIES,
                    onRemove = {
                        onUpdateFilter(
                            filter.copy(
                                categoryIds = emptySet(),
                                includeNoCategory = false,
                                includeSubCategories = true,
                            ),
                        )
                    },
                ),
            )
        }
        if (filter.hasPayeeFilter) {
            val label = formatSelectedPayeesSummary(
                filter = filter,
                payees = options.payees,
            ) ?: stringResource(R.string.blotter_filter_payees)
            add(
                ActiveFilterChipModel(
                    key = "payees",
                    label = label,
                    page = BlotterFilterPage.PAYEES,
                    onRemove = {
                        onUpdateFilter(
                            filter.copy(
                                payeeIds = emptySet(),
                                includeNoPayee = false,
                            ),
                        )
                    },
                ),
            )
        }
        if (filter.tagIds.isNotEmpty()) {
            val label = formatMultiSelectSummary(
                options.tags.filter { it.id in filter.tagIds }.map { it.title },
            ) ?: stringResource(R.string.blotter_filter_tags)
            add(
                ActiveFilterChipModel(
                    key = "tags",
                    label = label,
                    page = BlotterFilterPage.TAGS,
                    onRemove = { onUpdateFilter(filter.copy(tagIds = emptySet())) },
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
        if (filter.statuses.isNotEmpty()) {
            val statusLabels = TransactionStatus.entries
                .filter { it in filter.statuses }
                .map { stringResource(it.statusLabelRes()) }
            val label = formatMultiSelectSummary(statusLabels)
                ?: stringResource(R.string.blotter_filter_status)
            add(
                ActiveFilterChipModel(
                    key = "status",
                    label = label,
                    page = BlotterFilterPage.STATUS,
                    onRemove = { onUpdateFilter(filter.copy(statuses = emptySet())) },
                ),
            )
        }
        if (showSortOrder && filter.isSortAscending) {
            add(
                ActiveFilterChipModel(
                    key = "sort_order",
                    label = stringResource(R.string.blotter_sort_older_to_newer),
                    page = BlotterFilterPage.OVERVIEW,
                    onRemove = {
                        onUpdateFilter(filter.copy(sortOrder = BlotterSortOrder.NEWER_TO_OLDER))
                    },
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

private const val GO_TO_TODAY_ANIMATE_THRESHOLD = 25

internal fun computeTodayJumpIndex(
    itemsBeforeTodayCount: Int,
    totalItemCount: Int,
): Int? {
    if (itemsBeforeTodayCount <= 0 || totalItemCount <= 0) return null
    return itemsBeforeTodayCount.coerceAtMost(totalItemCount - 1)
}

internal fun shouldShowGoToTodayButton(
    todayJumpIndex: Int?,
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
    canScrollForward: Boolean,
    hasMeasuredLayout: Boolean = true,
): Boolean {
    if (todayJumpIndex == null) return false
    val isAtTarget = firstVisibleItemIndex == todayJumpIndex && firstVisibleItemScrollOffset == 0
    val cannotReachTargetBelow =
        hasMeasuredLayout && todayJumpIndex > firstVisibleItemIndex && !canScrollForward
    return !isAtTarget && !cannotReachTargetBelow
}

@Composable
private fun GoToTodayButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val goToTodayDescription = stringResource(R.string.blotter_go_to_today)
    ExtendedFloatingActionButton(
        onClick = onClick,
        shape = CircleShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.primary,
        icon = {
            Icon(
                imageVector = Icons.Default.Today,
                contentDescription = null,
            )
        },
        text = {
            Text(
                text = stringResource(R.string.blotter_today),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        modifier = modifier.semantics {
            contentDescription = goToTodayDescription
        },
    )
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

internal fun buildBlotterRowTitle(
    item: BlotterListItemUiModel,
    categoryColor: Color,
    payeeColor: Color,
    noteColor: Color,
    splitFallback: String,
    noCategoryFallback: String,
): AnnotatedString = buildAnnotatedString {
    when (item.kind) {
        TransactionEntryKind.TRANSFER -> {
            val text = item.title.ifEmpty { noCategoryFallback }
            val color = if (item.title.isNotEmpty()) categoryColor else noteColor
            withStyle(SpanStyle(color = color)) {
                append(text)
            }
        }
        TransactionEntryKind.SPLIT -> {
            val payee = item.payeeTitle?.trim()?.takeIf(String::isNotEmpty)
            val note = item.note?.trim()?.takeIf(String::isNotEmpty)
            when {
                payee != null -> {
                    withStyle(SpanStyle(color = categoryColor)) { append("[") }
                    withStyle(SpanStyle(color = payeeColor)) { append(payee) }
                    withStyle(SpanStyle(color = categoryColor)) { append("...]") }
                    if (note != null) {
                        append(" ")
                        withStyle(SpanStyle(color = noteColor)) { append(note) }
                    }
                }
                note != null -> {
                    withStyle(SpanStyle(color = categoryColor)) { append("[...]") }
                    append(" ")
                    withStyle(SpanStyle(color = noteColor)) { append(note) }
                }
                item.title.isNotEmpty() -> {
                    withStyle(SpanStyle(color = categoryColor)) { append(item.title) }
                }
                else -> {
                    withStyle(SpanStyle(color = categoryColor)) { append(splitFallback) }
                }
            }
        }
        TransactionEntryKind.INCOME,
        TransactionEntryKind.EXPENSE,
        TransactionEntryKind.NEUTRAL,
        -> {
            val category = item.categoryTitle?.trim()?.takeIf(String::isNotEmpty)
            val payee = item.payeeTitle?.trim()?.takeIf(String::isNotEmpty)
            val note = item.note?.trim()?.takeIf(String::isNotEmpty)
            if (category == null && payee == null && note == null) {
                val text = item.title.ifEmpty { noCategoryFallback }
                val color = if (item.title.isNotEmpty()) categoryColor else noteColor
                withStyle(SpanStyle(color = color)) { append(text) }
            } else {
                var hasPrevious = false
                if (category != null) {
                    withStyle(SpanStyle(color = categoryColor)) { append(category) }
                    hasPrevious = true
                }
                if (payee != null) {
                    if (hasPrevious) append(" ")
                    withStyle(SpanStyle(color = payeeColor)) { append(payee) }
                    hasPrevious = true
                }
                if (note != null) {
                    if (hasPrevious) append(" ")
                    withStyle(SpanStyle(color = noteColor)) { append(note) }
                }
            }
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
    onLongClick: (() -> Unit)? = null,
    showSelectionCheckbox: Boolean = false,
    isSelected: Boolean = false,
) {
    val overline = item.accountTitle ?: stringResource(R.string.blotter_transfer)
    val categoryColor = MaterialTheme.colorScheme.onSurface
    val payeeColor = LocalFintozziColors.current.payeeText
    val noteColor = MaterialTheme.colorScheme.onSurfaceVariant
    val splitFallback = stringResource(R.string.blotter_split_transaction)
    val noCategoryFallback = stringResource(R.string.blotter_no_category)
    val displayTitle = remember(item, categoryColor, payeeColor, noteColor, splitFallback, noCategoryFallback) {
        buildBlotterRowTitle(
            item = item,
            categoryColor = categoryColor,
            payeeColor = payeeColor,
            noteColor = noteColor,
            splitFallback = splitFallback,
            noCategoryFallback = noCategoryFallback,
        )
    }
    val dateColor = if (isFuture) {
        LocalFintozziColors.current.futureDate
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val rowBackground = if (showSelectionCheckbox && isSelected) {
        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.28f)
    } else {
        Color.Transparent
    }
    val interactionModifier = if (showSelectionCheckbox) {
        Modifier.toggleable(
            value = isSelected,
            role = Role.Checkbox,
            onValueChange = { onClick() },
        )
    } else {
        Modifier.combinedClickable(
            onClick = onClick,
            onLongClick = onLongClick,
        )
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .background(rowBackground)
            .then(interactionModifier)
            .padding(
                start = 12.dp,
                end = 16.dp,
                top = 3.dp,
                bottom = 3.dp,
            ),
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
        if (showSelectionCheckbox) {
            Checkbox(
                checked = isSelected,
                onCheckedChange = null,
                modifier = Modifier.padding(start = 10.dp),
            )
        }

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
                color = categoryColor,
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
            if (item.tags.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.padding(top = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    item.tags.forEach { tag ->
                        TagPill(
                            title = tag.title,
                            colorArgb = tag.color,
                        )
                    }
                }
            }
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
    showSelectionCheckbox: Boolean = false,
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
        if (showSelectionCheckbox) {
            Box(
                modifier = Modifier
                    .padding(start = 10.dp)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(placeholderColor),
            )
        }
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
    isSearched: Boolean,
    onClearFilters: () -> Unit,
    onClearSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val icon = when {
        isSearched -> Icons.Default.Search
        isFiltered -> Icons.Default.FilterList
        else -> Icons.AutoMirrored.Filled.ReceiptLong
    }
    val titleRes = if (isFiltered || isSearched) {
        R.string.blotter_empty_filtered_title
    } else {
        R.string.blotter_empty_title
    }
    val subtitleRes = when {
        isFiltered && isSearched -> R.string.blotter_empty_filtered_and_search_subtitle
        isSearched -> R.string.blotter_empty_search_subtitle
        isFiltered -> R.string.blotter_empty_filtered_subtitle
        else -> R.string.blotter_empty_subtitle
    }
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
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(32.dp),
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(titleRes),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(subtitleRes),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (isFiltered || isSearched) {
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isSearched) {
                    FilledTonalButton(onClick = onClearSearch) {
                        Text(text = stringResource(R.string.blotter_search_clear))
                    }
                }
                if (isFiltered) {
                    FilledTonalButton(onClick = onClearFilters) {
                        Text(text = stringResource(R.string.blotter_filter_clear_all))
                    }
                }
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

internal fun formatBlotterDateTime(instant: Instant, formatter: DateTimeFormatter): String {
    val javaInstant = java.time.Instant.ofEpochMilli(instant.toEpochMilliseconds())
    return formatter.format(javaInstant)
}

internal val previewNow = Instant.fromEpochMilliseconds(1_763_700_000_000L)

internal val previewBlotterItems = listOf(
    BlotterListItemUiModel(
        id = TransactionId(1),
        accountTitle = "Main Checking",
        title = "Rent (Landlord Co: December rent)",
        kind = TransactionEntryKind.EXPENSE,
        status = TransactionStatus.PENDING,
        datetime = Instant.fromEpochMilliseconds(1_764_564_000_000L),
        formattedAmount = "-1,200.00 €",
        amountTone = BlotterAmountTone.NEGATIVE,
        formattedBalance = "3,620.00 €",
        categoryTitle = "Rent",
        payeeTitle = "Landlord Co",
        note = "December rent",
    ),
    BlotterListItemUiModel(
        id = TransactionId(2),
        accountTitle = "Wallet",
        title = "Groceries (Fresh Market: Weekly basket)",
        kind = TransactionEntryKind.EXPENSE,
        status = TransactionStatus.UNRECONCILED,
        datetime = Instant.fromEpochMilliseconds(1_763_683_200_000L),
        formattedAmount = "-48.90 €",
        amountTone = BlotterAmountTone.NEGATIVE,
        formattedBalance = "245.50 €",
        categoryTitle = "Groceries",
        payeeTitle = "Fresh Market",
        note = "Weekly basket",
    ),
    BlotterListItemUiModel(
        id = TransactionId(3),
        accountTitle = null,
        title = "Main Checking » Travel Credit Card",
        kind = TransactionEntryKind.TRANSFER,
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
        kind = TransactionEntryKind.SPLIT,
        status = TransactionStatus.RECONCILED,
        datetime = Instant.fromEpochMilliseconds(1_763_596_800_000L),
        formattedAmount = "-126.40 €",
        amountTone = BlotterAmountTone.NEGATIVE,
        formattedBalance = "5,170.00 €",
        payeeTitle = "Superstore",
        note = "Household & garden",
    ),
    BlotterListItemUiModel(
        id = TransactionId(5),
        accountTitle = "Main Checking",
        title = "Salary (Acme Corp)",
        kind = TransactionEntryKind.INCOME,
        status = TransactionStatus.RECONCILED,
        datetime = Instant.fromEpochMilliseconds(1_763_510_400_000L),
        formattedAmount = "+3,400.00 €",
        amountTone = BlotterAmountTone.POSITIVE,
        formattedBalance = "5,296.40 €",
        categoryTitle = "Salary",
        payeeTitle = "Acme Corp",
    ),
    BlotterListItemUiModel(
        id = TransactionId(6),
        accountTitle = "Travel Credit Card",
        title = "Dining (Airport Cafe)",
        kind = TransactionEntryKind.EXPENSE,
        status = TransactionStatus.RESTORED,
        datetime = Instant.fromEpochMilliseconds(1_763_424_000_000L),
        formattedAmount = "-$18.50 (-17.10 €)",
        amountTone = BlotterAmountTone.NEGATIVE,
        formattedBalance = "-700.00 €",
        categoryTitle = "Dining",
        payeeTitle = "Airport Cafe",
    ),
)

internal val previewBlotterTotal = BlotterTotalUiModel.Value(
    formattedAmount = "4,715.50 €",
    tone = BlotterAmountTone.POSITIVE,
)

@Preview(name = "Blotter Light", showBackground = true)
@Composable
private fun BlotterScreenLightPreview() {
    FintozziTheme(darkTheme = false, dynamicColor = false) {
        Surface {
            BlotterScreenContent(
                itemCount = { previewBlotterItems.size },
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
            CategoryFilterOption(CategoryId(1), "Food", 0, CategoryType.EXPENSE),
            CategoryFilterOption(CategoryId(2), "Rent", 0, CategoryType.EXPENSE),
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
                itemCount = { previewBlotterItems.size },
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
                itemCount = { previewBlotterItems.size },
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
                itemCount = { 0 },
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
    val accountItems = remember {
        previewBlotterItems.map { item ->
            if (item.kind == TransactionEntryKind.TRANSFER) {
                item.copy(title = "${BlotterFormatting.TRANSFER_ARROW} Travel Credit Card")
            } else {
                item
            }
        }
    }
    FintozziTheme(darkTheme = false, dynamicColor = false) {
        Surface {
            BlotterScreenContent(
                itemCount = { accountItems.size },
                itemKey = { accountItems[it].id.value },
                itemAt = { accountItems[it] },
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
                itemCount = { 0 },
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

@Preview(name = "Mass Operations", showBackground = true)
@Composable
private fun BlotterMassOperationsPreview() {
    FintozziTheme(darkTheme = false, dynamicColor = false) {
        Surface {
            BlotterScreenContent(
                itemCount = { previewBlotterItems.size },
                itemKey = { previewBlotterItems[it].id.value },
                itemAt = { previewBlotterItems[it] },
                isInitialLoading = false,
                total = null,
                filter = BlotterFilterCriteria(
                    period = BlotterPeriod.Preset(PeriodPreset.THIS_MONTH),
                ),
                filterOptions = BlotterFilterOptions(),
                now = previewNow,
                isFilterEnabled = true,
                isMassOperationsMode = true,
                selection = BlotterMassSelectionState(
                    allSelected = false,
                    toggledIds = setOf(
                        previewBlotterItems[0].id,
                        previewBlotterItems[2].id,
                    ),
                ),
                onNavigateBack = {},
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

@Preview(name = "Subtotal Mode", showBackground = true)
@Composable
private fun BlotterSubtotalModePreview() {
    FintozziTheme(darkTheme = false, dynamicColor = false) {
        Surface {
            BlotterScreenContent(
                itemCount = { previewBlotterItems.size },
                itemKey = { previewBlotterItems[it].id.value },
                itemAt = { previewBlotterItems[it] },
                isInitialLoading = false,
                total = null,
                filter = BlotterFilterCriteria.EMPTY,
                filterOptions = BlotterFilterOptions(),
                now = previewNow,
                isFilterEnabled = true,
                isSubtotalMode = true,
                subtotalSelectedIds = setOf(
                    previewBlotterItems[0].id,
                    previewBlotterItems[1].id,
                ),
                subtotal = BlotterTotalUiModel.Value(
                    formattedAmount = "-154.90 €",
                    tone = BlotterAmountTone.NEGATIVE,
                ),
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

@Preview(name = "Blotter With Future Transactions", showBackground = true)
@Composable
private fun BlotterWithFutureTransactionsPreview() {
    val futureAndPastItems = remember {
        val dayMillis = 86_400_000L
        val futureItems = List(3) { index ->
            previewBlotterItems[0].copy(
                id = TransactionId(100L + index),
                datetime = Instant.fromEpochMilliseconds(previewNow.toEpochMilliseconds() + (3 - index) * dayMillis),
                title = "Scheduled bill #${index + 1}",
                categoryTitle = "Bills",
                payeeTitle = "Utility Co",
                note = "Upcoming payment ${index + 1}",
            )
        }
        val pastItems = List(12) { index ->
            val template = previewBlotterItems[(index + 1) % previewBlotterItems.size]
            template.copy(
                id = TransactionId(200L + index),
                datetime = Instant.fromEpochMilliseconds(previewNow.toEpochMilliseconds() - index * dayMillis),
            )
        }
        futureItems + pastItems
    }
    FintozziTheme(darkTheme = false, dynamicColor = false) {
        Surface {
            BlotterScreenContent(
                itemCount = { futureAndPastItems.size },
                itemKey = { futureAndPastItems[it].id.value },
                itemAt = { futureAndPastItems[it] },
                isInitialLoading = false,
                total = previewBlotterTotal,
                itemsBeforeTodayCount = 3,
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

