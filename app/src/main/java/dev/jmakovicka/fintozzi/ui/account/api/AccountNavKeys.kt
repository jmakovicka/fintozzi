package dev.jmakovicka.fintozzi.ui.account.api

import androidx.navigation3.runtime.NavKey
import dev.jmakovicka.fintozzi.ui.navigation.AppDestination
import dev.jmakovicka.fintozzi.ui.navigation.TopNavKey
import kotlinx.serialization.Serializable

@Serializable
data object AccountNavKey : TopNavKey {
    override val destination: AppDestination = AppDestination.ACCOUNTS
}

@Serializable
data class AccountEditNavKey(
    val accountId: Long? = null,
) : NavKey

@Serializable
data object AccountTotalsNavKey : NavKey
