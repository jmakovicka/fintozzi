package dev.jmakovicka.fintozzi.ui.budgets.api

import dev.jmakovicka.fintozzi.ui.navigation.AppDestination
import dev.jmakovicka.fintozzi.ui.navigation.TopNavKey
import kotlinx.serialization.Serializable

@Serializable
data object BudgetsNavKey : TopNavKey {
    override val destination: AppDestination = AppDestination.BUDGETS
}
