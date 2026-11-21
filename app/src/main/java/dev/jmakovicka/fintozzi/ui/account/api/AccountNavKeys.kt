package dev.jmakovicka.fintozzi.ui.account.api

import dev.jmakovicka.fintozzi.ui.navigation.AppDestination
import dev.jmakovicka.fintozzi.ui.navigation.TopNavKey
import kotlinx.serialization.Serializable

@Serializable
data object AccountNavKey : TopNavKey {
    override val destination: AppDestination = AppDestination.ACCOUNTS
}
