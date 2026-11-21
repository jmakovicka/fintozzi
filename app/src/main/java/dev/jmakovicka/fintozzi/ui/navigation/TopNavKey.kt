package dev.jmakovicka.fintozzi.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.AccountBox
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation3.runtime.NavKey
import dev.jmakovicka.fintozzi.R

interface TopNavKey : NavKey {
    val destination: AppDestination
}

enum class AppDestination(
    @StringRes val labelRes: Int,
    val icon: ImageVector,
) {
    ACCOUNTS(R.string.nav_accounts, Icons.Default.AccountBox),
    BLOTTER(R.string.nav_blotter, Icons.AutoMirrored.Filled.List),
    BUDGETS(R.string.nav_budgets, Icons.Default.ShoppingCart),
    REPORTS(R.string.nav_reports, Icons.Default.Info),
    MENU(R.string.nav_menu, Icons.Default.Menu),
}
