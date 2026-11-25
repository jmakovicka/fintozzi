package dev.jmakovicka.fintozzi.ui.csvexport.impl

import android.content.res.Resources
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import dev.jmakovicka.fintozzi.ui.common.EntitySelectorField
import dev.jmakovicka.fintozzi.ui.common.ExpandedModalBottomSheet
import dev.jmakovicka.fintozzi.ui.common.LocalDatePickerDialog
import dev.jmakovicka.fintozzi.ui.common.formatLocalDate
import dev.jmakovicka.fintozzi.ui.common.formatPeriodLabel
import dev.jmakovicka.fintozzi.ui.common.labelRes
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.time.Clock

private val EXPORT_PERIOD_PRESETS: List<PeriodPreset> = listOf(
    PeriodPreset.THIS_MONTH,
    PeriodPreset.LAST_MONTH,
    PeriodPreset.THIS_AND_LAST_MONTH,
    PeriodPreset.THIS_WEEK,
    PeriodPreset.LAST_WEEK,
    PeriodPreset.THIS_AND_LAST_WEEK,
    PeriodPreset.TODAY,
    PeriodPreset.YESTERDAY,
)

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
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            .withLocale(locale)
            .withZone(ZoneOffset.UTC)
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
                        contentDescription = stringResource(R.string.totals_breakdown_back),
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
        AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    CircularProgressIndicator()
                    Text(stringResource(R.string.csv_export_in_progress))
                }
            },
        )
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CsvExportPeriodPickerSheet(
    currentPeriod: BlotterPeriod?,
    dateFormatter: DateTimeFormatter,
    onSelectPeriod: (BlotterPeriod?) -> Unit,
    onDismiss: () -> Unit,
) {
    val today = remember {
        Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
    }
    val initialCustom = currentPeriod as? BlotterPeriod.Custom
    var customStart by remember(initialCustom) {
        mutableStateOf(initialCustom?.startDate ?: today)
    }
    var customEnd by remember(initialCustom) {
        mutableStateOf(initialCustom?.endDate ?: today)
    }
    var pickingStartDate by remember { mutableStateOf(false) }
    var pickingEndDate by remember { mutableStateOf(false) }
    var showCustomControls by remember(currentPeriod) {
        mutableStateOf(currentPeriod is BlotterPeriod.Custom)
    }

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

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val allTimeSelected = currentPeriod == null && !showCustomControls
                FilterChip(
                    selected = allTimeSelected,
                    onClick = {
                        showCustomControls = false
                        onSelectPeriod(null)
                    },
                    label = { Text(stringResource(R.string.csv_export_period_all_time)) },
                    leadingIcon = if (allTimeSelected) {
                        { Icon(Icons.Default.Check, contentDescription = null) }
                    } else {
                        null
                    },
                )

                EXPORT_PERIOD_PRESETS.forEach { preset ->
                    val selected = !showCustomControls &&
                        (currentPeriod as? BlotterPeriod.Preset)?.preset == preset
                    FilterChip(
                        selected = selected,
                        onClick = {
                            showCustomControls = false
                            onSelectPeriod(BlotterPeriod.Preset(preset))
                        },
                        label = { Text(stringResource(preset.labelRes())) },
                        leadingIcon = if (selected) {
                            { Icon(Icons.Default.Check, contentDescription = null) }
                        } else {
                            null
                        },
                    )
                }

                FilterChip(
                    selected = showCustomControls,
                    onClick = { showCustomControls = true },
                    label = { Text(stringResource(R.string.blotter_filter_period_custom)) },
                    leadingIcon = if (showCustomControls) {
                        { Icon(Icons.Default.Check, contentDescription = null) }
                    } else {
                        null
                    },
                )
            }

            if (showCustomControls) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = { pickingStartDate = true },
                        modifier = Modifier.weight(1f),
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = stringResource(R.string.blotter_filter_period_from),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = formatLocalDate(customStart, dateFormatter),
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = { pickingEndDate = true },
                        modifier = Modifier.weight(1f),
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = stringResource(R.string.blotter_filter_period_to),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = formatLocalDate(customEnd, dateFormatter),
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        onClick = {
                            val start = if (customStart <= customEnd) customStart else customEnd
                            val end = if (customStart <= customEnd) customEnd else customStart
                            onSelectPeriod(BlotterPeriod.Custom(start, end))
                        },
                    ) {
                        Text(stringResource(R.string.blotter_filter_apply))
                    }
                }
            }
        }
    }

    if (pickingStartDate) {
        LocalDatePickerDialog(
            initialDate = customStart,
            onDateSelected = { picked ->
                customStart = picked
                if (customEnd < picked) customEnd = picked
                pickingStartDate = false
            },
            onDismiss = { pickingStartDate = false },
        )
    }

    if (pickingEndDate) {
        LocalDatePickerDialog(
            initialDate = customEnd,
            onDateSelected = { picked ->
                customEnd = picked
                if (customStart > picked) customStart = picked
                pickingEndDate = false
            },
            onDismiss = { pickingEndDate = false },
        )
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
