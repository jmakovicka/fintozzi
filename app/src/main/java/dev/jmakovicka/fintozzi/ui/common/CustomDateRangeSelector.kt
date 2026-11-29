package dev.jmakovicka.fintozzi.ui.common

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.blotter.BlotterPeriod
import dev.jmakovicka.fintozzi.data.blotter.PeriodPreset
import kotlinx.datetime.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Standard non-custom [PeriodPreset] choices shared by period picker sheets.
 */
val STANDARD_PERIOD_PRESETS: List<PeriodPreset> = listOf(
    PeriodPreset.TODAY,
    PeriodPreset.YESTERDAY,
    PeriodPreset.THIS_WEEK,
    PeriodPreset.THIS_MONTH,
    PeriodPreset.THIS_YEAR,
    PeriodPreset.THIS_FISCAL_YEAR,
    PeriodPreset.LAST_WEEK,
    PeriodPreset.LAST_MONTH,
    PeriodPreset.LAST_YEAR,
    PeriodPreset.LAST_FISCAL_YEAR,
    PeriodPreset.THIS_AND_LAST_WEEK,
    PeriodPreset.THIS_AND_LAST_MONTH,
    PeriodPreset.THIS_AND_LAST_YEAR,
    PeriodPreset.THIS_AND_LAST_FISCAL_YEAR,
)

/**
 * Builds a [BlotterPeriod.Custom] with endpoints ordered so `startDate <= endDate`.
 */
fun orderedCustomPeriod(start: LocalDate, end: LocalDate): BlotterPeriod.Custom =
    if (start <= end) {
        BlotterPeriod.Custom(startDate = start, endDate = end)
    } else {
        BlotterPeriod.Custom(startDate = end, endDate = start)
    }

/**
 * Side-by-side "From" / "To" date buttons backed by [LocalDatePickerDialog]s that automatically
 * keep the selected range non-inverted (`startDate <= endDate`).
 */
@Composable
fun CustomDateRangeSelector(
    startDate: LocalDate,
    endDate: LocalDate,
    dateFormatter: DateTimeFormatter,
    onStartDateChange: (LocalDate) -> Unit,
    onEndDateChange: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    @StringRes dismissLabelRes: Int = R.string.action_cancel,
) {
    var pickingStartDate by remember { mutableStateOf(false) }
    var pickingEndDate by remember { mutableStateOf(false) }

    Row(
        modifier = modifier.fillMaxWidth(),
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
                    text = formatLocalDate(startDate, dateFormatter),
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
                    text = formatLocalDate(endDate, dateFormatter),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    if (pickingStartDate) {
        LocalDatePickerDialog(
            initialDate = startDate,
            onDateSelected = { picked ->
                onStartDateChange(picked)
                if (endDate < picked) onEndDateChange(picked)
                pickingStartDate = false
            },
            onDismiss = { pickingStartDate = false },
            dismissLabelRes = dismissLabelRes,
        )
    }

    if (pickingEndDate) {
        LocalDatePickerDialog(
            initialDate = endDate,
            onDateSelected = { picked ->
                onEndDateChange(picked)
                if (startDate > picked) onStartDateChange(picked)
                pickingEndDate = false
            },
            onDismiss = { pickingEndDate = false },
            dismissLabelRes = dismissLabelRes,
        )
    }
}
