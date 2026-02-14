package dev.jmakovicka.fintozzi.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.AccountBox
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation3.runtime.NavKey

open class TopNavKey(val destination: AppDestination) : NavKey {
    companion object {
        enum class AppDestination(
            val label: String,
            val icon: ImageVector,
        ) {
            ACCOUNTS("Accounts", Icons.Default.AccountBox),
            BLOTTER("Blotter", Icons.AutoMirrored.Filled.List),
            BUDGETS("Budgets", Icons.Default.ShoppingCart),
            REPORTS("Reports", Icons.Default.Info),
            MENU("Menu", Icons.Default.Menu),
        }
    }
}


