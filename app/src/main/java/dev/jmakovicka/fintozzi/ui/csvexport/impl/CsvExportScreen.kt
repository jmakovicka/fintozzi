package dev.jmakovicka.fintozzi.ui.csvexport.impl

import android.content.res.Resources
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.blotter.BlotterPeriod
import dev.jmakovicka.fintozzi.data.blotter.PeriodPreset
import dev.jmakovicka.fintozzi.data.csv.CsvExportSummary
import dev.jmakovicka.fintozzi.ui.common.BlockingProgressDialog
import dev.jmakovicka.fintozzi.ui.common.BlotterPeriodSelector
import dev.jmakovicka.fintozzi.ui.common.EntitySelectorField
import dev.jmakovicka.fintozzi.ui.common.ExpandedModalBottomSheet
import dev.jmakovicka.fintozzi.ui.common.formatPeriodLabel
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import kotlinx.datetime.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun CsvExportScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CsvExportViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        if (uri != null) {
            viewModel.exportToUri(uri)
        }
    }

    CsvExportScreenContent(
        uiState = uiState,
        onNavigateBack = onNavigateBack,
        onSelectPeriod = viewModel::selectPeriod,
        onExportClick = {
            createDocumentLauncher.launch(CsvExportViewModel.generateExportFileName())
        },
        onDismissResult = viewModel::dismissResult,
        modifier = modifier,
    )
}

@Composable
internal fun CsvExportScreenContent(
    uiState: CsvExportUiState,
    onNavigateBack: () -> Unit,
    onSelectPeriod: (BlotterPeriod?) -> Unit,
    onExportClick: () -> Unit,
    onDismissResult: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalLocale.current.platformLocale
    val dateFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    }
    var showPeriodPicker by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    text = stringResource(R.string.csv_export_title),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            navigationIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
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
            val periodValue = uiState.period?.let { period ->
                formatPeriodLabel(period = period, dateFormatter = dateFormatter)
            } ?: stringResource(R.string.csv_export_period_all_time)

            EntitySelectorField(
                label = stringResource(R.string.blotter_filter_period),
                value = periodValue,
                onClick = { showPeriodPicker = true },
                leadingIcon = Icons.Default.CalendarToday,
                isPlaceholder = false,
                enabled = !uiState.isExporting,
                onClear = if (uiState.period != null) {
                    { onSelectPeriod(null) }
                } else {
                    null
                },
            )

            Button(
                onClick = onExportClick,
                enabled = !uiState.isExporting,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.FileUpload,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = stringResource(R.string.csv_export_action_export))
            }
        }
    }

    if (showPeriodPicker) {
        CsvExportPeriodPickerSheet(
            currentPeriod = uiState.period,
            dateFormatter = dateFormatter,
            onSelectPeriod = { selected ->
                onSelectPeriod(selected)
                showPeriodPicker = false
            },
            onDismiss = { showPeriodPicker = false },
        )
    }

    if (uiState.isExporting) {
        BlockingProgressDialog(message = stringResource(R.string.csv_export_in_progress))
    }

    when (val result = uiState.result) {
        is CsvExportResult.Success -> {
            val resources = LocalResources.current
            AlertDialog(
                onDismissRequest = onDismissResult,
                title = { Text(stringResource(R.string.csv_export_success_title)) },
                text = {
                    Text(formatExportSuccessMessage(result.summary, resources))
                },
                confirmButton = {
                    TextButton(onClick = onDismissResult) {
                        Text(stringResource(R.string.action_ok))
                    }
                },
            )
        }
        is CsvExportResult.Error -> {
            AlertDialog(
                onDismissRequest = onDismissResult,
                title = { Text(stringResource(R.string.csv_export_error_title)) },
                text = {
                    Text(result.detail ?: stringResource(R.string.csv_export_error_unknown))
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
private fun CsvExportPeriodPickerSheet(
    currentPeriod: BlotterPeriod?,
    dateFormatter: DateTimeFormatter,
    onSelectPeriod: (BlotterPeriod?) -> Unit,
    onDismiss: () -> Unit,
) {
    ExpandedModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.csv_export_period_picker_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            BlotterPeriodSelector(
                selectedPeriod = currentPeriod,
                dateFormatter = dateFormatter,
                onSelectPeriod = onSelectPeriod,
                allOptionLabel = stringResource(R.string.csv_export_period_all_time),
            )
        }
    }
}

private fun formatExportSuccessMessage(
    summary: CsvExportSummary,
    resources: Resources,
): String {
    if (summary.exportedTransactionsCount == 0) {
        return resources.getString(R.string.csv_export_success_empty)
    }
    return if (summary.exportedRowsCount != summary.exportedTransactionsCount) {
        resources.getQuantityString(
            R.plurals.csv_export_success_transactions_with_rows,
            summary.exportedTransactionsCount,
            summary.exportedTransactionsCount,
            summary.exportedRowsCount,
        )
    } else {
        resources.getQuantityString(
            R.plurals.csv_export_success_transactions,
            summary.exportedTransactionsCount,
            summary.exportedTransactionsCount,
        )
    }
}

@Preview(name = "CSV Export - Default", showBackground = true)
@Composable
private fun CsvExportScreenPreview() {
    FintozziTheme {
        Surface {
            CsvExportScreenContent(
                uiState = CsvExportUiState(
                    period = BlotterPeriod.Preset(PeriodPreset.THIS_MONTH),
                ),
                onNavigateBack = {},
                onSelectPeriod = {},
                onExportClick = {},
                onDismissResult = {},
            )
        }
    }
}

@Preview(name = "CSV Export - Custom Range", showBackground = true)
@Composable
private fun CsvExportScreenCustomRangePreview() {
    FintozziTheme {
        Surface {
            CsvExportScreenContent(
                uiState = CsvExportUiState(
                    period = BlotterPeriod.Custom(
                        startDate = LocalDate(2026, 1, 1),
                        endDate = LocalDate(2026, 11, 25),
                    ),
                ),
                onNavigateBack = {},
                onSelectPeriod = {},
                onExportClick = {},
                onDismissResult = {},
            )
        }
    }
}
