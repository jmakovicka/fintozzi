package dev.jmakovicka.fintozzi.ui.csvimport.impl

import android.content.res.Resources
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.csv.CsvImportError
import dev.jmakovicka.fintozzi.data.csv.CsvTransactionImportParser
import dev.jmakovicka.fintozzi.data.repository.CsvImportAccountOption
import dev.jmakovicka.fintozzi.data.repository.CsvImportSummary
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.ui.common.EntitySelectorField
import dev.jmakovicka.fintozzi.ui.common.ExpandedModalBottomSheet
import dev.jmakovicka.fintozzi.ui.common.FuzzySearchMatcher
import dev.jmakovicka.fintozzi.ui.common.PickerSearchField
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import kotlin.time.Instant

private val CSV_MIME_TYPES = arrayOf(
    "text/csv",
    "text/comma-separated-values",
    "text/plain",
    "*/*",
)

private data class CsvColumnHelpItem(
    val columnNames: List<String>,
    @StringRes val descriptionRes: Int,
    val isRequired: Boolean = false,
)

private val CSV_COLUMN_HELP_ITEMS = listOf(
    CsvColumnHelpItem(
        columnNames = listOf(CsvTransactionImportParser.COL_DATE),
        descriptionRes = R.string.csv_import_help_col_date,
        isRequired = true,
    ),
    CsvColumnHelpItem(
        columnNames = listOf(CsvTransactionImportParser.COL_AMOUNT),
        descriptionRes = R.string.csv_import_help_col_amount,
        isRequired = true,
    ),
    CsvColumnHelpItem(
        columnNames = listOf(CsvTransactionImportParser.COL_TIME),
        descriptionRes = R.string.csv_import_help_col_time,
    ),
    CsvColumnHelpItem(
        columnNames = listOf(CsvTransactionImportParser.COL_CURRENCY),
        descriptionRes = R.string.csv_import_help_col_currency,
    ),
    CsvColumnHelpItem(
        columnNames = listOf(
            CsvTransactionImportParser.COL_ORIGINAL_AMOUNT,
            CsvTransactionImportParser.COL_ORIGINAL_CURRENCY,
        ),
        descriptionRes = R.string.csv_import_help_col_original_amount,
    ),
    CsvColumnHelpItem(
        columnNames = listOf(
            CsvTransactionImportParser.COL_CATEGORY,
            CsvTransactionImportParser.COL_PARENT,
        ),
        descriptionRes = R.string.csv_import_help_col_category,
    ),
    CsvColumnHelpItem(
        columnNames = listOf(CsvTransactionImportParser.COL_PAYEE),
        descriptionRes = R.string.csv_import_help_col_payee,
    ),
    CsvColumnHelpItem(
        columnNames = listOf(CsvTransactionImportParser.COL_PROJECT),
        descriptionRes = R.string.csv_import_help_col_project,
    ),
    CsvColumnHelpItem(
        columnNames = listOf(CsvTransactionImportParser.COL_NOTE),
        descriptionRes = R.string.csv_import_help_col_note,
    ),
    CsvColumnHelpItem(
        columnNames = listOf(CsvTransactionImportParser.COL_STATUS),
        descriptionRes = R.string.csv_import_help_col_status,
    ),
)

@Composable
internal fun CsvImportScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CsvImportViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.selectFile(uri)
        }
    }

    CsvImportScreenContent(
        uiState = uiState,
        onNavigateBack = onNavigateBack,
        onSelectAccount = viewModel::selectAccount,
        onToggleCounterAccount = viewModel::toggleCounterAccount,
        onSelectAllCounterAccounts = viewModel::selectAllCounterAccounts,
        onClearCounterAccounts = viewModel::clearCounterAccounts,
        onPickFileClick = { filePickerLauncher.launch(CSV_MIME_TYPES) },
        onClearFile = viewModel::clearFile,
        onImportClick = viewModel::startImport,
        onDismissResult = viewModel::dismissResult,
        modifier = modifier,
    )
}

@Composable
internal fun CsvImportScreenContent(
    uiState: CsvImportUiState,
    onNavigateBack: () -> Unit,
    onSelectAccount: (AccountId) -> Unit,
    onToggleCounterAccount: (AccountId) -> Unit,
    onSelectAllCounterAccounts: () -> Unit,
    onClearCounterAccounts: () -> Unit,
    onPickFileClick: () -> Unit,
    onClearFile: () -> Unit,
    onImportClick: () -> Unit,
    onDismissResult: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showAccountPicker by remember { mutableStateOf(false) }
    var showCounterAccountsPicker by remember { mutableStateOf(false) }
    var showHelpSheet by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    text = stringResource(R.string.csv_import_title),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            navigationIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.totals_breakdown_back),
                    )
                }
            },
            actions = {
                IconButton(onClick = { showHelpSheet = true }) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = stringResource(R.string.csv_import_help_title),
                    )
                }
            },
            windowInsets = WindowInsets(0),
        )

        HorizontalDivider(
            thickness = Dp.Hairline,
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val selectedAccount = uiState.selectedAccount
            val noActiveAccounts = !uiState.isLoadingAccounts && uiState.accounts.isEmpty()

            EntitySelectorField(
                label = stringResource(R.string.csv_import_account_label),
                value = when {
                    selectedAccount != null -> stringResource(
                        R.string.csv_import_account_display_format,
                        selectedAccount.account.title,
                        selectedAccount.currency.name,
                    )
                    noActiveAccounts -> stringResource(R.string.csv_import_no_accounts_placeholder)
                    else -> stringResource(R.string.csv_import_account_placeholder)
                },
                onClick = { showAccountPicker = true },
                leadingIcon = Icons.Default.AccountBalanceWallet,
                isPlaceholder = selectedAccount == null,
                isError = noActiveAccounts,
                errorText = if (noActiveAccounts) {
                    stringResource(R.string.csv_import_no_accounts_hint)
                } else {
                    null
                },
                enabled = !uiState.isImporting && uiState.accounts.isNotEmpty(),
            )

            val eligibleCounterAccounts = uiState.eligibleCounterAccounts
            val selectedCounterAccounts = uiState.selectedCounterAccounts
            val counterAccountsSummary = when {
                selectedCounterAccounts.size == 1 -> selectedCounterAccounts.first().account.title
                selectedCounterAccounts.size > 1 -> stringResource(
                    R.string.blotter_filter_multi_summary,
                    selectedCounterAccounts.first().account.title,
                    selectedCounterAccounts.size - 1,
                )
                selectedAccount != null && eligibleCounterAccounts.isEmpty() -> stringResource(
                    R.string.csv_import_counter_accounts_none_eligible,
                    selectedAccount.currency.name,
                )
                else -> stringResource(R.string.csv_import_counter_accounts_placeholder)
            }

            EntitySelectorField(
                label = stringResource(R.string.csv_import_counter_accounts_label),
                value = counterAccountsSummary,
                onClick = { showCounterAccountsPicker = true },
                leadingIcon = Icons.Default.SwapHoriz,
                isPlaceholder = selectedCounterAccounts.isEmpty(),
                enabled = !uiState.isImporting && eligibleCounterAccounts.isNotEmpty(),
                onClear = if (selectedCounterAccounts.isNotEmpty()) onClearCounterAccounts else null,
            )

            EntitySelectorField(
                label = stringResource(R.string.csv_import_file_label),
                value = uiState.selectedFileName
                    ?: stringResource(R.string.csv_import_file_placeholder),
                onClick = onPickFileClick,
                leadingIcon = Icons.Default.Description,
                isPlaceholder = uiState.selectedFileName == null,
                enabled = !uiState.isImporting,
                onClear = if (uiState.selectedFileName != null) onClearFile else null,
            )

            Button(
                onClick = onImportClick,
                enabled = uiState.canImport,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.FileDownload,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = stringResource(R.string.csv_import_action_import))
            }
        }
    }

    if (showAccountPicker) {
        CsvImportAccountPickerSheet(
            accounts = uiState.accounts,
            selectedAccountId = uiState.selectedAccountId,
            onSelect = { accountId ->
                onSelectAccount(accountId)
                showAccountPicker = false
            },
            onDismiss = { showAccountPicker = false },
        )
    }

    if (showCounterAccountsPicker) {
        val targetCurrencyName = uiState.selectedAccount?.currency?.name.orEmpty()
        CsvImportCounterAccountsPickerSheet(
            accounts = uiState.eligibleCounterAccounts,
            selectedAccountIds = uiState.selectedCounterAccountIds,
            currencyName = targetCurrencyName,
            onToggle = onToggleCounterAccount,
            onSelectAll = onSelectAllCounterAccounts,
            onClearAll = onClearCounterAccounts,
            onDismiss = { showCounterAccountsPicker = false },
        )
    }

    if (showHelpSheet) {
        CsvFormatHelpSheet(onDismiss = { showHelpSheet = false })
    }

    if (uiState.isImporting) {
        AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    CircularProgressIndicator()
                    Text(stringResource(R.string.csv_import_in_progress))
                }
            },
        )
    }

    when (val result = uiState.result) {
        is CsvImportResult.Success -> {
            val resources = LocalResources.current
            AlertDialog(
                onDismissRequest = onDismissResult,
                title = { Text(stringResource(R.string.csv_import_success_title)) },
                text = {
                    Text(formatImportSuccessMessage(result.summary, resources))
                },
                confirmButton = {
                    TextButton(onClick = onDismissResult) {
                        Text(stringResource(R.string.action_ok))
                    }
                },
            )
        }
        is CsvImportResult.KnownError -> {
            val resources = LocalResources.current
            AlertDialog(
                onDismissRequest = onDismissResult,
                title = { Text(stringResource(R.string.csv_import_error_title)) },
                text = {
                    Text(formatImportErrorMessage(result.error, resources))
                },
                confirmButton = {
                    TextButton(onClick = onDismissResult) {
                        Text(stringResource(R.string.action_ok))
                    }
                },
            )
        }
        is CsvImportResult.UnexpectedError -> {
            AlertDialog(
                onDismissRequest = onDismissResult,
                title = { Text(stringResource(R.string.csv_import_error_title)) },
                text = {
                    Text(result.detail ?: stringResource(R.string.csv_import_error_unknown))
                },
                confirmButton = {
                    TextButton(onClick = onDismissResult) {
                        Text(stringResource(R.string.action_ok))
                    }
                },
            )
        }
        null -> Unit
    }
}

@Composable
private fun CsvFormatHelpSheet(
    onDismiss: () -> Unit,
) {
    ExpandedModalBottomSheet(onDismissRequest = onDismiss) {
        CsvFormatHelpContent(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
        )
    }
}

@Composable
private fun CsvFormatHelpContent(
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Text(
                text = stringResource(R.string.csv_import_help_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }

        Text(
            text = stringResource(R.string.csv_import_help_format_summary),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        HorizontalDivider(
            thickness = Dp.Hairline,
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        Text(
            text = stringResource(R.string.csv_import_help_transfers_heading),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
        )

        Text(
            text = stringResource(R.string.csv_import_help_transfers_summary),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        HorizontalDivider(
            thickness = Dp.Hairline,
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        Text(
            text = stringResource(R.string.csv_import_help_columns_heading),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
        )

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CSV_COLUMN_HELP_ITEMS.forEach { item ->
                CsvColumnHelpRow(item = item)
            }
        }
    }
}

@Composable
private fun CsvColumnHelpRow(
    item: CsvColumnHelpItem,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            item.columnNames.forEach { columnName ->
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                ) {
                    Text(
                        text = columnName,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Medium,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
            if (item.isRequired) {
                Text(
                    text = stringResource(R.string.csv_import_help_required_badge),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        Text(
            text = stringResource(item.descriptionRes),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun CsvImportAccountPickerSheet(
    accounts: List<CsvImportAccountOption>,
    selectedAccountId: AccountId?,
    onSelect: (AccountId) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filteredAccounts = remember(accounts, query) {
        FuzzySearchMatcher.filterAndRank(
            items = accounts,
            query = query,
            primaryText = { it.account.title },
            secondaryText = { "${it.currency.name} ${it.currency.title}" },
        )
    }

    ExpandedModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            Text(
                text = stringResource(R.string.csv_import_account_picker_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )

            PickerSearchField(
                query = query,
                onQueryChange = { query = it },
            )

            if (filteredAccounts.isEmpty()) {
                EmptyAccountPickerMessage()
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                ) {
                    items(
                        items = filteredAccounts,
                        key = { it.account.id.value },
                    ) { option ->
                        val isSelected = option.account.id == selectedAccountId
                        ListItem(
                            onClick = { onSelect(option.account.id) },
                            leadingContent = {
                                Icon(
                                    imageVector = Icons.Default.AccountBalanceWallet,
                                    contentDescription = null,
                                    tint = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            },
                            supportingContent = {
                                Text(text = option.currency.name)
                            },
                            trailingContent = if (isSelected) {
                                {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            } else {
                                null
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        ) {
                            Text(
                                text = option.account.title,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun CsvImportCounterAccountsPickerSheet(
    accounts: List<CsvImportAccountOption>,
    selectedAccountIds: Set<AccountId>,
    currencyName: String,
    onToggle: (AccountId) -> Unit,
    onSelectAll: () -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filteredAccounts = remember(accounts, query) {
        FuzzySearchMatcher.filterAndRank(
            items = accounts,
            query = query,
            primaryText = { it.account.title },
            secondaryText = { "${it.currency.name} ${it.currency.title}" },
        )
    }
    val allSelected = accounts.isNotEmpty() && accounts.all { it.account.id in selectedAccountIds }

    ExpandedModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.csv_import_counter_accounts_picker_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = if (allSelected) onClearAll else onSelectAll) {
                    Text(
                        text = stringResource(
                            if (allSelected) {
                                R.string.csv_import_counter_accounts_clear_all
                            } else {
                                R.string.csv_import_counter_accounts_select_all
                            },
                        ),
                    )
                }
            }

            Text(
                text = stringResource(R.string.csv_import_counter_accounts_picker_hint, currencyName),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )

            PickerSearchField(
                query = query,
                onQueryChange = { query = it },
            )

            if (filteredAccounts.isEmpty()) {
                EmptyAccountPickerMessage()
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                ) {
                    items(
                        items = filteredAccounts,
                        key = { it.account.id.value },
                    ) { option ->
                        val checked = option.account.id in selectedAccountIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 52.dp)
                                .toggleable(
                                    value = checked,
                                    role = Role.Checkbox,
                                    onValueChange = { onToggle(option.account.id) },
                                )
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = null,
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = option.account.title,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = option.currency.name,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDismiss) {
                    Text(text = stringResource(R.string.csv_import_counter_accounts_done))
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun EmptyAccountPickerMessage() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 32.dp, horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.csv_import_account_picker_no_matches),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun formatImportSuccessMessage(
    summary: CsvImportSummary,
    resources: Resources,
): String {
    if (summary.importedTransactionsCount == 0 && summary.pairedTransfersCount == 0) {
        return resources.getString(R.string.csv_import_success_empty)
    }

    val paragraphs = buildList {
        when {
            summary.importedTransactionsCount > 0 && summary.pairedTransfersCount > 0 -> {
                add(
                    resources.getQuantityString(
                        R.plurals.csv_import_success_transactions,
                        summary.importedTransactionsCount,
                        summary.importedTransactionsCount,
                        summary.accountTitle,
                    ),
                )
                add(
                    resources.getQuantityString(
                        R.plurals.csv_import_success_paired_transfers_line,
                        summary.pairedTransfersCount,
                        summary.pairedTransfersCount,
                    ),
                )
            }
            summary.importedTransactionsCount > 0 -> {
                add(
                    resources.getQuantityString(
                        R.plurals.csv_import_success_transactions,
                        summary.importedTransactionsCount,
                        summary.importedTransactionsCount,
                        summary.accountTitle,
                    ),
                )
            }
            else -> {
                add(
                    resources.getQuantityString(
                        R.plurals.csv_import_success_transfers_only,
                        summary.pairedTransfersCount,
                        summary.pairedTransfersCount,
                        summary.accountTitle,
                    ),
                )
            }
        }

        val createdParts = buildList {
            if (summary.createdCategoriesCount > 0) {
                add(
                    resources.getQuantityString(
                        R.plurals.csv_import_created_categories,
                        summary.createdCategoriesCount,
                        summary.createdCategoriesCount,
                    ),
                )
            }
            if (summary.createdPayeesCount > 0) {
                add(
                    resources.getQuantityString(
                        R.plurals.csv_import_created_payees,
                        summary.createdPayeesCount,
                        summary.createdPayeesCount,
                    ),
                )
            }
            if (summary.createdProjectsCount > 0) {
                add(
                    resources.getQuantityString(
                        R.plurals.csv_import_created_projects,
                        summary.createdProjectsCount,
                        summary.createdProjectsCount,
                    ),
                )
            }
            if (summary.createdCurrenciesCount > 0) {
                add(
                    resources.getQuantityString(
                        R.plurals.csv_import_created_currencies,
                        summary.createdCurrenciesCount,
                        summary.createdCurrenciesCount,
                    ),
                )
            }
        }
        if (createdParts.isNotEmpty()) {
            add(
                resources.getString(
                    R.string.csv_import_created_entities_prefix,
                    createdParts.joinToString(", "),
                ),
            )
        }
    }

    return paragraphs.joinToString("\n\n")
}

private fun formatImportErrorMessage(
    error: CsvImportError,
    resources: Resources,
): String = when (error) {
    CsvImportError.EmptyFile -> resources.getString(R.string.csv_import_error_empty_file)
    is CsvImportError.MissingRequiredColumns -> resources.getString(
        R.string.csv_import_error_missing_columns,
        error.columns.joinToString(", "),
    )
    is CsvImportError.InvalidDate -> resources.getString(
        R.string.csv_import_error_invalid_date,
        error.rowNumber,
        error.rawValue,
    )
    is CsvImportError.InvalidTime -> resources.getString(
        R.string.csv_import_error_invalid_time,
        error.rowNumber,
        error.rawValue,
    )
    is CsvImportError.InvalidAmount -> resources.getString(
        R.string.csv_import_error_invalid_amount,
        error.rowNumber,
        error.columnName,
        error.rawValue,
    )
    is CsvImportError.CurrencyMismatch -> resources.getString(
        R.string.csv_import_error_currency_mismatch,
        error.rowNumber,
        error.actualCurrency,
        error.expectedCurrency,
    )
    is CsvImportError.MissingOriginalCurrency -> resources.getString(
        R.string.csv_import_error_missing_original_currency,
        error.rowNumber,
    )
    is CsvImportError.InvalidStatus -> resources.getString(
        R.string.csv_import_error_invalid_status,
        error.rowNumber,
        error.rawValue,
    )
    is CsvImportError.AccountNotFound -> resources.getString(
        R.string.csv_import_error_account_not_found,
    )
}

private val PREVIEW_ACCOUNT_CREATED_AT = Instant.fromEpochMilliseconds(1_700_000_000_000L)

@Preview(showBackground = true)
@Composable
private fun CsvImportScreenPreview() {
    val eur = Currency(id = CurrencyId(1), name = "EUR", title = "Euro", symbol = "€")
    val checking = Account(
        id = AccountId(1),
        title = "Main Checking",
        creationDatetime = PREVIEW_ACCOUNT_CREATED_AT,
        currencyId = eur.id,
    )
    val savings = Account(
        id = AccountId(2),
        title = "Savings",
        creationDatetime = PREVIEW_ACCOUNT_CREATED_AT,
        currencyId = eur.id,
    )
    val wallet = Account(
        id = AccountId(3),
        title = "Cash Wallet",
        creationDatetime = PREVIEW_ACCOUNT_CREATED_AT,
        currencyId = eur.id,
    )
    FintozziTheme {
        Surface {
            CsvImportScreenContent(
                uiState = CsvImportUiState(
                    isLoadingAccounts = false,
                    accounts = listOf(
                        CsvImportAccountOption(account = checking, currency = eur),
                        CsvImportAccountOption(account = savings, currency = eur),
                        CsvImportAccountOption(account = wallet, currency = eur),
                    ),
                    selectedAccountId = checking.id,
                    selectedCounterAccountIds = setOf(savings.id, wallet.id),
                    selectedFileName = "bank_statement_2026.csv",
                ),
                onNavigateBack = {},
                onSelectAccount = {},
                onToggleCounterAccount = {},
                onSelectAllCounterAccounts = {},
                onClearCounterAccounts = {},
                onPickFileClick = {},
                onClearFile = {},
                onImportClick = {},
                onDismissResult = {},
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun CsvFormatHelpPreview() {
    FintozziTheme {
        Surface {
            CsvFormatHelpContent(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
            )
        }
    }
}
