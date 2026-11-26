package dev.jmakovicka.fintozzi.ui.reports.impl

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.reports.BarReportKind
import dev.jmakovicka.fintozzi.data.setup.SetupBootstrapSnapshot
import dev.jmakovicka.fintozzi.data.setup.SetupRequirement
import dev.jmakovicka.fintozzi.ui.common.NavigationMenuRow
import dev.jmakovicka.fintozzi.ui.common.SetupBootstrapGuide
import dev.jmakovicka.fintozzi.ui.common.SetupBootstrapViewModel
import dev.jmakovicka.fintozzi.ui.common.rememberSetupRestoreLauncher
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme

private sealed interface ReportHubDestination {
    data object Totals : ReportHubDestination
    data class BarReport(val kind: BarReportKind) : ReportHubDestination
}

private data class ReportHubEntry(
    val key: String,
    val destination: ReportHubDestination,
    @StringRes val titleRes: Int,
    @StringRes val descriptionRes: Int,
    val icon: ImageVector,
)

private val REPORT_HUB_ENTRIES = listOf(
    ReportHubEntry(
        key = "totals",
        destination = ReportHubDestination.Totals,
        titleRes = R.string.report_totals_title,
        descriptionRes = R.string.report_totals_description,
        icon = Icons.AutoMirrored.Filled.ShowChart,
    ),
    ReportHubEntry(
        key = BarReportKind.BY_PERIOD.name,
        destination = ReportHubDestination.BarReport(BarReportKind.BY_PERIOD),
        titleRes = R.string.report_by_period_title,
        descriptionRes = R.string.report_by_period_description,
        icon = Icons.Default.CalendarMonth,
    ),
    ReportHubEntry(
        key = BarReportKind.BY_CATEGORY.name,
        destination = ReportHubDestination.BarReport(BarReportKind.BY_CATEGORY),
        titleRes = R.string.report_by_category_title,
        descriptionRes = R.string.report_by_category_description,
        icon = Icons.Default.Category,
    ),
    ReportHubEntry(
        key = BarReportKind.BY_PAYEE.name,
        destination = ReportHubDestination.BarReport(BarReportKind.BY_PAYEE),
        titleRes = R.string.report_by_payee_title,
        descriptionRes = R.string.report_by_payee_description,
        icon = Icons.Default.Person,
    ),
    ReportHubEntry(
        key = BarReportKind.BY_PROJECT.name,
        destination = ReportHubDestination.BarReport(BarReportKind.BY_PROJECT),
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
    BarReportKind.BY_PROJECT -> R.string.report_by_project_title
}

@Composable
internal fun ReportsScreen(
    onOpenTotalsReport: () -> Unit,
    onOpenReport: (BarReportKind) -> Unit,
    onSetupCurrencies: () -> Unit,
    onSetupAccounts: () -> Unit,
    onCreateTransaction: () -> Unit,
    modifier: Modifier = Modifier,
    setupViewModel: SetupBootstrapViewModel = hiltViewModel(),
) {
    val setupUiState by setupViewModel.uiState.collectAsStateWithLifecycle()
    val onRestoreBackup = rememberSetupRestoreLauncher(setupViewModel)

    ReportsScreenContent(
        onOpenTotalsReport = onOpenTotalsReport,
        onOpenReport = onOpenReport,
        setupSnapshot = setupUiState.snapshot,
        isSetupLoading = setupUiState.isLoading,
        onSetupCurrencies = onSetupCurrencies,
        onSetupAccounts = onSetupAccounts,
        onCreateTransaction = onCreateTransaction,
        onRestoreBackup = onRestoreBackup,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReportsScreenContent(
    onOpenTotalsReport: () -> Unit,
    onOpenReport: (BarReportKind) -> Unit,
    modifier: Modifier = Modifier,
    setupSnapshot: SetupBootstrapSnapshot = SetupBootstrapSnapshot.ALL_READY,
    isSetupLoading: Boolean = false,
    onSetupCurrencies: () -> Unit = {},
    onSetupAccounts: () -> Unit = {},
    onCreateTransaction: () -> Unit = {},
    onRestoreBackup: () -> Unit = {},
) {
    val needsSetup = !isSetupLoading &&
        !setupSnapshot.isSatisfied(SetupRequirement.TRANSACTIONS)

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

        when {
            needsSetup -> {
                SetupBootstrapGuide(
                    requirement = SetupRequirement.TRANSACTIONS,
                    snapshot = setupSnapshot,
                    onSetupCurrencies = onSetupCurrencies,
                    onRestoreBackup = onRestoreBackup,
                    onSetupAccounts = onSetupAccounts,
                    onCreateTransaction = onCreateTransaction,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize(),
                )
            }
            !isSetupLoading -> {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    itemsIndexed(
                        items = REPORT_HUB_ENTRIES,
                        key = { _, entry -> entry.key },
                    ) { index, entry ->
                        NavigationMenuRow(
                            title = stringResource(entry.titleRes),
                            description = stringResource(entry.descriptionRes),
                            icon = entry.icon,
                            onClick = {
                                when (val dest = entry.destination) {
                                    ReportHubDestination.Totals -> onOpenTotalsReport()
                                    is ReportHubDestination.BarReport -> onOpenReport(dest.kind)
                                }
                            },
                            showDivider = index < REPORT_HUB_ENTRIES.lastIndex,
                        )
                    }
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
            ReportsScreenContent(
                onOpenTotalsReport = {},
                onOpenReport = {},
            )
        }
    }
}
