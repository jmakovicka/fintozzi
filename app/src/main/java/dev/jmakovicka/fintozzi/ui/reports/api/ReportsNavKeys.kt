package dev.jmakovicka.fintozzi.ui.reports.api

import dev.jmakovicka.fintozzi.ui.navigation.AppDestination
import dev.jmakovicka.fintozzi.ui.navigation.TopNavKey
import kotlinx.serialization.Serializable

@Serializable
data object ReportsNavKey : TopNavKey {
    override val destination: AppDestination = AppDestination.REPORTS
}
