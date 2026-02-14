package dev.jmakovicka.fintozzi.ui.menu.api

import androidx.navigation3.runtime.NavKey
import dev.jmakovicka.fintozzi.ui.TopNavKey

data object MenuNavKey : TopNavKey(Companion.AppDestination.MENU)
data object PreferencesList : NavKey