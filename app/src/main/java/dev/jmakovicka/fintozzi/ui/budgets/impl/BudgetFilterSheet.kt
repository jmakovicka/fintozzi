package dev.jmakovicka.fintozzi.ui.budgets.impl

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.blotter.BlotterPeriod
import dev.jmakovicka.fintozzi.data.blotter.PeriodPreset
import dev.jmakovicka.fintozzi.data.budget.BudgetSortOrder
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.time.Clock
import kotlin.time.Instant

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BudgetFilterBottomSheet(
    currentPeriod: BlotterPeriod?,
    currentSortOrder: BudgetSortOrder,
    onSelectPeriod: (BlotterPeriod?) -> Unit,
    onSelectSortOrder: (BudgetSortOrder) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        BudgetFilterSheetContent(
            currentPeriod = currentPeriod,
            currentSortOrder = currentSortOrder,
            onSelectPeriod = { period ->
                onSelectPeriod(period)
                onDismiss()
            },
            onSelectSortOrder = onSelectSortOrder,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun BudgetFilterSheetContent(
    currentPeriod: BlotterPeriod?,
    currentSortOrder: BudgetSortOrder,
    onSelectPeriod: (BlotterPeriod?) -> Unit,
    onSelectSortOrder: (BudgetSortOrder) -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalLocale.current.platformLocale
    val dateFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            .withLocale(locale)
            .withZone(ZoneOffset.UTC)
    }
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

    val presetOptions = listOf(
        PeriodPreset.THIS_MONTH,
        PeriodPreset.LAST_MONTH,
        PeriodPreset.THIS_AND_LAST_MONTH,
        PeriodPreset.THIS_WEEK,
        PeriodPreset.LAST_WEEK,
        PeriodPreset.THIS_AND_LAST_WEEK,
        PeriodPreset.TODAY,
        PeriodPreset.YESTERDAY,
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.budget_filter_sheet_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )

        // Sort order section
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.budget_sort_by),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val orders = BudgetSortOrder.entries
                orders.forEachIndexed { index, order ->
                    SegmentedButton(
                        selected = currentSortOrder == order,
                        onClick = { onSelectSortOrder(order) },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = orders.size),
                    ) {
                        Text(text = stringResource(order.labelRes()))
                    }
                }
            }
        }

        HorizontalDivider(
            thickness = Dp.Hairline,
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        // Period section
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.blotter_filter_period),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FilterChip(
                    selected = currentPeriod == null && !showCustomControls,
                    onClick = {
                        showCustomControls = false
                        onSelectPeriod(null)
                    },
                    label = { Text(stringResource(R.string.budget_all_periods)) },
                    leadingIcon = if (currentPeriod == null && !showCustomControls) {
                        { Icon(Icons.Default.Check, contentDescription = null) }
                    } else {
                        null
                    },
                )

                presetOptions.forEach { preset ->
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
                        Icon(
                            imageVector = Icons.Default.CalendarToday,
                            contentDescription = null,
                            modifier = Modifier.padding(end = 6.dp),
                        )
                        Text(
                            text = "${stringResource(R.string.blotter_filter_period_from)}: ${
                                formatUtcLocalDate(customStart, dateFormatter)
                            }",
                            maxLines = 1,
                        )
                    }
                    OutlinedButton(
                        onClick = { pickingEndDate = true },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Default.CalendarToday,
                            contentDescription = null,
                            modifier = Modifier.padding(end = 6.dp),
                        )
                        Text(
                            text = "${stringResource(R.string.blotter_filter_period_to)}: ${
                                formatUtcLocalDate(customEnd, dateFormatter)
                            }",
                            maxLines = 1,
                        )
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LocalDatePickerDialog(
    initialDate: LocalDate,
    onDateSelected: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    val initialMillis = remember(initialDate) {
        initialDate.atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds()
    }
    val state = rememberDatePickerState(initialSelectedDateMillis = initialMillis)

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    val millis = state.selectedDateMillis ?: initialMillis
                    val date = Instant.fromEpochMilliseconds(millis)
                        .toLocalDateTime(TimeZone.UTC)
                        .date
                    onDateSelected(date)
                },
            ) {
                Text(stringResource(R.string.action_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    ) {
        DatePicker(state = state)
    }
}

internal fun BudgetSortOrder.labelRes(): Int = when (this) {
    BudgetSortOrder.DATE -> R.string.budget_sort_date
    BudgetSortOrder.NAME -> R.string.budget_sort_name
    BudgetSortOrder.AMOUNT -> R.string.budget_sort_amount
}

internal fun PeriodPreset.labelRes(): Int = when (this) {
    PeriodPreset.TODAY -> R.string.blotter_filter_period_today
    PeriodPreset.YESTERDAY -> R.string.blotter_filter_period_yesterday
    PeriodPreset.THIS_WEEK -> R.string.blotter_filter_period_this_week
    PeriodPreset.THIS_MONTH -> R.string.blotter_filter_period_this_month
    PeriodPreset.LAST_WEEK -> R.string.blotter_filter_period_last_week
    PeriodPreset.LAST_MONTH -> R.string.blotter_filter_period_last_month
    PeriodPreset.THIS_AND_LAST_WEEK -> R.string.blotter_filter_period_this_and_last_week
    PeriodPreset.THIS_AND_LAST_MONTH -> R.string.blotter_filter_period_this_and_last_month
    PeriodPreset.CUSTOM -> R.string.blotter_filter_period_custom
}

private fun formatUtcLocalDate(date: LocalDate, formatter: DateTimeFormatter): String {
    val epochMillis = date.atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds()
    return formatter.format(java.time.Instant.ofEpochMilli(epochMillis))
}

@Composable
internal fun formatBudgetPeriodLabel(
    period: BlotterPeriod,
    dateFormatter: DateTimeFormatter,
): String = when (period) {
    is BlotterPeriod.Preset -> stringResource(period.preset.labelRes())
    is BlotterPeriod.Custom -> {
        val start = formatUtcLocalDate(period.startDate, dateFormatter)
        val end = formatUtcLocalDate(period.endDate, dateFormatter)
        if (start == end) start else "$start – $end"
    }
}

@Preview(name = "Budget Filter Sheet", showBackground = true)
@Composable
private fun BudgetFilterSheetPreview() {
    FintozziTheme {
        Surface {
            BudgetFilterSheetContent(
                currentPeriod = BlotterPeriod.Preset(PeriodPreset.THIS_MONTH),
                currentSortOrder = BudgetSortOrder.DATE,
                onSelectPeriod = {},
                onSelectSortOrder = {},
            )
        }
    }
}
