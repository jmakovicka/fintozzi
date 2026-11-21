package dev.jmakovicka.fintozzi.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation3.runtime.NavKey
import dev.jmakovicka.fintozzi.R

/**
 * Marker for [NavKey] destinations that keep the top-level navigation suite (bottom bar / rail)
 * visible. Only [TopNavKey] destinations highlight a selected tab; other implementations show the
 * navigation suite with no tab selected.
 */
interface NavigationSuiteNavKey : NavKey

interface TopNavKey : NavigationSuiteNavKey {
    val destination: AppDestination
}

enum class AppDestination(
    @StringRes val labelRes: Int,
    val icon: ImageVector,
) {
    ACCOUNTS(R.string.nav_accounts, Icons.Default.AccountBalanceWallet),
    BLOTTER(R.string.nav_blotter, Icons.Default.Receipt),
    BUDGETS(R.string.nav_budgets, Icons.Default.PieChart),
    REPORTS(R.string.nav_reports, Icons.Default.BarChart),
    MENU(R.string.nav_menu, Icons.Default.Menu),
}
