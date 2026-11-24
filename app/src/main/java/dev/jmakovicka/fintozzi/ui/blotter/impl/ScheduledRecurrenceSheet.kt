package dev.jmakovicka.fintozzi.ui.blotter.impl

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledDayOfWeek
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledFrequency
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledMonthlyPattern
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledRecurrence
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledUntil
import dev.jmakovicka.fintozzi.data.scheduled.SpecificDayPostfix
import dev.jmakovicka.fintozzi.data.scheduled.SpecificDayPrefix
import dev.jmakovicka.fintozzi.ui.common.EntitySelectorField
import dev.jmakovicka.fintozzi.ui.common.ExpandedModalBottomSheet
import dev.jmakovicka.fintozzi.ui.common.LocalDatePickerDialog
import dev.jmakovicka.fintozzi.ui.common.formatLocalDate
import dev.jmakovicka.fintozzi.ui.common.labelRes
import dev.jmakovicka.fintozzi.ui.common.shortLabelRes
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.toKotlinTimeZone
import java.time.Instant as JavaInstant
import java.time.LocalTime as JavaLocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.time.Clock
import kotlin.time.Instant

@Composable
internal fun ScheduledRecurrenceBottomSheet(
    initialRecurrence: ScheduledRecurrence?,
    anchorDatetime: Instant,
    onConfirm: (ScheduledRecurrence?) -> Unit,
    onDismiss: () -> Unit,
) {
    ExpandedModalBottomSheet(onDismissRequest = onDismiss) {
        ScheduledRecurrenceSheetContent(
            initialRecurrence = initialRecurrence,
            anchorDatetime = anchorDatetime,
            onConfirm = { recurrence ->
                onConfirm(recurrence)
                onDismiss()
            },
            onDismiss = onDismiss,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun ScheduledRecurrenceSheetContent(
    initialRecurrence: ScheduledRecurrence?,
    anchorDatetime: Instant,
    onConfirm: (ScheduledRecurrence?) -> Unit,
    onDismiss: () -> Unit,
    previewNow: Instant = remember { Clock.System.now() },
) {
    val defaultTemplate = remember(anchorDatetime) {
        ScheduledRecurrence.createDefault(
            anchorInstant = anchorDatetime,
            frequency = ScheduledFrequency.NO_RECUR,
        )
    }
    val seed = initialRecurrence ?: defaultTemplate

    var frequency by remember(seed) { mutableStateOf(seed.frequency) }
    var startDate by remember(seed) { mutableStateOf(seed.startDate) }
    var startTime by remember(seed) { mutableStateOf(seed.startTime) }
    var intervalText by remember(seed) { mutableStateOf(seed.interval.coerceAtLeast(1).toString()) }
    var weeklyDays by remember(seed) { mutableStateOf(seed.weeklyDays) }
    var monthlyPattern by remember(seed) { mutableStateOf(seed.monthlyPattern) }
    var monthlyDayText by remember(seed) { mutableStateOf(seed.monthlyDayOfMonth.coerceIn(1, 31).toString()) }
    var specificPrefix by remember(seed) { mutableStateOf(seed.specificDayPrefix) }
    var specificPostfix by remember(seed) { mutableStateOf(seed.specificDayPostfix) }
    var geekyRRuleText by remember(seed) { mutableStateOf(seed.geekyRRule) }
    var until by remember(seed) { mutableStateOf(seed.until) }
    var exactCountText by remember(seed) { mutableStateOf(seed.exactCount.coerceAtLeast(1).toString()) }
    var stopsOnDate by remember(seed) { mutableStateOf(seed.stopsOnDate) }

    var showStartDatePicker by remember { mutableStateOf(false) }
    var showStartTimePicker by remember { mutableStateOf(false) }
    var showStopsOnDatePicker by remember { mutableStateOf(false) }

    val locale = LocalLocale.current.platformLocale
    val zoneId = ZoneId.systemDefault()
    val dateFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    }
    val timeFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)
    }
    val dateTimeFormatter = remember(locale, zoneId) {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withLocale(locale)
            .withZone(zoneId)
    }

    val parsedInterval = intervalText.trim().toIntOrNull()
    val intervalError = frequency in setOf(
        ScheduledFrequency.DAILY,
        ScheduledFrequency.WEEKLY,
        ScheduledFrequency.MONTHLY,
    ) && (parsedInterval == null || parsedInterval < 1)

    val weeklyDaysError = frequency == ScheduledFrequency.WEEKLY && weeklyDays.isEmpty()

    val parsedMonthlyDay = monthlyDayText.trim().toIntOrNull()
    val monthlyDayError = frequency == ScheduledFrequency.MONTHLY &&
        monthlyPattern == ScheduledMonthlyPattern.EVERY_NTH_DAY &&
        (parsedMonthlyDay == null || parsedMonthlyDay !in 1..31)

    val geekyError = frequency == ScheduledFrequency.GEEKY &&
        !ScheduledRecurrence.isValidGeekyRRule(geekyRRuleText)

    val parsedExactCount = exactCountText.trim().toIntOrNull()
    val exactCountError = frequency.isRecurring &&
        frequency != ScheduledFrequency.GEEKY &&
        until == ScheduledUntil.EXACTLY_TIMES &&
        (parsedExactCount == null || parsedExactCount < 1)

    val stopsOnDateError = frequency.isRecurring &&
        frequency != ScheduledFrequency.GEEKY &&
        until == ScheduledUntil.STOPS_ON_DATE &&
        stopsOnDate < startDate

    val isValid = !intervalError &&
        !weeklyDaysError &&
        !monthlyDayError &&
        !geekyError &&
        !exactCountError &&
        !stopsOnDateError

    val candidateRecurrence = ScheduledRecurrence(
        frequency = frequency,
        startDate = startDate,
        startTime = startTime,
        interval = parsedInterval?.coerceAtLeast(1) ?: 1,
        weeklyDays = weeklyDays,
        monthlyPattern = monthlyPattern,
        monthlyDayOfMonth = parsedMonthlyDay?.coerceIn(1, 31) ?: startDate.day,
        specificDayPrefix = specificPrefix,
        specificDayPostfix = specificPostfix,
        geekyRRule = geekyRRuleText.trim(),
        until = until,
        exactCount = parsedExactCount?.coerceAtLeast(1) ?: ScheduledRecurrence.DEFAULT_EXACT_COUNT,
        stopsOnDate = stopsOnDate,
    )

    val upcomingPreview = remember(candidateRecurrence, isValid, previewNow, zoneId) {
        if (isValid && candidateRecurrence.isRecurring) {
            candidateRecurrence.generateOccurrences(
                afterInclusive = previewNow,
                maxCount = 5,
                timeZone = zoneId.toKotlinTimeZone(),
            )
        } else {
            emptyList()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        // Sheet header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 8.dp, top = 4.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.scheduled_recur_sheet_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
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
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Frequency selection
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.scheduled_recur_freq_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ScheduledFrequency.entries.forEach { option ->
                        FilterChip(
                            selected = frequency == option,
                            onClick = { frequency = option },
                            label = { Text(stringResource(option.labelRes())) },
                        )
                    }
                }
            }

            if (frequency.isRecurring) {
                // Frequency-specific options
                when (frequency) {
                    ScheduledFrequency.DAILY -> {
                        OutlinedTextField(
                            value = intervalText,
                            onValueChange = { intervalText = it.filter(Char::isDigit).take(4) },
                            label = { Text(stringResource(R.string.scheduled_recur_every_days_label)) },
                            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
                            singleLine = true,
                            isError = intervalError,
                            supportingText = if (intervalError) {
                                { Text(stringResource(R.string.scheduled_recur_interval_error)) }
                            } else {
                                null
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Done,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    ScheduledFrequency.WEEKLY -> {
                        OutlinedTextField(
                            value = intervalText,
                            onValueChange = { intervalText = it.filter(Char::isDigit).take(4) },
                            label = { Text(stringResource(R.string.scheduled_recur_every_weeks_label)) },
                            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
                            singleLine = true,
                            isError = intervalError,
                            supportingText = if (intervalError) {
                                { Text(stringResource(R.string.scheduled_recur_interval_error)) }
                            } else {
                                null
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Done,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = stringResource(R.string.scheduled_recur_weekdays_label),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (weeklyDaysError) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                ScheduledDayOfWeek.entries.forEach { day ->
                                    val selected = day in weeklyDays
                                    FilterChip(
                                        selected = selected,
                                        onClick = {
                                            weeklyDays = if (selected) weeklyDays - day else weeklyDays + day
                                        },
                                        label = { Text(stringResource(day.shortLabelRes())) },
                                    )
                                }
                            }
                            if (weeklyDaysError) {
                                Text(
                                    text = stringResource(R.string.scheduled_recur_weekdays_error),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                    ScheduledFrequency.MONTHLY -> {
                        OutlinedTextField(
                            value = intervalText,
                            onValueChange = { intervalText = it.filter(Char::isDigit).take(4) },
                            label = { Text(stringResource(R.string.scheduled_recur_every_months_label)) },
                            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
                            singleLine = true,
                            isError = intervalError,
                            supportingText = if (intervalError) {
                                { Text(stringResource(R.string.scheduled_recur_interval_error)) }
                            } else {
                                null
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Done,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = stringResource(R.string.scheduled_recur_monthly_pattern_label),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                SegmentedButton(
                                    selected = monthlyPattern == ScheduledMonthlyPattern.EVERY_NTH_DAY,
                                    onClick = { monthlyPattern = ScheduledMonthlyPattern.EVERY_NTH_DAY },
                                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                                ) {
                                    Text(stringResource(R.string.scheduled_recur_monthly_nth_day))
                                }
                                SegmentedButton(
                                    selected = monthlyPattern == ScheduledMonthlyPattern.SPECIFIC_DAY,
                                    onClick = { monthlyPattern = ScheduledMonthlyPattern.SPECIFIC_DAY },
                                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                                ) {
                                    Text(stringResource(R.string.scheduled_recur_monthly_specific_day))
                                }
                            }
                        }

                        when (monthlyPattern) {
                            ScheduledMonthlyPattern.EVERY_NTH_DAY -> {
                                OutlinedTextField(
                                    value = monthlyDayText,
                                    onValueChange = { monthlyDayText = it.filter(Char::isDigit).take(2) },
                                    label = { Text(stringResource(R.string.scheduled_recur_day_of_month_label)) },
                                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
                                    singleLine = true,
                                    isError = monthlyDayError,
                                    supportingText = if (monthlyDayError) {
                                        { Text(stringResource(R.string.scheduled_recur_day_of_month_error)) }
                                    } else {
                                        null
                                    },
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Number,
                                        imeAction = ImeAction.Done,
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            ScheduledMonthlyPattern.SPECIFIC_DAY -> {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = stringResource(R.string.scheduled_recur_specific_ordinal_label),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        SpecificDayPrefix.entries.forEach { prefix ->
                                            FilterChip(
                                                selected = specificPrefix == prefix,
                                                onClick = { specificPrefix = prefix },
                                                label = { Text(stringResource(prefix.labelRes())) },
                                            )
                                        }
                                    }
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = stringResource(R.string.scheduled_recur_specific_day_label),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        SpecificDayPostfix.entries.forEach { postfix ->
                                            FilterChip(
                                                selected = specificPostfix == postfix,
                                                onClick = { specificPostfix = postfix },
                                                label = { Text(stringResource(postfix.labelRes())) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    ScheduledFrequency.GEEKY -> {
                        OutlinedTextField(
                            value = geekyRRuleText,
                            onValueChange = { geekyRRuleText = it },
                            label = { Text(stringResource(R.string.scheduled_recur_rrule_label)) },
                            minLines = 2,
                            maxLines = 4,
                            isError = geekyError,
                            supportingText = {
                                Text(
                                    text = stringResource(
                                        if (geekyError) {
                                            R.string.scheduled_recur_rrule_error
                                        } else {
                                            R.string.scheduled_recur_rrule_helper
                                        },
                                    ),
                                )
                            },
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Characters,
                                imeAction = ImeAction.Done,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    ScheduledFrequency.NO_RECUR -> Unit
                }

                // Start date and start time
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    EntitySelectorField(
                        label = stringResource(R.string.scheduled_recur_starts_date_label),
                        value = formatLocalDate(startDate, dateFormatter),
                        leadingIcon = Icons.Default.CalendarToday,
                        onClick = { showStartDatePicker = true },
                        modifier = Modifier.weight(1f),
                    )
                    EntitySelectorField(
                        label = stringResource(R.string.scheduled_recur_starts_time_label),
                        value = timeFormatter.format(JavaLocalTime.of(startTime.hour, startTime.minute)),
                        leadingIcon = Icons.Default.Schedule,
                        onClick = { showStartTimePicker = true },
                        modifier = Modifier.weight(1f),
                    )
                }

                // End condition (for non-GEEKY frequencies)
                if (frequency != ScheduledFrequency.GEEKY) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(R.string.scheduled_recur_ends_label),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            ScheduledUntil.entries.forEachIndexed { index, option ->
                                SegmentedButton(
                                    selected = until == option,
                                    onClick = { until = option },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = index,
                                        count = ScheduledUntil.entries.size,
                                    ),
                                ) {
                                    Text(stringResource(option.labelRes()))
                                }
                            }
                        }
                    }

                    when (until) {
                        ScheduledUntil.INDEFINITELY -> Unit
                        ScheduledUntil.EXACTLY_TIMES -> {
                            OutlinedTextField(
                                value = exactCountText,
                                onValueChange = { exactCountText = it.filter(Char::isDigit).take(4) },
                                label = { Text(stringResource(R.string.scheduled_recur_times_label)) },
                                textStyle = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
                                singleLine = true,
                                isError = exactCountError,
                                supportingText = if (exactCountError) {
                                    { Text(stringResource(R.string.scheduled_recur_times_error)) }
                                } else {
                                    null
                                },
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Number,
                                    imeAction = ImeAction.Done,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        ScheduledUntil.STOPS_ON_DATE -> {
                            EntitySelectorField(
                                label = stringResource(R.string.scheduled_recur_stops_on_label),
                                value = formatLocalDate(stopsOnDate, dateFormatter),
                                leadingIcon = Icons.Default.CalendarToday,
                                isError = stopsOnDateError,
                                errorText = if (stopsOnDateError) {
                                    stringResource(R.string.scheduled_recur_stops_on_error)
                                } else {
                                    null
                                },
                                onClick = { showStopsOnDatePicker = true },
                            )
                        }
                    }
                }

                // Live upcoming occurrences preview
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.scheduled_recur_preview_title),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (upcomingPreview.isEmpty()) {
                            Text(
                                text = stringResource(R.string.scheduled_recur_preview_empty),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            upcomingPreview.forEach { inst ->
                                Text(
                                    text = dateTimeFormatter.format(JavaInstant.ofEpochMilli(inst.toEpochMilliseconds())),
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
        }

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
                    val result = if (frequency == ScheduledFrequency.NO_RECUR) null else candidateRecurrence
                    onConfirm(result)
                },
                enabled = isValid,
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.scheduled_recur_apply))
            }
        }
    }

    if (showStartDatePicker) {
        LocalDatePickerDialog(
            initialDate = startDate,
            onDateSelected = { selected ->
                startDate = selected
                if (stopsOnDate < selected) {
                    stopsOnDate = selected
                }
                showStartDatePicker = false
            },
            onDismiss = { showStartDatePicker = false },
        )
    }

    if (showStopsOnDatePicker) {
        LocalDatePickerDialog(
            initialDate = stopsOnDate,
            onDateSelected = { selected ->
                stopsOnDate = selected
                showStopsOnDatePicker = false
            },
            onDismiss = { showStopsOnDatePicker = false },
        )
    }

    if (showStartTimePicker) {
        val timePickerState = rememberTimePickerState(
            initialHour = startTime.hour,
            initialMinute = startTime.minute,
        )
        AlertDialog(
            onDismissRequest = { showStartTimePicker = false },
            title = { Text(stringResource(R.string.scheduled_recur_starts_time_label)) },
            text = { TimePicker(state = timePickerState) },
            confirmButton = {
                TextButton(
                    onClick = {
                        startTime = LocalTime(hour = timePickerState.hour, minute = timePickerState.minute)
                        showStartTimePicker = false
                    },
                ) {
                    Text(stringResource(R.string.action_ok))
                }
            },
            dismissButton = {
                TextButton(onClick = { showStartTimePicker = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

private fun ScheduledFrequency.labelRes(): Int = when (this) {
    ScheduledFrequency.NO_RECUR -> R.string.scheduled_recur_freq_none
    ScheduledFrequency.DAILY -> R.string.scheduled_recur_freq_daily
    ScheduledFrequency.WEEKLY -> R.string.scheduled_recur_freq_weekly
    ScheduledFrequency.MONTHLY -> R.string.scheduled_recur_freq_monthly
    ScheduledFrequency.GEEKY -> R.string.scheduled_recur_freq_custom
}

private fun ScheduledUntil.labelRes(): Int = when (this) {
    ScheduledUntil.INDEFINITELY -> R.string.scheduled_recur_until_never
    ScheduledUntil.EXACTLY_TIMES -> R.string.scheduled_recur_until_times
    ScheduledUntil.STOPS_ON_DATE -> R.string.scheduled_recur_until_date
}

private val PreviewAnchorInstant = Instant.fromEpochMilliseconds(1_795_510_800_000L) // 2026-11-24 09:00 UTC

@Preview(showBackground = true)
@Composable
private fun ScheduledRecurrenceSheetPreview() {
    FintozziTheme {
        Surface {
            ScheduledRecurrenceSheetContent(
                initialRecurrence = ScheduledRecurrence(
                    frequency = ScheduledFrequency.MONTHLY,
                    startDate = LocalDate(2026, 12, 1),
                    startTime = LocalTime(9, 0),
                    interval = 1,
                    monthlyPattern = ScheduledMonthlyPattern.EVERY_NTH_DAY,
                    monthlyDayOfMonth = 1,
                    until = ScheduledUntil.INDEFINITELY,
                ),
                anchorDatetime = PreviewAnchorInstant,
                previewNow = PreviewAnchorInstant,
                onConfirm = {},
                onDismiss = {},
            )
        }
    }
}
