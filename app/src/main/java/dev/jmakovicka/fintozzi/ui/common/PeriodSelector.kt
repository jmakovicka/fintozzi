package dev.jmakovicka.fintozzi.ui.common

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.blotter.BlotterPeriod
import dev.jmakovicka.fintozzi.data.blotter.PeriodPreset
import dev.jmakovicka.fintozzi.data.preferences.FiscalYearStart
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.time.Clock

/**
 * Compact, pill-based period selector shared across period pickers (Blotter, Budgets, CSV export,
 * and Planner). Renders [presets] (plus an optional "All" chip and a "Custom range" chip) in a
 * wrapping [FlowRow], and expands an inline [CustomDateRangeSelector] with an Apply button when
 * the custom option is active.
 */
@Composable
fun <P> PeriodSelector(
    presets: List<P>,
    selectedPreset: P?,
    isCustomSelected: Boolean,
    presetLabel: @Composable (P) -> String,
    onSelectPreset: (P) -> Unit,
    initialCustomStart: LocalDate,
    initialCustomEnd: LocalDate,
    dateFormatter: DateTimeFormatter,
    onApplyCustomRange: (start: LocalDate, end: LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    allOptionLabel: String? = null,
    isAllSelected: Boolean = false,
    onSelectAll: (() -> Unit)? = null,
    @StringRes customOptionLabelRes: Int = R.string.blotter_filter_period_custom,
    @StringRes applyCustomLabelRes: Int = R.string.blotter_filter_apply,
    @StringRes datePickerDismissLabelRes: Int = R.string.action_cancel,
) {
    var showCustomControls by remember(isCustomSelected, selectedPreset, isAllSelected) {
        mutableStateOf(isCustomSelected)
    }
    var customStart by remember(initialCustomStart) { mutableStateOf(initialCustomStart) }
    var customEnd by remember(initialCustomEnd) { mutableStateOf(initialCustomEnd) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (allOptionLabel != null && onSelectAll != null) {
                PeriodFilterChip(
                    label = allOptionLabel,
                    selected = isAllSelected && !showCustomControls,
                    onClick = {
                        showCustomControls = false
                        onSelectAll()
                    },
                )
            }

            presets.forEach { preset ->
                val selected = !showCustomControls && selectedPreset == preset
                PeriodFilterChip(
                    label = presetLabel(preset),
                    selected = selected,
                    onClick = {
                        showCustomControls = false
                        onSelectPreset(preset)
                    },
                )
            }

            PeriodFilterChip(
                label = stringResource(customOptionLabelRes),
                selected = showCustomControls,
                onClick = { showCustomControls = true },
            )
        }

        if (showCustomControls) {
            CustomDateRangeSelector(
                startDate = customStart,
                endDate = customEnd,
                dateFormatter = dateFormatter,
                onStartDateChange = { customStart = it },
                onEndDateChange = { customEnd = it },
                dismissLabelRes = datePickerDismissLabelRes,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                Button(
                    onClick = {
                        val (orderedStart, orderedEnd) = if (customStart <= customEnd) {
                            customStart to customEnd
                        } else {
                            customEnd to customStart
                        }
                        onApplyCustomRange(orderedStart, orderedEnd)
                    },
                ) {
                    Text(text = stringResource(applyCustomLabelRes))
                }
            }
        }
    }
}

/**
 * Convenience [PeriodSelector] specialized for [BlotterPeriod].
 */
@Composable
fun BlotterPeriodSelector(
    selectedPeriod: BlotterPeriod?,
    dateFormatter: DateTimeFormatter,
    onSelectPeriod: (BlotterPeriod?) -> Unit,
    modifier: Modifier = Modifier,
    presets: List<PeriodPreset> = STANDARD_PERIOD_PRESETS,
    today: LocalDate? = null,
    firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
    fiscalYearStart: FiscalYearStart = FiscalYearStart.DEFAULT,
    allOptionLabel: String? = null,
    @StringRes applyCustomLabelRes: Int = R.string.blotter_filter_apply,
    @StringRes datePickerDismissLabelRes: Int = R.string.action_cancel,
) {
    val resolvedToday = today ?: remember {
        Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
    }
    val initialRange = remember(selectedPeriod, resolvedToday, firstDayOfWeek, fiscalYearStart) {
        selectedPeriod?.toDateRange(
            today = resolvedToday,
            firstDayOfWeek = firstDayOfWeek,
            fiscalYearStart = fiscalYearStart,
        )
    }

    PeriodSelector(
        presets = presets,
        selectedPreset = (selectedPeriod as? BlotterPeriod.Preset)?.preset,
        isCustomSelected = selectedPeriod is BlotterPeriod.Custom,
        presetLabel = { stringResource(it.labelRes()) },
        onSelectPreset = { preset -> onSelectPeriod(BlotterPeriod.Preset(preset)) },
        initialCustomStart = initialRange?.start ?: resolvedToday,
        initialCustomEnd = initialRange?.endInclusive ?: resolvedToday,
        dateFormatter = dateFormatter,
        onApplyCustomRange = { start, end ->
            onSelectPeriod(orderedCustomPeriod(start, end))
        },
        modifier = modifier,
        allOptionLabel = allOptionLabel,
        isAllSelected = selectedPeriod == null,
        onSelectAll = if (allOptionLabel != null) {
            { onSelectPeriod(null) }
        } else {
            null
        },
        applyCustomLabelRes = applyCustomLabelRes,
        datePickerDismissLabelRes = datePickerDismissLabelRes,
    )
}

@Composable
private fun PeriodFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(text = label) },
        leadingIcon = if (selected) {
            {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    modifier = Modifier.size(FilterChipDefaults.IconSize),
                )
            }
        } else {
            null
        },
    )
}

private val PREVIEW_DATE_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.US)

@Preview(name = "Period Selector - Preset", showBackground = true)
@Composable
private fun BlotterPeriodSelectorPresetPreview() {
    FintozziTheme(darkTheme = false, dynamicColor = false) {
        Surface {
            BlotterPeriodSelector(
                selectedPeriod = BlotterPeriod.Preset(PeriodPreset.THIS_MONTH),
                dateFormatter = PREVIEW_DATE_FORMATTER,
                onSelectPeriod = {},
                today = LocalDate(2026, 11, 24),
                allOptionLabel = stringResource(R.string.budget_all_periods),
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}

@Preview(name = "Period Selector - Custom Range", showBackground = true)
@Composable
private fun BlotterPeriodSelectorCustomPreview() {
    FintozziTheme(darkTheme = false, dynamicColor = false) {
        Surface {
            BlotterPeriodSelector(
                selectedPeriod = BlotterPeriod.Custom(
                    startDate = LocalDate(2026, 11, 1),
                    endDate = LocalDate(2026, 11, 24),
                ),
                dateFormatter = PREVIEW_DATE_FORMATTER,
                onSelectPeriod = {},
                today = LocalDate(2026, 11, 24),
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}
