package dev.jmakovicka.fintozzi.ui.reports.impl

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.reports.BarReportKind
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme

internal data class ReportHubEntry(
    val kind: BarReportKind,
    @StringRes val titleRes: Int,
    @StringRes val descriptionRes: Int,
    val icon: ImageVector,
)

private val REPORT_HUB_ENTRIES = listOf(
    ReportHubEntry(
        kind = BarReportKind.BY_PERIOD,
        titleRes = R.string.report_by_period_title,
        descriptionRes = R.string.report_by_period_description,
        icon = Icons.Default.CalendarMonth,
    ),
    ReportHubEntry(
        kind = BarReportKind.BY_CATEGORY,
        titleRes = R.string.report_by_category_title,
        descriptionRes = R.string.report_by_category_description,
        icon = Icons.Default.Category,
    ),
    ReportHubEntry(
        kind = BarReportKind.BY_PAYEE,
        titleRes = R.string.report_by_payee_title,
        descriptionRes = R.string.report_by_payee_description,
        icon = Icons.Default.Person,
    ),
    ReportHubEntry(
        kind = BarReportKind.BY_LOCATION,
        titleRes = R.string.report_by_location_title,
        descriptionRes = R.string.report_by_location_description,
        icon = Icons.Default.LocationOn,
    ),
    ReportHubEntry(
        kind = BarReportKind.BY_PROJECT,
        titleRes = R.string.report_by_project_title,
        descriptionRes = R.string.report_by_project_description,
        icon = Icons.Default.Folder,
    ),
)

@StringRes
internal fun BarReportKind.titleRes(): Int = when (this) {
    BarReportKind.BY_PERIOD -> R.string.report_by_period_title
    BarReportKind.BY_CATEGORY -> R.string.report_by_category_title
    BarReportKind.BY_PAYEE -> R.string.report_by_payee_title
    BarReportKind.BY_LOCATION -> R.string.report_by_location_title
    BarReportKind.BY_PROJECT -> R.string.report_by_project_title
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReportsScreen(
    onOpenReport: (BarReportKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    text = stringResource(R.string.reports_title),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            windowInsets = WindowInsets(0),
        )

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            itemsIndexed(
                items = REPORT_HUB_ENTRIES,
                key = { _, entry -> entry.kind.name },
            ) { index, entry ->
                ListItem(
                    onClick = { onOpenReport(entry.kind) },
                    leadingContent = {
                        Icon(
                            imageVector = entry.icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    },
                    supportingContent = {
                        Text(text = stringResource(entry.descriptionRes))
                    },
                    trailingContent = {
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                ) {
                    Text(text = stringResource(entry.titleRes))
                }
                if (index < REPORT_HUB_ENTRIES.lastIndex) {
                    HorizontalDivider(
                        thickness = Dp.Hairline,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ReportsScreenPreview() {
    FintozziTheme {
        Surface {
            ReportsScreen(onOpenReport = {})
        }
    }
}
