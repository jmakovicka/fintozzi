package dev.jmakovicka.fintozzi.ui.blotter.api

import androidx.navigation3.runtime.NavKey
import dev.jmakovicka.fintozzi.db.entities.TransactionType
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

@Serializable
enum class TransactionEditorMode {
    TRANSACTION,
    TRANSFER,
}

@Serializable
data class TransactionEditNavKey(
    val transactionId: Long? = null,
    val initialMode: TransactionEditorMode = TransactionEditorMode.TRANSACTION,
    val initialType: TransactionType = TransactionType.REGULAR,
    val preselectedAccountId: Long? = null,
) : NavKey
