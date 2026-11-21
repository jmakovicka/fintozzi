package dev.jmakovicka.fintozzi.ui.blotter.api

import dev.jmakovicka.fintozzi.ui.navigation.AppDestination
import dev.jmakovicka.fintozzi.ui.navigation.NavigationSuiteNavKey
import dev.jmakovicka.fintozzi.ui.navigation.TopNavKey
import kotlinx.serialization.Serializable

@Serializable
data object BlotterNavKey : TopNavKey {
    override val destination: AppDestination = AppDestination.BLOTTER
}

@Serializable
data class AccountBlotterNavKey(
    val accountId: Long,
    val accountTitle: String? = null,
) : NavigationSuiteNavKey
