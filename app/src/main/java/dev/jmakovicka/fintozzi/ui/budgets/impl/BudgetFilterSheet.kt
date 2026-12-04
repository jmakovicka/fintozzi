package dev.jmakovicka.fintozzi.ui.budgets.impl

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
import dev.jmakovicka.fintozzi.ui.common.BlotterPeriodSelector
import dev.jmakovicka.fintozzi.ui.common.ExpandedModalBottomSheet
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val BUDGET_PERIOD_PRESETS: List<PeriodPreset> = listOf(
    PeriodPreset.THIS_MONTH,
    PeriodPreset.LAST_MONTH,
    PeriodPreset.THIS_AND_LAST_MONTH,
    PeriodPreset.THIS_WEEK,
    PeriodPreset.LAST_WEEK,
    PeriodPreset.THIS_AND_LAST_WEEK,
    PeriodPreset.THIS_YEAR,
    PeriodPreset.LAST_YEAR,
    PeriodPreset.THIS_AND_LAST_YEAR,
    PeriodPreset.THIS_FISCAL_YEAR,
    PeriodPreset.LAST_FISCAL_YEAR,
    PeriodPreset.THIS_AND_LAST_FISCAL_YEAR,
    PeriodPreset.TODAY,
    PeriodPreset.YESTERDAY,
)

@Composable
internal fun BudgetFilterBottomSheet(
    currentPeriod: BlotterPeriod?,
    currentSortOrder: BudgetSortOrder,
    onSelectPeriod: (BlotterPeriod?) -> Unit,
    onSelectSortOrder: (BudgetSortOrder) -> Unit,
    onDismiss: () -> Unit,
) {
    ExpandedModalBottomSheet(onDismissRequest = onDismiss) {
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

            BlotterPeriodSelector(
                selectedPeriod = currentPeriod,
                dateFormatter = dateFormatter,
                onSelectPeriod = onSelectPeriod,
                presets = BUDGET_PERIOD_PRESETS,
                allOptionLabel = stringResource(R.string.budget_all_periods),
            )
        }
    }
}

internal fun BudgetSortOrder.labelRes(): Int = when (this) {
    BudgetSortOrder.DATE -> R.string.budget_sort_date
    BudgetSortOrder.NAME -> R.string.budget_sort_name
    BudgetSortOrder.AMOUNT -> R.string.budget_sort_amount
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
