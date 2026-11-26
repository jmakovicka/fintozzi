package dev.jmakovicka.fintozzi.ui.blotter.api

import androidx.navigation3.runtime.NavKey
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterCriteria
import dev.jmakovicka.fintozzi.data.blotter.SerializedBlotterFilter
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
data class FilteredBlotterNavKey(
    val title: String? = null,
    val filter: SerializedBlotterFilter = SerializedBlotterFilter(),
) : NavKey {

    fun toFilterCriteria(): BlotterFilterCriteria = filter.toFilterCriteria()

    companion object {
        fun from(
            criteria: BlotterFilterCriteria,
            title: String? = null,
        ): FilteredBlotterNavKey = FilteredBlotterNavKey(
            title = title,
            filter = SerializedBlotterFilter.from(criteria),
        )
    }
}

@Serializable
data class MassOperationsNavKey(
    val filter: SerializedBlotterFilter = SerializedBlotterFilter(),
) : NavKey {

    fun toFilterCriteria(): BlotterFilterCriteria = filter.toFilterCriteria()

    companion object {
        fun from(
            criteria: BlotterFilterCriteria = BlotterFilterCriteria.EMPTY,
        ): MassOperationsNavKey = MassOperationsNavKey(
            filter = SerializedBlotterFilter.from(criteria),
        )
    }
}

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
    val isUpdateBalanceMode: Boolean = false,
) : NavKey

@Serializable
data class BlotterTotalsNavKey(
    val filter: SerializedBlotterFilter = SerializedBlotterFilter(),
    val accountTitle: String? = null,
    val isAccountBlotter: Boolean = false,
    val searchQuery: String? = null,
) : NavKey {

    fun toFilterCriteria(): BlotterFilterCriteria = filter.toFilterCriteria()

    companion object {
        fun from(
            criteria: BlotterFilterCriteria,
            accountTitle: String? = null,
            isAccountBlotter: Boolean = false,
            searchQuery: String? = null,
        ): BlotterTotalsNavKey = BlotterTotalsNavKey(
            filter = SerializedBlotterFilter.from(criteria),
            accountTitle = accountTitle,
            isAccountBlotter = isAccountBlotter,
            searchQuery = searchQuery?.trim()?.takeIf(String::isNotEmpty),
        )
    }
}
