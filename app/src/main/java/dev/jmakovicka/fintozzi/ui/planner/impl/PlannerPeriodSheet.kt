package dev.jmakovicka.fintozzi.ui.planner.impl

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.planner.PlannerPeriod
import dev.jmakovicka.fintozzi.data.planner.PlannerPeriodPreset
import dev.jmakovicka.fintozzi.data.planner.resolveDateRange
import dev.jmakovicka.fintozzi.ui.common.EntitySelectorField
import dev.jmakovicka.fintozzi.ui.common.ExpandedModalBottomSheet
import dev.jmakovicka.fintozzi.ui.common.LocalDatePickerDialog
import dev.jmakovicka.fintozzi.ui.common.formatLocalDate
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.time.Clock

@Composable
internal fun PlannerPeriodBottomSheet(
    currentPeriod: PlannerPeriod,
    firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
    onApply: (PlannerPeriod) -> Unit,
    onDismiss: () -> Unit,
) {
    val today = remember {
        Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
    }
    ExpandedModalBottomSheet(onDismissRequest = onDismiss) {
        PlannerPeriodSheetContent(
            currentPeriod = currentPeriod,
            today = today,
            firstDayOfWeek = firstDayOfWeek,
            onApply = onApply,
            onDismiss = onDismiss,
        )
    }
}

@Composable
internal fun PlannerPeriodSheetContent(
    currentPeriod: PlannerPeriod,
    today: LocalDate,
    onApply: (PlannerPeriod) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
) {
    val initialPreset = when (currentPeriod) {
        is PlannerPeriod.Preset -> currentPeriod.preset
        is PlannerPeriod.Custom -> PlannerPeriodPreset.CUSTOM
    }
    val initialRange = currentPeriod.toDateRange(today, firstDayOfWeek = firstDayOfWeek)

    var selectedPreset by remember(currentPeriod) { mutableStateOf(initialPreset) }
    var customStart by remember(currentPeriod) { mutableStateOf(initialRange.start) }
    var customEnd by remember(currentPeriod) { mutableStateOf(initialRange.endInclusive) }
    var showStartPicker by remember { mutableStateOf(false) }
    var showEndPicker by remember { mutableStateOf(false) }

    val locale = LocalLocale.current.platformLocale
    val resources = LocalResources.current
    val dateFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    }

    val isCustomValid = selectedPreset != PlannerPeriodPreset.CUSTOM || customEnd >= customStart

    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 8.dp, top = 4.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.planner_period_sheet_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.transaction_edit_close),
                )
            }
        }

        HorizontalDivider(
            thickness = Dp.Hairline,
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 6.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup(),
            ) {
                PlannerPeriodPreset.entries.forEach { preset ->
                    val isSelected = selectedPreset == preset
                    val rangePreview = if (preset == PlannerPeriodPreset.CUSTOM) {
                        null
                    } else {
                        formatPlannerDateRange(
                            preset.resolveDateRange(today, firstDayOfWeek = firstDayOfWeek),
                            dateFormatter,
                            resources,
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = isSelected,
                                role = Role.RadioButton,
                                onClick = {
                                    selectedPreset = preset
                                    if (preset != PlannerPeriodPreset.CUSTOM) {
                                        onApply(PlannerPeriod.Preset(preset))
                                    }
                                },
                            )
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        RadioButton(
                            selected = isSelected,
                            onClick = null,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(preset.labelRes()),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (rangePreview != null) {
                                Text(
                                    text = rangePreview,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            if (selectedPreset == PlannerPeriodPreset.CUSTOM) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        EntitySelectorField(
                            label = stringResource(R.string.blotter_filter_period_from),
                            value = formatLocalDate(customStart, dateFormatter),
                            leadingIcon = Icons.Default.CalendarToday,
                            onClick = { showStartPicker = true },
                            modifier = Modifier.weight(1f),
                        )
                        EntitySelectorField(
                            label = stringResource(R.string.blotter_filter_period_to),
                            value = formatLocalDate(customEnd, dateFormatter),
                            leadingIcon = Icons.Default.CalendarToday,
                            onClick = { showEndPicker = true },
                            isError = !isCustomValid,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (!isCustomValid) {
                        Text(
                            text = stringResource(R.string.planner_period_invalid_range),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }

        if (selectedPreset == PlannerPeriodPreset.CUSTOM) {
            HorizontalDivider(
                thickness = Dp.Hairline,
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
                Button(
                    onClick = {
                        onApply(PlannerPeriod.Custom(startDate = customStart, endDate = customEnd))
                    },
                    enabled = isCustomValid,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.blotter_filter_apply))
                }
            }
        } else {
            Spacer(modifier = Modifier.height(8.dp))
        }
    }

    if (showStartPicker) {
        LocalDatePickerDialog(
            initialDate = customStart,
            onDateSelected = { picked ->
                customStart = picked
                if (customEnd < picked) {
                    customEnd = picked.plus(1, DateTimeUnit.MONTH)
                }
                showStartPicker = false
            },
            onDismiss = { showStartPicker = false },
        )
    }

    if (showEndPicker) {
        LocalDatePickerDialog(
            initialDate = customEnd,
            onDateSelected = { picked ->
                customEnd = picked
                showEndPicker = false
            },
            onDismiss = { showEndPicker = false },
        )
    }
}

private val PREVIEW_PLANNER_TODAY = LocalDate(2026, 11, 24)

@Preview(showBackground = true)
@Composable
private fun PlannerPeriodSheetPreview() {
    FintozziTheme {
        Surface {
            PlannerPeriodSheetContent(
                currentPeriod = PlannerPeriod.Custom(
                    startDate = PREVIEW_PLANNER_TODAY,
                    endDate = LocalDate(2026, 12, 31),
                ),
                today = PREVIEW_PLANNER_TODAY,
                onApply = {},
                onDismiss = {},
            )
        }
    }
}
