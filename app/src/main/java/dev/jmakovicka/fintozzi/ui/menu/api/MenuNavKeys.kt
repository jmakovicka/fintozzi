package dev.jmakovicka.fintozzi.ui.menu.api

import androidx.navigation3.runtime.NavKey
import dev.jmakovicka.fintozzi.ui.navigation.AppDestination
import dev.jmakovicka.fintozzi.ui.navigation.TopNavKey
import kotlinx.serialization.Serializable

@Serializable
data object MenuNavKey : TopNavKey {
    override val destination: AppDestination = AppDestination.MENU
}

@Serializable
data object PreferencesList : NavKey
