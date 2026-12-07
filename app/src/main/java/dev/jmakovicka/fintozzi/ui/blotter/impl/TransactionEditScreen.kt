package dev.jmakovicka.fintozzi.ui.blotter.impl

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SwapHoriz
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalResources
import androidx.core.content.ContextCompat
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterUtils
import dev.jmakovicka.fintozzi.data.blotter.BlotterFormatting
import dev.jmakovicka.fintozzi.data.format.MoneyFormatter
import dev.jmakovicka.fintozzi.data.receipt.ReceiptScanStage
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledFrequency
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledMonthlyPattern
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledRecurrence
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledUntil
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Attribute
import dev.jmakovicka.fintozzi.db.entities.AttributeId
import dev.jmakovicka.fintozzi.db.entities.AttributeType
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryAttribute
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.formattedAliasesSummary
import dev.jmakovicka.fintozzi.db.entities.Tag
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import dev.jmakovicka.fintozzi.ui.blotter.api.TransactionEditorMode
import dev.jmakovicka.fintozzi.ui.common.AmountInputRow
import dev.jmakovicka.fintozzi.ui.common.EntitySelectorField
import dev.jmakovicka.fintozzi.ui.common.LabeledSwitchRow
import dev.jmakovicka.fintozzi.ui.common.TagPill
import dev.jmakovicka.fintozzi.ui.common.displayTitle
import dev.jmakovicka.fintozzi.ui.common.formatScheduledRecurrenceFull
import dev.jmakovicka.fintozzi.ui.common.indicatorColor
import dev.jmakovicka.fintozzi.ui.common.resolveTagBadges
import dev.jmakovicka.fintozzi.ui.common.statusLabelRes
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import dev.jmakovicka.fintozzi.ui.theme.LocalFintozziColors
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import java.time.Instant as JavaInstant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.time.Instant

@Composable
internal fun TransactionEditScreen(
    viewModel: TransactionEditViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    onCreateNewPayee: (initialTitle: String?) -> Unit = {},
    onCreateNewCategory: (initialType: CategoryType?, initialTitle: String?) -> Unit = { _, _ -> },
    onCreateNewSplitCategory: (initialType: CategoryType?, initialTitle: String?) -> Unit = { _, _ -> },
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val context = LocalContext.current

    var pendingSaveAndNew by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var hasPromptedNotificationPermission by rememberSaveable { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = {
            val pending = pendingSaveAndNew
            pendingSaveAndNew = null
            if (pending != null) {
                viewModel.save(saveAndNew = pending)
            }
        },
    )

    val documentScanner = remember {
        lazy(LazyThreadSafetyMode.NONE) {
            val options = GmsDocumentScannerOptions.Builder()
                .setGalleryImportAllowed(true)
                .setPageLimit(1)
                .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
                .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_BASE_WITH_FILTER)
                .build()
            GmsDocumentScanning.getClient(options)
        }
    }

    val documentScannerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
        onResult = { activityResult ->
            if (activityResult.resultCode == Activity.RESULT_OK) {
                val scanResult = GmsDocumentScanningResult.fromActivityResultIntent(activityResult.data)
                val pageUri = scanResult?.pages?.firstOrNull()?.imageUri
                if (pageUri != null) {
                    viewModel.onReceiptImageCaptured(pageUri)
                }
            }
        },
    )

    fun launchReceiptScanner() {
        val activity = context.findActivity()
        if (activity == null) {
            viewModel.onReceiptScannerLaunchFailed()
            return
        }
        val scanner = runCatching { documentScanner.value }.getOrNull()
        if (scanner == null) {
            viewModel.onReceiptScannerLaunchFailed()
            return
        }
        scanner.getStartScanIntent(activity)
            .addOnSuccessListener { intentSender ->
                documentScannerLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
            }
            .addOnFailureListener {
                viewModel.onReceiptScannerLaunchFailed()
            }
    }

    fun requestNotificationPermissionIfNeeded(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) return false
        hasPromptedNotificationPermission = true
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        return true
    }

    fun saveWithOptionalNotificationPrompt(saveAndNew: Boolean) {
        if (
            pendingSaveAndNew != null ||
            uiState.isLoading ||
            uiState.isSaving ||
            uiState.isDeleting ||
            uiState.isScanningReceipt ||
            uiState.isSaved ||
            uiState.isDeleted
        ) {
            return
        }
        val shouldCheckPermission = uiState.isScheduled &&
            uiState.notifyOnExecution &&
            !hasPromptedNotificationPermission &&
            validateTransactionEditState(uiState) is TransactionValidationResult.Valid

        if (shouldCheckPermission) {
            pendingSaveAndNew = saveAndNew
            if (!requestNotificationPermissionIfNeeded()) {
                pendingSaveAndNew = null
                viewModel.save(saveAndNew = saveAndNew)
            }
        } else {
            viewModel.save(saveAndNew = saveAndNew)
        }
    }

    LaunchedEffect(uiState.isSaved, uiState.isDeleted) {
        if (uiState.isSaved || uiState.isDeleted) {
            onNavigateBack()
        }
    }

    LaunchedEffect(uiState.savedAndNewCount) {
        if (uiState.savedAndNewCount > 0) {
            snackbarHostState.showSnackbar(
                message = resources.getString(R.string.transaction_edit_saved_snackbar),
            )
        }
    }

    LaunchedEffect(uiState.receiptScanFeedback) {
        val feedback = uiState.receiptScanFeedback ?: return@LaunchedEffect
        val messageRes = when (feedback) {
            ReceiptScanFeedback.FILLED -> R.string.transaction_edit_scan_receipt_filled
            ReceiptScanFeedback.NO_FIELDS_FOUND -> R.string.transaction_edit_scan_receipt_no_fields
            ReceiptScanFeedback.NO_TEXT_FOUND -> R.string.transaction_edit_scan_receipt_no_text
            ReceiptScanFeedback.MODEL_UNAVAILABLE -> R.string.transaction_edit_scan_receipt_model_unavailable
            ReceiptScanFeedback.MODEL_DOWNLOAD_FAILED -> R.string.transaction_edit_scan_receipt_download_failed
            ReceiptScanFeedback.SCAN_FAILED -> R.string.transaction_edit_scan_receipt_failed
            ReceiptScanFeedback.SCANNER_LAUNCH_FAILED -> R.string.transaction_edit_scan_receipt_launch_failed
        }
        viewModel.consumeReceiptScanFeedback()
        snackbarHostState.showSnackbar(message = resources.getString(messageRes))
    }

    LaunchedEffect(uiState.rateDownloadError) {
        val rawError = uiState.rateDownloadError ?: return@LaunchedEffect
        val detail = rawError.ifBlank {
            resources.getString(R.string.exchange_rate_download_unknown_error)
        }
        viewModel.clearRateDownloadError()
        snackbarHostState.currentSnackbarData?.dismiss()
        snackbarHostState.showSnackbar(
            message = resources.getString(R.string.exchange_rate_download_single_error, detail),
        )
    }

    TransactionEditScreenContent(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onNavigateBack = onNavigateBack,
        onSaveClick = { saveWithOptionalNotificationPrompt(saveAndNew = false) },
        onSaveAndNewClick = { saveWithOptionalNotificationPrompt(saveAndNew = true) },
        onDeleteClick = viewModel::deleteTemplate,
        onScanReceiptClick = ::launchReceiptScanner,
        onCancelReceiptScan = viewModel::cancelReceiptScan,
        onModeSelected = viewModel::onModeSelected,
        onStatusSelected = viewModel::onStatusSelected,
        onDatetimeChanged = viewModel::onDatetimeChanged,
        onTemplateNameChanged = viewModel::onTemplateNameChanged,
        onScheduledRecurrenceChanged = viewModel::onScheduledRecurrenceChanged,
        onNotifyOnExecutionChanged = { enabled ->
            if (enabled) {
                requestNotificationPermissionIfNeeded()
            }
            viewModel.onNotifyOnExecutionChanged(enabled)
        },
        onDeleteAfterExpiredChanged = viewModel::onDeleteAfterExpiredChanged,
        onFromAccountSelected = viewModel::onFromAccountSelected,
        onToAccountSelected = viewModel::onToAccountSelected,
        onPayeeSelected = viewModel::onPayeeSelected,
        onCategorySelected = viewModel::onCategorySelected,
        onSplitModeSelected = viewModel::onSplitModeSelected,
        onOriginalCurrencySelected = viewModel::onOriginalCurrencySelected,
        onPrimaryAmountChanged = viewModel::onPrimaryAmountChanged,
        onExpenseSignChanged = viewModel::onExpenseSignChanged,
        onSecondaryAmountChanged = viewModel::onSecondaryAmountChanged,
        onRateChanged = viewModel::onRateChanged,
        onDownloadRateClick = viewModel::downloadRateForMain,
        onNoteChanged = viewModel::onNoteChanged,
        onTagsSelected = viewModel::onTagsSelected,
        onAttributeValueChanged = viewModel::onAttributeValueChanged,
        onAddSplitClick = viewModel::onAddSplitClick,
        onEditSplitClick = viewModel::onEditSplitClick,
        onDeleteSplitClick = viewModel::onDeleteSplitClick,
        onAdjustParentAmountToSplits = viewModel::onAdjustParentAmountToSplits,
        onAdjustSplitsEvenly = viewModel::onAdjustSplitsEvenly,
        onAdjustLastSplit = viewModel::onAdjustLastSplit,
        onSplitCategorySelected = viewModel::onSplitCategorySelected,
        onSplitTransferDirectionChanged = viewModel::onSplitTransferDirectionChanged,
        onSplitToAccountSelected = viewModel::onSplitToAccountSelected,
        onSplitFromAmountChanged = viewModel::onSplitFromAmountChanged,
        onSplitExpenseSignChanged = viewModel::onSplitExpenseSignChanged,
        onSplitToAmountChanged = viewModel::onSplitToAmountChanged,
        onSplitRateChanged = viewModel::onSplitRateChanged,
        onSplitDownloadRateClick = viewModel::downloadRateForSplit,
        onSplitTagsSelected = viewModel::onSplitTagsSelected,
        onSplitNoteChanged = viewModel::onSplitNoteChanged,
        onSplitAttributeValueChanged = viewModel::onSplitAttributeValueChanged,
        onSaveSplit = viewModel::onSaveSplit,
        onDismissSplitEditor = viewModel::onDismissSplitEditor,
        onCreateNewPayee = onCreateNewPayee,
        onCreateNewCategory = onCreateNewCategory,
        onCreateNewSplitCategory = onCreateNewSplitCategory,
        modifier = modifier,
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TransactionEditScreenContent(
    uiState: TransactionEditUiState,
    snackbarHostState: SnackbarHostState,
    onNavigateBack: () -> Unit,
    onSaveClick: () -> Unit,
    onSaveAndNewClick: () -> Unit,
    onDeleteClick: () -> Unit = {},
    onScanReceiptClick: () -> Unit = {},
    onCancelReceiptScan: () -> Unit = {},
    onModeSelected: (TransactionEditorMode) -> Unit,
    onStatusSelected: (TransactionStatus) -> Unit,
    onDatetimeChanged: (Instant) -> Unit,
    onTemplateNameChanged: (String) -> Unit,
    onScheduledRecurrenceChanged: (ScheduledRecurrence?) -> Unit = {},
    onNotifyOnExecutionChanged: (Boolean) -> Unit = {},
    onDeleteAfterExpiredChanged: (Boolean) -> Unit = {},
    onFromAccountSelected: (AccountId) -> Unit,
    onToAccountSelected: (AccountId) -> Unit,
    onPayeeSelected: (PayeeId?) -> Unit,
    onCategorySelected: (CategoryId?) -> Unit,
    onSplitModeSelected: () -> Unit,
    onOriginalCurrencySelected: (CurrencyId?) -> Unit,
    onPrimaryAmountChanged: (String) -> Unit,
    onExpenseSignChanged: (Boolean) -> Unit,
    onSecondaryAmountChanged: (String) -> Unit,
    onRateChanged: (String) -> Unit,
    onNoteChanged: (String) -> Unit,
    onTagsSelected: (Set<TagId>) -> Unit,
    onAttributeValueChanged: (AttributeId, String?) -> Unit,
    onAddSplitClick: (Boolean) -> Unit,
    onEditSplitClick: (Long) -> Unit,
    onDeleteSplitClick: (Long) -> Unit,
    onAdjustParentAmountToSplits: () -> Unit,
    onAdjustSplitsEvenly: () -> Unit,
    onAdjustLastSplit: () -> Unit,
    onSplitCategorySelected: (CategoryId?) -> Unit,
    onSplitTransferDirectionChanged: (Boolean) -> Unit = {},
    onSplitToAccountSelected: (AccountId) -> Unit,
    onSplitFromAmountChanged: (String) -> Unit,
    onSplitExpenseSignChanged: (Boolean) -> Unit,
    onSplitToAmountChanged: (String) -> Unit,
    onSplitRateChanged: (String) -> Unit,
    onSplitTagsSelected: (Set<TagId>) -> Unit,
    onSplitNoteChanged: (String) -> Unit,
    onSplitAttributeValueChanged: (AttributeId, String?) -> Unit,
    onSaveSplit: () -> Unit,
    onDismissSplitEditor: () -> Unit,
    modifier: Modifier = Modifier,
    onDownloadRateClick: () -> Unit = {},
    onSplitDownloadRateClick: () -> Unit = {},
    onCreateNewPayee: (initialTitle: String?) -> Unit = {},
    onCreateNewCategory: (initialType: CategoryType?, initialTitle: String?) -> Unit = { _, _ -> },
    onCreateNewSplitCategory: (initialType: CategoryType?, initialTitle: String?) -> Unit = { _, _ -> },
) {
    var showStatusPicker by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var showRecurrenceSheet by remember { mutableStateOf(false) }
    var showFromAccountPicker by remember { mutableStateOf(false) }
    var showToAccountPicker by remember { mutableStateOf(false) }
    var showPayeePicker by remember { mutableStateOf(false) }
    var showCategoryPicker by remember { mutableStateOf(false) }
    var showOriginalCurrencyPicker by remember { mutableStateOf(false) }
    var showTagPicker by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val scrollState = rememberScrollState()
    val resources = LocalResources.current
    val locale = LocalLocale.current.platformLocale
    val titleRes = when {
        uiState.isUpdateBalanceMode -> R.string.transaction_edit_update_balance_title
        uiState.isTemplate && uiState.isEditMode -> R.string.transaction_edit_template_title
        uiState.isTemplate -> R.string.transaction_edit_new_template_title
        uiState.isScheduled && uiState.mode == TransactionEditorMode.TRANSFER && uiState.isEditMode ->
            R.string.transaction_edit_scheduled_transfer_title
        uiState.isScheduled && uiState.mode == TransactionEditorMode.TRANSFER ->
            R.string.transaction_edit_new_scheduled_transfer_title
        uiState.isScheduled && uiState.isEditMode -> R.string.transaction_edit_scheduled_title
        uiState.isScheduled -> R.string.transaction_edit_new_scheduled_title
        uiState.mode == TransactionEditorMode.TRANSFER && uiState.isEditMode -> R.string.transaction_edit_transfer_title
        uiState.mode == TransactionEditorMode.TRANSFER -> R.string.transaction_edit_new_transfer_title
        uiState.isEditMode -> R.string.transaction_edit_title
        else -> R.string.transaction_edit_new_transaction_title
    }
    val actionsEnabled = !uiState.isLoading &&
        !uiState.isSaving &&
        !uiState.isDeleting &&
        !uiState.isScanningReceipt &&
        !uiState.transactionNotFound

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(titleRes),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.transaction_edit_close),
                        )
                    }
                },
                actions = {
                    if (uiState.canScanReceipt) {
                        IconButton(
                            onClick = onScanReceiptClick,
                            enabled = actionsEnabled,
                        ) {
                            Icon(
                                imageVector = Icons.Default.PhotoCamera,
                                contentDescription = stringResource(R.string.transaction_edit_scan_receipt),
                            )
                        }
                    }
                    if (uiState.canDeleteInEditor && !uiState.isLoading && !uiState.transactionNotFound) {
                        IconButton(
                            onClick = { showDeleteConfirm = true },
                            enabled = actionsEnabled,
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = stringResource(
                                    if (uiState.isScheduled) {
                                        R.string.transaction_edit_delete_scheduled
                                    } else {
                                        R.string.transaction_edit_delete_template
                                    },
                                ),
                                tint = if (actionsEnabled) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                                },
                            )
                        }
                    }
                    TextButton(
                        onClick = onSaveClick,
                        enabled = actionsEnabled,
                    ) {
                        Text(text = stringResource(R.string.transaction_edit_save))
                    }
                },
                windowInsets = WindowInsets(0),
            )
        },
        bottomBar = {
            if (
                !uiState.isEditMode &&
                !uiState.isUpdateBalanceMode &&
                !uiState.isLoading &&
                !uiState.transactionNotFound
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 2.dp,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding(),
                    ) {
                        HorizontalDivider(
                            thickness = Dp.Hairline,
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            OutlinedButton(
                                onClick = onSaveAndNewClick,
                                enabled = actionsEnabled,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(text = stringResource(R.string.transaction_edit_save_and_new))
                            }
                            Button(
                                onClick = onSaveClick,
                                enabled = actionsEnabled,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(text = stringResource(R.string.transaction_edit_save))
                            }
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
        ) {
            when {
                uiState.isLoading -> {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
                uiState.transactionNotFound -> {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.transaction_edit_not_found),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                else -> {
                    // Fixed header: Mode toggle (Transaction / Transfer) + Status / Date / Time bar
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (!uiState.isUpdateBalanceMode) {
                            SingleChoiceSegmentedButtonRow(
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                SegmentedButton(
                                    selected = uiState.mode == TransactionEditorMode.TRANSACTION,
                                    onClick = { onModeSelected(TransactionEditorMode.TRANSACTION) },
                                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                                ) {
                                    Text(stringResource(R.string.transaction_edit_mode_transaction))
                                }
                                SegmentedButton(
                                    selected = uiState.mode == TransactionEditorMode.TRANSFER,
                                    onClick = { onModeSelected(TransactionEditorMode.TRANSFER) },
                                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                                ) {
                                    Text(stringResource(R.string.transaction_edit_mode_transfer))
                                }
                            }
                        }

                        StatusDateTimeHeaderRow(
                            status = uiState.status,
                            datetime = uiState.datetime,
                            isDateTimeEnabled = uiState.isDateTimeEnabled,
                            onStatusClick = { showStatusPicker = true },
                            onDateClick = { showDatePicker = true },
                            onTimeClick = { showTimePicker = true },
                        )
                    }

                    HorizontalDivider(
                        thickness = Dp.Hairline,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )

                    // Scrollable body matching Financisto's default preference layout
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .imePadding()
                            .verticalScroll(scrollState)
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        if (uiState.isTemplate) {
                            OutlinedTextField(
                                value = uiState.templateName,
                                onValueChange = onTemplateNameChanged,
                                label = { Text(stringResource(R.string.transaction_edit_template_name_label)) },
                                leadingIcon = {
                                    Icon(imageVector = Icons.Default.Bookmark, contentDescription = null)
                                },
                                singleLine = true,
                                isError = uiState.templateNameError,
                                supportingText = if (uiState.templateNameError) {
                                    { Text(stringResource(R.string.transaction_edit_template_name_error)) }
                                } else {
                                    null
                                },
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Sentences,
                                    imeAction = ImeAction.Next,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        if (uiState.isScheduled) {
                            val recurrenceSummary = remember(uiState.scheduledRecurrence, resources, locale) {
                                formatScheduledRecurrenceFull(
                                    recurrence = uiState.scheduledRecurrence,
                                    resources = resources,
                                    locale = locale,
                                )
                            }
                            EntitySelectorField(
                                label = stringResource(R.string.scheduled_recurrence_label),
                                value = recurrenceSummary,
                                leadingIcon = Icons.Default.Repeat,
                                isPlaceholder = uiState.scheduledRecurrence == null,
                                onClick = { showRecurrenceSheet = true },
                                onClear = if (uiState.scheduledRecurrence != null) {
                                    { onScheduledRecurrenceChanged(null) }
                                } else {
                                    null
                                },
                            )
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(Dp.Hairline, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column {
                                    LabeledSwitchRow(
                                        title = stringResource(R.string.scheduled_notify_label),
                                        summary = stringResource(R.string.scheduled_notify_subtitle),
                                        checked = uiState.notifyOnExecution,
                                        onCheckedChange = onNotifyOnExecutionChanged,
                                    )
                                    if (uiState.canDeleteAfterExpired) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                            thickness = Dp.Hairline,
                                            color = MaterialTheme.colorScheme.outlineVariant,
                                        )
                                        LabeledSwitchRow(
                                            title = stringResource(R.string.scheduled_delete_after_expired_label),
                                            summary = stringResource(R.string.scheduled_delete_after_expired_subtitle),
                                            checked = uiState.deleteAfterExpired,
                                            onCheckedChange = onDeleteAfterExpiredChanged,
                                        )
                                    }
                                }
                            }
                            HorizontalDivider(
                                thickness = Dp.Hairline,
                                color = MaterialTheme.colorScheme.outlineVariant,
                            )
                        }

                        if (uiState.mode == TransactionEditorMode.TRANSACTION) {
                            TransactionModeFields(
                                uiState = uiState,
                                onFromAccountClick = { showFromAccountPicker = true },
                                onPayeeClick = { showPayeePicker = true },
                                onPayeeClear = { onPayeeSelected(null) },
                                onCategoryClick = { showCategoryPicker = true },
                                onCategoryClear = { onCategorySelected(null) },
                                onOriginalCurrencyClick = { showOriginalCurrencyPicker = true },
                                onPrimaryAmountChanged = onPrimaryAmountChanged,
                                onExpenseSignChanged = onExpenseSignChanged,
                                onSecondaryAmountChanged = onSecondaryAmountChanged,
                                onRateChanged = onRateChanged,
                                onDownloadRateClick = onDownloadRateClick,
                                onAddSplitClick = onAddSplitClick,
                                onEditSplitClick = onEditSplitClick,
                                onDeleteSplitClick = onDeleteSplitClick,
                                onAdjustParentAmountToSplits = onAdjustParentAmountToSplits,
                                onAdjustSplitsEvenly = onAdjustSplitsEvenly,
                                onAdjustLastSplit = onAdjustLastSplit,
                            )
                        } else {
                            TransferModeFields(
                                uiState = uiState,
                                onFromAccountClick = { showFromAccountPicker = true },
                                onToAccountClick = { showToAccountPicker = true },
                                onPayeeClick = { showPayeePicker = true },
                                onPayeeClear = { onPayeeSelected(null) },
                                onCategoryClick = { showCategoryPicker = true },
                                onCategoryClear = { onCategorySelected(null) },
                                onPrimaryAmountChanged = onPrimaryAmountChanged,
                                onSecondaryAmountChanged = onSecondaryAmountChanged,
                                onRateChanged = onRateChanged,
                                onDownloadRateClick = onDownloadRateClick,
                            )
                        }

                        // Category attributes (for non-split transactions and transfers with a category)
                        CategoryAttributesSection(
                            attributes = uiState.activeAttributes,
                            values = uiState.attributeValues,
                            onValueChanged = onAttributeValueChanged,
                        )

                        // Common nodes: Note, Tags
                        OutlinedTextField(
                            value = uiState.note,
                            onValueChange = onNoteChanged,
                            label = { Text(stringResource(R.string.transaction_edit_note_label)) },
                            minLines = 2,
                            maxLines = 4,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences,
                                imeAction = ImeAction.Default,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )

                        if (uiState.showTagField) {
                            val selectedTagNames = remember(uiState.tags, uiState.tagIds) {
                                uiState.tags
                                    .filter { it.id in uiState.tagIds }
                                    .map { it.displayTitle() }
                            }
                            EntitySelectorField(
                                label = stringResource(R.string.transaction_edit_tags_label),
                                value = if (selectedTagNames.isEmpty()) {
                                    stringResource(R.string.transaction_edit_no_tags)
                                } else {
                                    selectedTagNames.joinToString(", ")
                                },
                                leadingIcon = Icons.AutoMirrored.Filled.Label,
                                isPlaceholder = selectedTagNames.isEmpty(),
                                valueMaxLines = 2,
                                onClick = { showTagPicker = true },
                                onClear = if (uiState.tagIds.isNotEmpty()) {
                                    { onTagsSelected(emptySet()) }
                                } else {
                                    null
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    // --- Modal pickers & dialogs ---

    if (showStatusPicker) {
        StatusPickerSheet(
            selectedStatus = uiState.status,
            onSelect = { status ->
                onStatusSelected(status)
                showStatusPicker = false
            },
            onDismiss = { showStatusPicker = false },
        )
    }

    if (showDatePicker) {
        TransactionDatePickerDialog(
            currentDatetime = uiState.datetime,
            onDateSelected = onDatetimeChanged,
            onDismiss = { showDatePicker = false },
        )
    }

    if (showTimePicker) {
        TransactionTimePickerDialog(
            currentDatetime = uiState.datetime,
            onTimeSelected = onDatetimeChanged,
            onDismiss = { showTimePicker = false },
        )
    }

    if (showFromAccountPicker) {
        AccountPickerSheet(
            title = stringResource(
                if (uiState.mode == TransactionEditorMode.TRANSFER) {
                    R.string.transaction_edit_account_from_label
                } else {
                    R.string.transaction_edit_account_label
                },
            ),
            accounts = uiState.accounts,
            currenciesById = uiState.currenciesById,
            selectedAccountId = uiState.fromAccountId,
            onSelect = { id ->
                onFromAccountSelected(id)
                showFromAccountPicker = false
            },
            onDismiss = { showFromAccountPicker = false },
        )
    }

    if (showToAccountPicker) {
        AccountPickerSheet(
            title = stringResource(R.string.transaction_edit_account_to_label),
            accounts = uiState.accounts,
            currenciesById = uiState.currenciesById,
            selectedAccountId = uiState.toAccountId,
            onSelect = { id ->
                onToAccountSelected(id)
                showToAccountPicker = false
            },
            onDismiss = { showToAccountPicker = false },
        )
    }

    if (showPayeePicker && uiState.showPayeeField) {
        val payeeOptions = remember(uiState.payees) {
            uiState.payees.map {
                SimplePickerOption(
                    id = it.id,
                    title = it.title.orEmpty(),
                    subtitle = it.formattedAliasesSummary(),
                )
            }
        }
        SimpleEntityPickerSheet(
            title = stringResource(R.string.transaction_edit_payee_label),
            noneLabel = stringResource(R.string.transaction_edit_no_payee),
            options = payeeOptions,
            selectedId = uiState.payeeId,
            onSelect = { id ->
                onPayeeSelected(id)
                showPayeePicker = false
            },
            onDismiss = { showPayeePicker = false },
            onCreateNew = { initialTitle ->
                showPayeePicker = false
                onCreateNewPayee(initialTitle)
            },
        )
    }

    if (showCategoryPicker) {
        CategoryPickerSheet(
            categoryTree = uiState.categoryTree,
            selectedCategoryId = uiState.categoryId,
            isSplitSelected = uiState.isSplitMode,
            allowSplitOption = uiState.mode == TransactionEditorMode.TRANSACTION && !uiState.isUpdateBalanceMode,
            onSelectCategory = { id ->
                onCategorySelected(id)
                showCategoryPicker = false
            },
            onSelectSplit = {
                onSplitModeSelected()
                showCategoryPicker = false
            },
            onDismiss = { showCategoryPicker = false },
            recentCategoryIds = uiState.recentCategoryIds,
            onCreateNew = { initialTitle ->
                showCategoryPicker = false
                val initialType = if (uiState.mode == TransactionEditorMode.TRANSACTION) {
                    if (uiState.isExpense) CategoryType.EXPENSE else CategoryType.INCOME
                } else {
                    null
                }
                onCreateNewCategory(initialType, initialTitle)
            },
        )
    }

    if (showOriginalCurrencyPicker) {
        OriginalCurrencyPickerSheet(
            currencies = uiState.currencies,
            accountCurrency = uiState.fromAccountCurrency,
            selectedCurrencyId = uiState.originalCurrencyId,
            onSelect = { id ->
                onOriginalCurrencySelected(id)
                showOriginalCurrencyPicker = false
            },
            onDismiss = { showOriginalCurrencyPicker = false },
        )
    }

    if (showTagPicker && uiState.showTagField) {
        TransactionTagMultiPickerSheet(
            tags = uiState.tags,
            initialSelectedIds = uiState.tagIds,
            onConfirm = onTagsSelected,
            onDismiss = { showTagPicker = false },
        )
    }

    uiState.splitEditor?.let { editor ->
        SplitEditorBottomSheet(
            parentState = uiState,
            editor = editor,
            onCategorySelected = onSplitCategorySelected,
            onTransferDirectionChanged = onSplitTransferDirectionChanged,
            onToAccountSelected = onSplitToAccountSelected,
            onFromAmountChanged = onSplitFromAmountChanged,
            onExpenseSignChanged = onSplitExpenseSignChanged,
            onToAmountChanged = onSplitToAmountChanged,
            onRateChanged = onSplitRateChanged,
            onDownloadRateClick = onSplitDownloadRateClick,
            onTagsSelected = onSplitTagsSelected,
            onNoteChanged = onSplitNoteChanged,
            onAttributeValueChanged = onSplitAttributeValueChanged,
            onSave = onSaveSplit,
            onDismiss = onDismissSplitEditor,
            onCreateNewCategory = { initialTitle ->
                val initialType = if (editor.isExpense) CategoryType.EXPENSE else CategoryType.INCOME
                onCreateNewSplitCategory(initialType, initialTitle)
            },
        )
    }

    if (showRecurrenceSheet && uiState.isScheduled) {
        ScheduledRecurrenceBottomSheet(
            initialRecurrence = uiState.scheduledRecurrence,
            anchorDatetime = uiState.datetime,
            onConfirm = onScheduledRecurrenceChanged,
            onDismiss = { showRecurrenceSheet = false },
        )
    }

    if (showDeleteConfirm && uiState.canDeleteInEditor) {
        val deleteTitle = if (uiState.isScheduled) {
            stringResource(R.string.scheduled_delete_title)
        } else {
            stringResource(R.string.transaction_edit_delete_template_confirm_title)
        }
        val deleteMessage = if (uiState.isScheduled) {
            stringResource(R.string.scheduled_delete_message)
        } else {
            val trimmedName = uiState.templateName.trim()
            if (trimmedName.isNotEmpty()) {
                stringResource(R.string.transaction_edit_delete_template_confirm_message, trimmedName)
            } else {
                stringResource(R.string.transaction_edit_delete_template_confirm_message_unnamed)
            }
        }
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            icon = {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            },
            title = {
                Text(text = deleteTitle)
            },
            text = {
                Text(text = deleteMessage)
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteClick()
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Text(text = stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(text = stringResource(R.string.action_cancel))
                }
            },
        )
    }

    uiState.receiptScanStage?.let { stage ->
        val progressMessageRes = when (stage) {
            ReceiptScanStage.DOWNLOADING_MODEL -> R.string.transaction_edit_scan_receipt_downloading
            ReceiptScanStage.RECOGNIZING_TEXT -> R.string.transaction_edit_scan_receipt_recognizing
            ReceiptScanStage.EXTRACTING_DETAILS -> R.string.transaction_edit_scan_receipt_extracting
        }
        AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = onCancelReceiptScan) {
                    Text(text = stringResource(R.string.action_cancel))
                }
            },
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    CircularProgressIndicator()
                    Text(text = stringResource(progressMessageRes))
                }
            },
        )
    }
}

@Composable
private fun StatusDateTimeHeaderRow(
    status: TransactionStatus,
    datetime: Instant,
    isDateTimeEnabled: Boolean,
    onStatusClick: () -> Unit,
    onDateClick: () -> Unit,
    onTimeClick: () -> Unit,
) {
    val locale = LocalLocale.current.platformLocale
    val zone = ZoneId.systemDefault()
    val dateFormatter = remember(locale, zone) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).withZone(zone)
    }
    val timeFormatter = remember(locale, zone) {
        DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).withZone(zone)
    }
    val javaInstant = remember(datetime) {
        JavaInstant.ofEpochMilli(datetime.toEpochMilliseconds())
    }
    val statusColor = status.indicatorColor()

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Status button
        Surface(
            onClick = onStatusClick,
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(statusColor),
                )
                Text(
                    text = stringResource(status.statusLabelRes()),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Date button
        Surface(
            onClick = onDateClick,
            enabled = isDateTimeEnabled,
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .weight(1f)
                .alpha(if (isDateTimeEnabled) 1f else 0.45f),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.CalendarToday,
                    contentDescription = stringResource(R.string.transaction_edit_date_label),
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = dateFormatter.format(javaInstant),
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Time button
        Surface(
            onClick = onTimeClick,
            enabled = isDateTimeEnabled,
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.alpha(if (isDateTimeEnabled) 1f else 0.45f),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Schedule,
                    contentDescription = stringResource(R.string.transaction_edit_time_label),
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = timeFormatter.format(javaInstant),
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun TransactionModeFields(
    uiState: TransactionEditUiState,
    onFromAccountClick: () -> Unit,
    onPayeeClick: () -> Unit,
    onPayeeClear: () -> Unit,
    onCategoryClick: () -> Unit,
    onCategoryClear: () -> Unit,
    onOriginalCurrencyClick: () -> Unit,
    onPrimaryAmountChanged: (String) -> Unit,
    onExpenseSignChanged: (Boolean) -> Unit,
    onSecondaryAmountChanged: (String) -> Unit,
    onRateChanged: (String) -> Unit,
    onDownloadRateClick: () -> Unit,
    onAddSplitClick: (Boolean) -> Unit,
    onEditSplitClick: (Long) -> Unit,
    onDeleteSplitClick: (Long) -> Unit,
    onAdjustParentAmountToSplits: () -> Unit,
    onAdjustSplitsEvenly: () -> Unit,
    onAdjustLastSplit: () -> Unit,
) {
    // 1. Account
    EntitySelectorField(
        label = stringResource(R.string.transaction_edit_account_label),
        value = uiState.fromAccount?.title ?: stringResource(R.string.transaction_edit_account_select),
        leadingIcon = Icons.Default.AccountBalanceWallet,
        isPlaceholder = uiState.fromAccount == null,
        isError = uiState.fromAccountError,
        errorText = if (uiState.fromAccountError) {
            stringResource(R.string.transaction_edit_account_error)
        } else {
            null
        },
        onClick = onFromAccountClick,
    )

    // 2. Payee
    if (uiState.showPayeeField) {
        val selectedPayee = uiState.payeeId?.let { id -> uiState.payees.firstOrNull { it.id == id } }
        EntitySelectorField(
            label = stringResource(R.string.transaction_edit_payee_label),
            value = selectedPayee?.title.orEmpty().ifBlank { stringResource(R.string.transaction_edit_no_payee) },
            leadingIcon = Icons.Default.Person,
            isPlaceholder = selectedPayee == null,
            onClick = onPayeeClick,
            onClear = if (selectedPayee != null) onPayeeClear else null,
        )
    }

    // 3. Category (or Split)
    val selectedCategory = uiState.categoryId?.let { id -> uiState.categories.firstOrNull { it.id == id } }
    val categoryDisplayValue = when {
        uiState.isSplitMode -> stringResource(R.string.transaction_edit_split_option)
        selectedCategory != null -> uiState.categoryDisplayName(selectedCategory.id) ?: selectedCategory.title
        else -> stringResource(R.string.blotter_no_category)
    }
    EntitySelectorField(
        label = stringResource(R.string.transaction_edit_category_label),
        value = categoryDisplayValue,
        leadingIcon = if (uiState.isSplitMode) Icons.AutoMirrored.Filled.CallSplit else Icons.Default.Category,
        isPlaceholder = !uiState.isSplitMode && selectedCategory == null,
        onClick = onCategoryClick,
        onClear = if (uiState.isSplitMode || selectedCategory != null) onCategoryClear else null,
    )

    // 4. Original currency (hidden in Update Balance mode)
    if (!uiState.isUpdateBalanceMode) {
        val currencyValue = uiState.selectedOriginalCurrency?.let { curr ->
            "${curr.name} (${curr.symbol})"
        } ?: stringResource(R.string.transaction_edit_currency_as_account)
        EntitySelectorField(
            label = stringResource(R.string.transaction_edit_currency_label),
            value = currencyValue,
            leadingIcon = Icons.Default.CurrencyExchange,
            isPlaceholder = uiState.selectedOriginalCurrency == null,
            onClick = onOriginalCurrencyClick,
        )
    }

    // 5. Amount (or New balance in Update Balance mode) & Rate when multi-currency
    val primaryCurrency = uiState.primaryCurrency
    val primaryLabel = when {
        uiState.isUpdateBalanceMode && primaryCurrency != null -> {
            stringResource(R.string.transaction_edit_new_balance_with_currency_label, primaryCurrency.name)
        }
        uiState.isUpdateBalanceMode -> {
            stringResource(R.string.transaction_edit_new_balance_label)
        }
        primaryCurrency != null -> {
            stringResource(R.string.transaction_edit_amount_with_currency_label, primaryCurrency.name)
        }
        else -> stringResource(R.string.transaction_edit_amount_label)
    }
    AmountInputRow(
        label = primaryLabel,
        amountText = uiState.primaryAmountText,
        currency = primaryCurrency,
        isError = uiState.primaryAmountError,
        supportingText = if (uiState.primaryAmountError) {
            stringResource(R.string.transaction_edit_amount_error)
        } else {
            null
        },
        onAmountChanged = onPrimaryAmountChanged,
        showSignToggle = true,
        isNegative = uiState.isExpense,
        onSignChanged = onExpenseSignChanged,
        positiveSignContentDescription = if (uiState.isUpdateBalanceMode) {
            stringResource(R.string.transaction_edit_balance_positive)
        } else {
            null
        },
        negativeSignContentDescription = if (uiState.isUpdateBalanceMode) {
            stringResource(R.string.transaction_edit_balance_negative)
        } else {
            null
        },
    )

    if (uiState.isUpdateBalanceMode) {
        BalanceAdjustmentSummaryCard(
            currentBalance = uiState.currentBalance,
            difference = uiState.balanceDifference,
            currency = primaryCurrency,
        )
    }

    val secondaryCurrency = uiState.secondaryCurrency
    if (uiState.isMultiCurrency && primaryCurrency != null && secondaryCurrency != null) {
        AmountInputRow(
            label = stringResource(R.string.transaction_edit_amount_with_currency_label, secondaryCurrency.name),
            amountText = uiState.secondaryAmountText,
            currency = secondaryCurrency,
            isError = uiState.secondaryAmountError,
            supportingText = if (uiState.secondaryAmountError) {
                stringResource(R.string.transaction_edit_amount_error)
            } else {
                null
            },
            onAmountChanged = onSecondaryAmountChanged,
            showSignToggle = false,
        )
        ExchangeRateSection(
            rateText = uiState.rateText,
            fromCurrency = primaryCurrency,
            toCurrency = secondaryCurrency,
            onRateChanged = onRateChanged,
            isDownloadingRate = uiState.isDownloadingRate,
            onDownloadRateClick = onDownloadRateClick,
        )
    }

    // 6. Splits section (when Split is selected)
    if (!uiState.isUpdateBalanceMode && uiState.isSplitMode) {
        SplitsSection(
            uiState = uiState,
            onAddSplitClick = onAddSplitClick,
            onEditSplitClick = onEditSplitClick,
            onDeleteSplitClick = onDeleteSplitClick,
            onAdjustParentAmountToSplits = onAdjustParentAmountToSplits,
            onAdjustSplitsEvenly = onAdjustSplitsEvenly,
            onAdjustLastSplit = onAdjustLastSplit,
        )
    }
}

@Composable
private fun BalanceAdjustmentSummaryCard(
    currentBalance: Amount,
    difference: Amount?,
    currency: Currency?,
    modifier: Modifier = Modifier,
) {
    val locale = LocalLocale.current.platformLocale
    val formattedCurrent = MoneyFormatter.formatAmount(
        amount = currentBalance,
        currency = currency,
        addPlus = false,
        locale = locale,
    )
    val formattedDiff = difference?.let { diff ->
        MoneyFormatter.formatAmount(
            amount = diff,
            currency = currency,
            addPlus = true,
            locale = locale,
        )
    } ?: "—"
    val diffColor = if (difference != null) {
        blotterAmountColor(BlotterAmountTone.ofAmount(difference))
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.transaction_edit_current_balance_label),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = formattedCurrent,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFeatureSettings = "tnum",
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            HorizontalDivider(
                thickness = Dp.Hairline,
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.transaction_edit_balance_difference_label),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = formattedDiff,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = diffColor,
                )
            }
        }
    }
}

@Composable
private fun TransferModeFields(
    uiState: TransactionEditUiState,
    onFromAccountClick: () -> Unit,
    onToAccountClick: () -> Unit,
    onPayeeClick: () -> Unit,
    onPayeeClear: () -> Unit,
    onCategoryClick: () -> Unit,
    onCategoryClear: () -> Unit,
    onPrimaryAmountChanged: (String) -> Unit,
    onSecondaryAmountChanged: (String) -> Unit,
    onRateChanged: (String) -> Unit,
    onDownloadRateClick: () -> Unit,
) {
    // 1. Account from
    EntitySelectorField(
        label = stringResource(R.string.transaction_edit_account_from_label),
        value = uiState.fromAccount?.title ?: stringResource(R.string.transaction_edit_account_select),
        leadingIcon = Icons.Default.AccountBalanceWallet,
        isPlaceholder = uiState.fromAccount == null,
        isError = uiState.fromAccountError,
        errorText = if (uiState.fromAccountError) {
            stringResource(R.string.transaction_edit_account_error)
        } else {
            null
        },
        onClick = onFromAccountClick,
    )

    // 2. Account to
    val toAccountErrorText = when {
        uiState.sameAccountError -> stringResource(R.string.transaction_edit_same_account_error)
        uiState.toAccountError -> stringResource(R.string.transaction_edit_account_to_error)
        else -> null
    }
    EntitySelectorField(
        label = stringResource(R.string.transaction_edit_account_to_label),
        value = uiState.toAccount?.title ?: stringResource(R.string.transaction_edit_account_select),
        leadingIcon = Icons.Default.SwapHoriz,
        isPlaceholder = uiState.toAccount == null,
        isError = uiState.toAccountError || uiState.sameAccountError,
        errorText = toAccountErrorText,
        onClick = onToAccountClick,
    )

    // 3. Amounts (& Exchange Rate when currencies differ)
    val primaryCurrency = uiState.primaryCurrency
    val secondaryCurrency = uiState.secondaryCurrency
    val fromAmountLabel = when {
        uiState.isMultiCurrency && primaryCurrency != null -> {
            stringResource(R.string.transaction_edit_amount_from_label, primaryCurrency.name)
        }
        primaryCurrency != null -> {
            stringResource(R.string.transaction_edit_amount_with_currency_label, primaryCurrency.name)
        }
        else -> stringResource(R.string.transaction_edit_amount_label)
    }

    AmountInputRow(
        label = fromAmountLabel,
        amountText = uiState.primaryAmountText,
        currency = primaryCurrency,
        isError = uiState.primaryAmountError,
        supportingText = if (uiState.primaryAmountError) {
            stringResource(R.string.transaction_edit_amount_error)
        } else {
            null
        },
        onAmountChanged = onPrimaryAmountChanged,
        showSignToggle = false,
    )

    if (uiState.isMultiCurrency && primaryCurrency != null && secondaryCurrency != null) {
        AmountInputRow(
            label = stringResource(R.string.transaction_edit_amount_to_label, secondaryCurrency.name),
            amountText = uiState.secondaryAmountText,
            currency = secondaryCurrency,
            isError = uiState.secondaryAmountError,
            supportingText = if (uiState.secondaryAmountError) {
                stringResource(R.string.transaction_edit_amount_error)
            } else {
                null
            },
            onAmountChanged = onSecondaryAmountChanged,
            showSignToggle = false,
        )
        ExchangeRateSection(
            rateText = uiState.rateText,
            fromCurrency = primaryCurrency,
            toCurrency = secondaryCurrency,
            onRateChanged = onRateChanged,
            isDownloadingRate = uiState.isDownloadingRate,
            onDownloadRateClick = onDownloadRateClick,
        )
    }

    // 4. Payee (hidden by default for transfers; shown only if legacy transfer already has one)
    if (uiState.showPayeeField) {
        val selectedPayee = uiState.payeeId?.let { id -> uiState.payees.firstOrNull { it.id == id } }
        EntitySelectorField(
            label = stringResource(R.string.transaction_edit_payee_label),
            value = selectedPayee?.title.orEmpty().ifBlank { stringResource(R.string.transaction_edit_no_payee) },
            leadingIcon = Icons.Default.Person,
            isPlaceholder = selectedPayee == null,
            onClick = onPayeeClick,
            onClear = if (selectedPayee != null) onPayeeClear else null,
        )
    }

    // 5. Category (default ntsl_show_category_in_transfer = true, non-split)
    val selectedCategory = uiState.categoryId?.let { id -> uiState.categories.firstOrNull { it.id == id } }
    EntitySelectorField(
        label = stringResource(R.string.transaction_edit_category_label),
        value = selectedCategory?.let { uiState.categoryDisplayName(it.id) ?: it.title }
            ?: stringResource(R.string.blotter_no_category),
        leadingIcon = Icons.Default.Category,
        isPlaceholder = selectedCategory == null,
        onClick = onCategoryClick,
        onClear = if (selectedCategory != null) onCategoryClear else null,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SplitsSection(
    uiState: TransactionEditUiState,
    onAddSplitClick: (Boolean) -> Unit,
    onEditSplitClick: (Long) -> Unit,
    onDeleteSplitClick: (Long) -> Unit,
    onAdjustParentAmountToSplits: () -> Unit,
    onAdjustSplitsEvenly: () -> Unit,
    onAdjustLastSplit: () -> Unit,
) {
    val locale = LocalLocale.current.platformLocale
    val primaryCurrency = uiState.primaryCurrency
    val currenciesById = uiState.currenciesById
    val accountsById = uiState.accountsById
    val unsplitAmount = uiState.unsplitAmount

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = 1.dp,
            color = if (uiState.splitsEmptyError || uiState.unsplitAmountError) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.transaction_edit_splits_header),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (unsplitAmount.isZero) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.errorContainer
                    },
                ) {
                    Text(
                        text = "${stringResource(R.string.transaction_edit_unsplit_amount_label)}: ${
                            MoneyFormatter.formatAmount(unsplitAmount, primaryCurrency, locale = locale)
                        }",
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = if (unsplitAmount.isZero) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onErrorContainer
                        },
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            if (!unsplitAmount.isZero && uiState.splits.isNotEmpty()) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.transaction_edit_adjust_header),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        AssistChip(
                            onClick = onAdjustParentAmountToSplits,
                            label = { Text(stringResource(R.string.transaction_edit_adjust_amount)) },
                        )
                        AssistChip(
                            onClick = onAdjustSplitsEvenly,
                            label = { Text(stringResource(R.string.transaction_edit_adjust_evenly)) },
                        )
                        AssistChip(
                            onClick = onAdjustLastSplit,
                            label = { Text(stringResource(R.string.transaction_edit_adjust_last)) },
                        )
                    }
                }
            }

            uiState.splits.forEach { split ->
                val title = if (split.isTransfer) {
                    val parentTitle = uiState.fromAccount?.title.orEmpty()
                    val otherTitle = split.toAccountId?.let { accountsById[it]?.title }.orEmpty()
                    if (split.isIncomingTransfer) {
                        BlotterFormatting.formatTransferTitle(otherTitle, parentTitle)
                    } else {
                        BlotterFormatting.formatTransferTitle(parentTitle, otherTitle)
                    }
                } else {
                    val catTitle = split.categoryId?.let { uiState.categoryDisplayName(it) }
                        ?: stringResource(R.string.blotter_no_category)
                    if (split.note.isNotBlank()) "$catTitle (${split.note})" else catTitle
                }

                val amountText = if (split.isTransfer) {
                    val otherCurrency = split.toAccountId?.let { accountsById[it]?.currencyId }?.let { currenciesById[it] }
                    if (split.isIncomingTransfer) {
                        BlotterFormatting.formatTransferAmount(
                            fromAmount = split.toAmount,
                            fromCurrency = otherCurrency,
                            toAmount = split.fromAmount,
                            toCurrency = primaryCurrency,
                            locale = locale,
                        )
                    } else {
                        BlotterFormatting.formatTransferAmount(
                            fromAmount = split.fromAmount,
                            fromCurrency = primaryCurrency,
                            toAmount = split.toAmount,
                            toCurrency = otherCurrency,
                            locale = locale,
                        )
                    }
                } else {
                    MoneyFormatter.formatAmount(
                        amount = split.fromAmount,
                        currency = primaryCurrency,
                        addPlus = true,
                        locale = locale,
                    )
                }

                val amountColor = when {
                    split.isTransfer -> LocalFintozziColors.current.transferAmount
                    split.fromAmount.isPositive -> LocalFintozziColors.current.positiveAmount
                    split.fromAmount.isNegative -> LocalFintozziColors.current.negativeAmount
                    else -> MaterialTheme.colorScheme.onSurface
                }

                Surface(
                    onClick = { onEditSplitClick(split.localId) },
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(Dp.Hairline, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (split.isTransfer && split.note.isNotBlank()) {
                                Text(
                                    text = split.note,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (split.tagIds.isNotEmpty()) {
                                val tagsById = remember(uiState.tags) { uiState.tags.associateBy { it.id } }
                                val splitTags = remember(split.tagIds, tagsById) {
                                    resolveTagBadges(split.tagIds.toList(), tagsById)
                                }
                                if (splitTags.isNotEmpty()) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.padding(top = 2.dp),
                                    ) {
                                        splitTags.forEach { tag ->
                                            TagPill(title = tag.title, colorArgb = tag.color)
                                        }
                                    }
                                }
                            }
                        }

                        Text(
                            text = amountText,
                            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.SemiBold,
                            color = amountColor,
                        )

                        IconButton(
                            onClick = { onDeleteSplitClick(split.localId) },
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = stringResource(R.string.transaction_edit_delete_split),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            if (uiState.splitsEmptyError) {
                Text(
                    text = stringResource(R.string.transaction_edit_splits_empty_error),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            } else if (uiState.sameAccountError) {
                Text(
                    text = stringResource(R.string.transaction_edit_same_account_error),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            } else if (uiState.unsplitAmountError) {
                Text(
                    text = stringResource(R.string.transaction_edit_unsplit_amount_error),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = { onAddSplitClick(false) },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.transaction_edit_add_split),
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }

                FilledTonalButton(
                    onClick = { onAddSplitClick(true) },
                    enabled = uiState.canAddSplitTransfer,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Default.SwapHoriz,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.transaction_edit_add_split_transfer),
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            }

            if (!uiState.canAddSplitTransfer) {
                Text(
                    text = stringResource(R.string.transaction_edit_split_transfer_multi_currency_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// --- Previews ---

private val previewInstant = Instant.fromEpochMilliseconds(1_761_222_600_000L)

private val previewUsd = Currency(
    id = CurrencyId(1),
    name = "USD",
    title = "US Dollar",
    symbol = "$",
    isDefault = true,
)

private val previewEur = Currency(
    id = CurrencyId(2),
    name = "EUR",
    title = "Euro",
    symbol = "€",
    isDefault = false,
)

private val previewChecking = Account(
    id = AccountId(1),
    title = "Main Checking",
    creationDatetime = previewInstant,
    currencyId = CurrencyId(1),
    totalAmount = Amount(245_000L),
)

private val previewEuroCard = Account(
    id = AccountId(2),
    title = "Euro Travel Card",
    creationDatetime = previewInstant,
    currencyId = CurrencyId(2),
    totalAmount = Amount(82_000L),
)

private val previewGroceries = Category(
    id = CategoryId(10),
    title = "Groceries",
    type = CategoryType.EXPENSE,
)

private val previewDining = Category(
    id = CategoryId(11),
    title = "Dining",
    type = CategoryType.EXPENSE,
)

private val previewReceiptAttr = Attribute(
    id = AttributeId(1),
    type = AttributeType.CHECKBOX,
    title = "Tax deductible",
    listValues = "Yes;No",
)

@Composable
internal fun TransactionEditRegularPreviewBody(modifier: Modifier = Modifier) {
    val categories = listOf(previewGroceries, previewDining)
    TransactionEditScreenContent(
        uiState = TransactionEditUiState(
            isLoading = false,
            isEditMode = true,
            mode = TransactionEditorMode.TRANSACTION,
            status = TransactionStatus.CLEARED,
            datetime = previewInstant,
            fromAccountId = previewChecking.id,
            payeeId = PayeeId(1),
            categoryId = previewGroceries.id,
            primaryAmountText = "42.50",
            isExpense = true,
            note = "Weekly groceries",
            tagIds = setOf(TagId(1), TagId(2)),
            attributeValues = mapOf(previewReceiptAttr.id to "true"),
            accounts = listOf(previewChecking, previewEuroCard),
            currencies = listOf(previewUsd, previewEur),
            categories = categories,
            categoryTree = BlotterFilterUtils.flattenCategoryTree(categories),
            payees = listOf(Payee(id = PayeeId(1), title = "Trader Joe's")),
            tags = listOf(
                Tag(id = TagId(1), title = "Household", color = 0xFF43A047.toInt()),
                Tag(id = TagId(2), title = "Essentials", color = 0xFF039BE5.toInt()),
            ),
            attributes = listOf(previewReceiptAttr),
            categoryAttributes = listOf(
                CategoryAttribute(previewGroceries.id, previewReceiptAttr.id),
            ),
        ),
        snackbarHostState = remember { SnackbarHostState() },
        onNavigateBack = {},
        onSaveClick = {},
        onSaveAndNewClick = {},
        onModeSelected = {},
        onStatusSelected = {},
        onDatetimeChanged = {},
        onTemplateNameChanged = {},
        onFromAccountSelected = {},
        onToAccountSelected = {},
        onPayeeSelected = {},
        onCategorySelected = {},
        onSplitModeSelected = {},
        onOriginalCurrencySelected = {},
        onPrimaryAmountChanged = {},
        onExpenseSignChanged = {},
        onSecondaryAmountChanged = {},
        onRateChanged = {},
        onNoteChanged = {},
        onTagsSelected = {},
        onAttributeValueChanged = { _, _ -> },
        onAddSplitClick = {},
        onEditSplitClick = {},
        onDeleteSplitClick = {},
        onAdjustParentAmountToSplits = {},
        onAdjustSplitsEvenly = {},
        onAdjustLastSplit = {},
        onSplitCategorySelected = {},
        onSplitToAccountSelected = {},
        onSplitFromAmountChanged = {},
        onSplitExpenseSignChanged = {},
        onSplitToAmountChanged = {},
        onSplitRateChanged = {},
        onSplitTagsSelected = {},
        onSplitNoteChanged = {},
        onSplitAttributeValueChanged = { _, _ -> },
        onSaveSplit = {},
        onDismissSplitEditor = {},
        modifier = modifier,
    )
}

@Preview(name = "Edit Regular Transaction", showBackground = true)
@Composable
private fun TransactionEditRegularPreview() {
    FintozziTheme {
        Surface {
            TransactionEditRegularPreviewBody()
        }
    }
}

@Preview(name = "New Multi-Currency Transfer", showBackground = true)
@Composable
private fun TransactionEditMultiCurrencyTransferPreview() {
    FintozziTheme {
        Surface {
            TransactionEditScreenContent(
                uiState = TransactionEditUiState(
                    isLoading = false,
                    isEditMode = false,
                    mode = TransactionEditorMode.TRANSFER,
                    status = TransactionStatus.UNRECONCILED,
                    datetime = previewInstant,
                    fromAccountId = previewChecking.id,
                    toAccountId = previewEuroCard.id,
                    primaryAmountText = "500.00",
                    secondaryAmountText = "462.50",
                    rateText = "0.925",
                    note = "Trip funding",
                    accounts = listOf(previewChecking, previewEuroCard),
                    currencies = listOf(previewUsd, previewEur),
                    categories = listOf(previewGroceries, previewDining),
                    categoryTree = BlotterFilterUtils.flattenCategoryTree(listOf(previewGroceries, previewDining)),
                ),
                snackbarHostState = remember { SnackbarHostState() },
                onNavigateBack = {},
                onSaveClick = {},
                onSaveAndNewClick = {},
                onModeSelected = {},
                onStatusSelected = {},
                onDatetimeChanged = {},
                onTemplateNameChanged = {},
                onFromAccountSelected = {},
                onToAccountSelected = {},
                onPayeeSelected = {},
                onCategorySelected = {},
                onSplitModeSelected = {},
                onOriginalCurrencySelected = {},
                onPrimaryAmountChanged = {},
                onExpenseSignChanged = {},
                onSecondaryAmountChanged = {},
                onRateChanged = {},
                onNoteChanged = {},
                onTagsSelected = {},
                onAttributeValueChanged = { _, _ -> },
                onAddSplitClick = {},
                onEditSplitClick = {},
                onDeleteSplitClick = {},
                onAdjustParentAmountToSplits = {},
                onAdjustSplitsEvenly = {},
                onAdjustLastSplit = {},
                onSplitCategorySelected = {},
                onSplitToAccountSelected = {},
                onSplitFromAmountChanged = {},
                onSplitExpenseSignChanged = {},
                onSplitToAmountChanged = {},
                onSplitRateChanged = {},
                onSplitTagsSelected = {},
                onSplitNoteChanged = {},
                onSplitAttributeValueChanged = { _, _ -> },
                onSaveSplit = {},
                onDismissSplitEditor = {},
            )
        }
    }
}

@Preview(name = "Split Transaction Editor", showBackground = true)
@Composable
private fun TransactionEditSplitPreview() {
    val categories = listOf(previewGroceries, previewDining)
    FintozziTheme {
        Surface {
            TransactionEditScreenContent(
                uiState = TransactionEditUiState(
                    isLoading = false,
                    isEditMode = false,
                    mode = TransactionEditorMode.TRANSACTION,
                    status = TransactionStatus.UNRECONCILED,
                    datetime = previewInstant,
                    fromAccountId = previewChecking.id,
                    isSplitMode = true,
                    primaryAmountText = "100.00",
                    isExpense = true,
                    splits = listOf(
                        SplitItemDraft(
                            localId = -1L,
                            categoryId = previewGroceries.id,
                            fromAmount = Amount(-6500L),
                            note = "Produce",
                        ),
                        SplitItemDraft(
                            localId = -2L,
                            categoryId = previewDining.id,
                            fromAmount = Amount(-2500L),
                        ),
                    ),
                    accounts = listOf(previewChecking, previewEuroCard),
                    currencies = listOf(previewUsd, previewEur),
                    categories = categories,
                    categoryTree = BlotterFilterUtils.flattenCategoryTree(categories),
                ),
                snackbarHostState = remember { SnackbarHostState() },
                onNavigateBack = {},
                onSaveClick = {},
                onSaveAndNewClick = {},
                onModeSelected = {},
                onStatusSelected = {},
                onDatetimeChanged = {},
                onTemplateNameChanged = {},
                onFromAccountSelected = {},
                onToAccountSelected = {},
                onPayeeSelected = {},
                onCategorySelected = {},
                onSplitModeSelected = {},
                onOriginalCurrencySelected = {},
                onPrimaryAmountChanged = {},
                onExpenseSignChanged = {},
                onSecondaryAmountChanged = {},
                onRateChanged = {},
                onNoteChanged = {},
                onTagsSelected = {},
                onAttributeValueChanged = { _, _ -> },
                onAddSplitClick = {},
                onEditSplitClick = {},
                onDeleteSplitClick = {},
                onAdjustParentAmountToSplits = {},
                onAdjustSplitsEvenly = {},
                onAdjustLastSplit = {},
                onSplitCategorySelected = {},
                onSplitToAccountSelected = {},
                onSplitFromAmountChanged = {},
                onSplitExpenseSignChanged = {},
                onSplitToAmountChanged = {},
                onSplitRateChanged = {},
                onSplitTagsSelected = {},
                onSplitNoteChanged = {},
                onSplitAttributeValueChanged = { _, _ -> },
                onSaveSplit = {},
                onDismissSplitEditor = {},
            )
        }
    }
}

@Preview(name = "Template Editor", showBackground = true)
@Composable
private fun TransactionEditTemplatePreview() {
    val categories = listOf(previewGroceries, previewDining)
    FintozziTheme {
        Surface {
            TransactionEditScreenContent(
                uiState = TransactionEditUiState(
                    isLoading = false,
                    isEditMode = false,
                    mode = TransactionEditorMode.TRANSACTION,
                    transactionType = TransactionType.TEMPLATE,
                    status = TransactionStatus.UNRECONCILED,
                    datetime = previewInstant,
                    templateName = "Monthly Groceries",
                    fromAccountId = previewChecking.id,
                    categoryId = previewGroceries.id,
                    primaryAmountText = "120.00",
                    isExpense = true,
                    accounts = listOf(previewChecking, previewEuroCard),
                    currencies = listOf(previewUsd, previewEur),
                    categories = categories,
                    categoryTree = BlotterFilterUtils.flattenCategoryTree(categories),
                ),
                snackbarHostState = remember { SnackbarHostState() },
                onNavigateBack = {},
                onSaveClick = {},
                onSaveAndNewClick = {},
                onModeSelected = {},
                onStatusSelected = {},
                onDatetimeChanged = {},
                onTemplateNameChanged = {},
                onFromAccountSelected = {},
                onToAccountSelected = {},
                onPayeeSelected = {},
                onCategorySelected = {},
                onSplitModeSelected = {},
                onOriginalCurrencySelected = {},
                onPrimaryAmountChanged = {},
                onExpenseSignChanged = {},
                onSecondaryAmountChanged = {},
                onRateChanged = {},
                onNoteChanged = {},
                onTagsSelected = {},
                onAttributeValueChanged = { _, _ -> },
                onAddSplitClick = {},
                onEditSplitClick = {},
                onDeleteSplitClick = {},
                onAdjustParentAmountToSplits = {},
                onAdjustSplitsEvenly = {},
                onAdjustLastSplit = {},
                onSplitCategorySelected = {},
                onSplitToAccountSelected = {},
                onSplitFromAmountChanged = {},
                onSplitExpenseSignChanged = {},
                onSplitToAmountChanged = {},
                onSplitRateChanged = {},
                onSplitTagsSelected = {},
                onSplitNoteChanged = {},
                onSplitAttributeValueChanged = { _, _ -> },
                onSaveSplit = {},
                onDismissSplitEditor = {},
            )
        }
    }
}

@Preview(name = "Update Balance", showBackground = true)
@Composable
private fun TransactionEditUpdateBalancePreview() {
    val categories = listOf(previewGroceries, previewDining)
    FintozziTheme {
        Surface {
            TransactionEditScreenContent(
                uiState = TransactionEditUiState(
                    isLoading = false,
                    isEditMode = false,
                    isUpdateBalanceMode = true,
                    currentBalance = Amount(125_00L),
                    mode = TransactionEditorMode.TRANSACTION,
                    transactionType = TransactionType.REGULAR,
                    status = TransactionStatus.RECONCILED,
                    datetime = previewInstant,
                    fromAccountId = previewChecking.id,
                    primaryAmountText = "140.50",
                    isExpense = false,
                    accounts = listOf(previewChecking, previewEuroCard),
                    currencies = listOf(previewUsd, previewEur),
                    categories = categories,
                    categoryTree = BlotterFilterUtils.flattenCategoryTree(categories),
                ),
                snackbarHostState = remember { SnackbarHostState() },
                onNavigateBack = {},
                onSaveClick = {},
                onSaveAndNewClick = {},
                onModeSelected = {},
                onStatusSelected = {},
                onDatetimeChanged = {},
                onTemplateNameChanged = {},
                onFromAccountSelected = {},
                onToAccountSelected = {},
                onPayeeSelected = {},
                onCategorySelected = {},
                onSplitModeSelected = {},
                onOriginalCurrencySelected = {},
                onPrimaryAmountChanged = {},
                onExpenseSignChanged = {},
                onSecondaryAmountChanged = {},
                onRateChanged = {},
                onNoteChanged = {},
                onTagsSelected = {},
                onAttributeValueChanged = { _, _ -> },
                onAddSplitClick = {},
                onEditSplitClick = {},
                onDeleteSplitClick = {},
                onAdjustParentAmountToSplits = {},
                onAdjustSplitsEvenly = {},
                onAdjustLastSplit = {},
                onSplitCategorySelected = {},
                onSplitToAccountSelected = {},
                onSplitFromAmountChanged = {},
                onSplitExpenseSignChanged = {},
                onSplitToAmountChanged = {},
                onSplitRateChanged = {},
                onSplitTagsSelected = {},
                onSplitNoteChanged = {},
                onSplitAttributeValueChanged = { _, _ -> },
                onSaveSplit = {},
                onDismissSplitEditor = {},
            )
        }
    }
}

@Preview(name = "Scheduled Transaction", showBackground = true)
@Composable
private fun TransactionEditScheduledPreview() {
    val categories = listOf(previewGroceries, previewDining)
    FintozziTheme {
        Surface {
            TransactionEditScreenContent(
                uiState = TransactionEditUiState(
                    isLoading = false,
                    isEditMode = false,
                    mode = TransactionEditorMode.TRANSACTION,
                    transactionType = TransactionType.SCHEDULED,
                    status = TransactionStatus.UNRECONCILED,
                    datetime = previewInstant,
                    fromAccountId = previewChecking.id,
                    categoryId = previewGroceries.id,
                    primaryAmountText = "1200.00",
                    isExpense = true,
                    note = "Monthly apartment rent",
                    scheduledRecurrence = ScheduledRecurrence(
                        frequency = ScheduledFrequency.MONTHLY,
                        startDate = LocalDate(2026, 12, 1),
                        startTime = LocalTime(9, 0),
                        monthlyPattern = ScheduledMonthlyPattern.EVERY_NTH_DAY,
                        monthlyDayOfMonth = 1,
                        until = ScheduledUntil.EXACTLY_TIMES,
                        exactCount = 12,
                    ),
                    notifyOnExecution = true,
                    deleteAfterExpired = true,
                    accounts = listOf(previewChecking, previewEuroCard),
                    currencies = listOf(previewUsd, previewEur),
                    categories = categories,
                    categoryTree = BlotterFilterUtils.flattenCategoryTree(categories),
                ),
                snackbarHostState = remember { SnackbarHostState() },
                onNavigateBack = {},
                onSaveClick = {},
                onSaveAndNewClick = {},
                onModeSelected = {},
                onStatusSelected = {},
                onDatetimeChanged = {},
                onTemplateNameChanged = {},
                onFromAccountSelected = {},
                onToAccountSelected = {},
                onPayeeSelected = {},
                onCategorySelected = {},
                onSplitModeSelected = {},
                onOriginalCurrencySelected = {},
                onPrimaryAmountChanged = {},
                onExpenseSignChanged = {},
                onSecondaryAmountChanged = {},
                onRateChanged = {},
                onNoteChanged = {},
                onTagsSelected = {},
                onAttributeValueChanged = { _, _ -> },
                onAddSplitClick = {},
                onEditSplitClick = {},
                onDeleteSplitClick = {},
                onAdjustParentAmountToSplits = {},
                onAdjustSplitsEvenly = {},
                onAdjustLastSplit = {},
                onSplitCategorySelected = {},
                onSplitToAccountSelected = {},
                onSplitFromAmountChanged = {},
                onSplitExpenseSignChanged = {},
                onSplitToAmountChanged = {},
                onSplitRateChanged = {},
                onSplitTagsSelected = {},
                onSplitNoteChanged = {},
                onSplitAttributeValueChanged = { _, _ -> },
                onSaveSplit = {},
                onDismissSplitEditor = {},
            )
        }
    }
}
