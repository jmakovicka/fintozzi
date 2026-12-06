package dev.jmakovicka.fintozzi

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import com.android.tools.screenshot.PreviewTest
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterCriteria
import dev.jmakovicka.fintozzi.ui.account.api.AccountNavKey
import dev.jmakovicka.fintozzi.ui.account.impl.AccountScreenContent
import dev.jmakovicka.fintozzi.ui.account.impl.previewAccountsState
import dev.jmakovicka.fintozzi.ui.blotter.api.BlotterNavKey
import dev.jmakovicka.fintozzi.ui.blotter.impl.BlotterFilterOptions
import dev.jmakovicka.fintozzi.ui.blotter.impl.BlotterScreenContent
import dev.jmakovicka.fintozzi.ui.blotter.impl.TransactionEditRegularPreviewBody
import dev.jmakovicka.fintozzi.ui.blotter.impl.previewBlotterItems
import dev.jmakovicka.fintozzi.ui.blotter.impl.previewBlotterTotal
import dev.jmakovicka.fintozzi.ui.blotter.impl.previewNow
import dev.jmakovicka.fintozzi.ui.budgets.api.BudgetsNavKey
import dev.jmakovicka.fintozzi.ui.budgets.impl.BudgetsScreenContent
import dev.jmakovicka.fintozzi.ui.budgets.impl.previewBudgetsState
import dev.jmakovicka.fintozzi.ui.menu.api.MenuNavKey
import dev.jmakovicka.fintozzi.ui.navigation.Navigator
import dev.jmakovicka.fintozzi.ui.navigation.TopNavKey
import dev.jmakovicka.fintozzi.ui.navigation.rememberNavigationState
import dev.jmakovicka.fintozzi.ui.reports.api.ReportsNavKey
import dev.jmakovicka.fintozzi.ui.reports.impl.BarReportScreenContent
import dev.jmakovicka.fintozzi.ui.reports.impl.TotalsReportScreenContent
import dev.jmakovicka.fintozzi.ui.reports.impl.previewBarReportState
import dev.jmakovicka.fintozzi.ui.reports.impl.previewTotalsReportState
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme

@Preview(
    name = "Phone Light",
    device = "spec:width=1080px,height=2400px,dpi=440",
    showSystemUi = true,
)
@Preview(
    name = "Phone Dark",
    device = "spec:width=1080px,height=2400px,dpi=440",
    showSystemUi = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Preview(
    name = "Tablet Light",
    device = Devices.TABLET,
    showSystemUi = true,
)
@Preview(
    name = "Tablet 7in Dark",
    device = "spec:width=1920px,height=1080px,dpi=280",
    showSystemUi = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Preview(
    name = "Tablet 10in Dark",
    device = "spec:width=2560px,height=1440px,dpi=320",
    showSystemUi = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
annotation class PlayStorePreviewDevices

@Composable
private fun PlayStoreAppShell(startRoute: TopNavKey) {
    FintozziTheme(dynamicColor = false) {
        val navigationState = rememberNavigationState(
            startRoute = startRoute,
            topLevelRoutes = TOP_LEVEL_ROUTES,
        )
        val navigator = remember(navigationState) { Navigator(navigationState) }
        val previewEntryProvider: (NavKey) -> NavEntry<NavKey> = remember {
            entryProvider {
                entry<AccountNavKey> {
                    AccountScreenContent(
                        uiState = previewAccountsState,
                        onAccountClick = { _, _ -> },
                        onCreateAccountClick = {},
                        onEditAccountClick = {},
                        onNewTransactionClick = {},
                        onNewTransferClick = {},
                        onTotalClick = {},
                    )
                }
                entry<BlotterNavKey> {
                    BlotterScreenContent(
                        itemCount = { previewBlotterItems.size },
                        itemKey = { previewBlotterItems[it].id.value },
                        itemAt = { previewBlotterItems[it] },
                        isInitialLoading = false,
                        total = previewBlotterTotal,
                        filter = BlotterFilterCriteria.EMPTY,
                        filterOptions = BlotterFilterOptions(),
                        now = previewNow,
                        onTransactionClick = {},
                        onSearchClick = {},
                        onFilterClick = {},
                        onEditFilterPage = {},
                        onUpdateFilter = {},
                        onClearFilters = {},
                        onTotalClick = {},
                        onNewTransactionClick = {},
                        onNewTransferClick = {},
                        onNewFromTemplateClick = {},
                    )
                }
                entry<BudgetsNavKey> {
                    BudgetsScreenContent(
                        uiState = previewBudgetsState,
                        onBudgetClick = { _, _ -> },
                        onCreateBudgetClick = {},
                        onEditBudgetClick = {},
                        onTotalClick = {},
                        onSelectPeriod = {},
                        onSelectSortOrder = {},
                        onDeleteOneEntry = {},
                        onDeleteAllEntries = {},
                    )
                }
                entry<ReportsNavKey> {
                    Box(modifier = Modifier.fillMaxSize())
                }
                entry<MenuNavKey> {
                    Box(modifier = Modifier.fillMaxSize())
                }
            }
        }
        FintozziApp(entryProvider = previewEntryProvider, navigator = navigator)
    }
}

@Composable
private fun PlayStoreDetailShell(content: @Composable (Modifier) -> Unit) {
    FintozziTheme(dynamicColor = false) {
        Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
            content(
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding),
            )
        }
    }
}

@PreviewTest
@PlayStorePreviewDevices
@Composable
fun AccountsPlayStoreScreenshot() {
    PlayStoreAppShell(startRoute = AccountNavKey)
}

@PreviewTest
@PlayStorePreviewDevices
@Composable
fun BlotterPlayStoreScreenshot() {
    PlayStoreAppShell(startRoute = BlotterNavKey)
}

@PreviewTest
@PlayStorePreviewDevices
@Composable
fun BudgetsPlayStoreScreenshot() {
    PlayStoreAppShell(startRoute = BudgetsNavKey)
}

@PreviewTest
@PlayStorePreviewDevices
@Composable
fun NetWorthReportPlayStoreScreenshot() {
    PlayStoreDetailShell { modifier ->
        TotalsReportScreenContent(
            uiState = previewTotalsReportState,
            onNavigateBack = {},
            onSelectRange = {},
            onSelectTotalNetWorth = {},
            onSelectAccount = {},
            modifier = modifier,
        )
    }
}

@PreviewTest
@PlayStorePreviewDevices
@Composable
fun CategoryReportPlayStoreScreenshot() {
    PlayStoreDetailShell { modifier ->
        BarReportScreenContent(
            uiState = previewBarReportState,
            filterOptions = BlotterFilterOptions(),
            onNavigateBack = {},
            onSelectMode = {},
            onOpenFilter = {},
            onEditFilterPage = {},
            onUpdateFilter = {},
            onClearFilters = {},
            onItemClick = { _, _ -> },
            modifier = modifier,
        )
    }
}

@PreviewTest
@PlayStorePreviewDevices
@Composable
fun TransactionEditPlayStoreScreenshot() {
    PlayStoreDetailShell { modifier ->
        TransactionEditRegularPreviewBody(modifier = modifier)
    }
}
