package dev.jmakovicka.fintozzi.ui.planner.impl

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.planner.PlannerPeriod
import dev.jmakovicka.fintozzi.data.planner.PlannerPeriodPreset
import dev.jmakovicka.fintozzi.ui.common.ExpandedModalBottomSheet
import dev.jmakovicka.fintozzi.ui.common.PeriodSelector
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.time.Clock

private val PLANNER_PERIOD_PRESETS: List<PlannerPeriodPreset> =
    PlannerPeriodPreset.entries.filter { it != PlannerPeriodPreset.CUSTOM }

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
    val initialRange = remember(currentPeriod, today, firstDayOfWeek) {
        currentPeriod.toDateRange(today, firstDayOfWeek = firstDayOfWeek)
    }
    val locale = LocalLocale.current.platformLocale
    val resources = LocalResources.current
    val dateFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    }
    val currentRangeLabel = remember(initialRange, dateFormatter, resources) {
        formatPlannerDateRange(initialRange, dateFormatter, resources)
    }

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
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.planner_period_sheet_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = currentRangeLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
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
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            PeriodSelector(
                presets = PLANNER_PERIOD_PRESETS,
                selectedPreset = (currentPeriod as? PlannerPeriod.Preset)?.preset,
                isCustomSelected = currentPeriod is PlannerPeriod.Custom,
                presetLabel = { stringResource(it.labelRes()) },
                onSelectPreset = { preset -> onApply(PlannerPeriod.Preset(preset)) },
                initialCustomStart = initialRange.start,
                initialCustomEnd = initialRange.endInclusive,
                dateFormatter = dateFormatter,
                onApplyCustomRange = { start, end ->
                    onApply(PlannerPeriod.Custom(startDate = start, endDate = end))
                },
            )
        }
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
