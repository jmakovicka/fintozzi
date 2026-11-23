package dev.jmakovicka.fintozzi.ui.blotter.api

import androidx.navigation3.runtime.NavKey
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterCriteria
import dev.jmakovicka.fintozzi.data.blotter.BlotterPeriod
import dev.jmakovicka.fintozzi.data.blotter.PeriodPreset
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.LocationId
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.ProjectId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import dev.jmakovicka.fintozzi.ui.navigation.AppDestination
import dev.jmakovicka.fintozzi.ui.navigation.NavigationSuiteNavKey
import dev.jmakovicka.fintozzi.ui.navigation.TopNavKey
import kotlinx.datetime.LocalDate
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
    val periodPreset: PeriodPreset? = null,
    val customStartDateIso: String? = null,
    val customEndDateIso: String? = null,
    val accountId: Long? = null,
    val currencyId: Long? = null,
    val categoryIds: List<Long> = emptyList(),
    val payeeIds: List<Long> = emptyList(),
    val projectIds: List<Long> = emptyList(),
    val locationIds: List<Long> = emptyList(),
    val noteQuery: String? = null,
    val status: TransactionStatus? = null,
) : NavKey {

    fun toFilterCriteria(): BlotterFilterCriteria {
        val period = when {
            periodPreset != null && periodPreset != PeriodPreset.CUSTOM -> {
                BlotterPeriod.Preset(periodPreset)
            }
            customStartDateIso != null && customEndDateIso != null -> {
                BlotterPeriod.Custom(
                    startDate = LocalDate.parse(customStartDateIso),
                    endDate = LocalDate.parse(customEndDateIso),
                )
            }
            else -> null
        }

        return BlotterFilterCriteria(
            period = period,
            accountId = accountId?.let(::AccountId),
            currencyId = currencyId?.let(::CurrencyId),
            categoryIds = categoryIds.map(::CategoryId).toSet(),
            payeeIds = payeeIds.map(::PayeeId).toSet(),
            projectIds = projectIds.map(::ProjectId).toSet(),
            locationIds = locationIds.map(::LocationId).toSet(),
            noteQuery = noteQuery,
            status = status,
        )
    }

    companion object {
        fun from(
            criteria: BlotterFilterCriteria,
            title: String? = null,
        ): FilteredBlotterNavKey {
            val preset = (criteria.period as? BlotterPeriod.Preset)?.preset
            val custom = criteria.period as? BlotterPeriod.Custom
            return FilteredBlotterNavKey(
                title = title,
                periodPreset = preset,
                customStartDateIso = custom?.startDate?.toString(),
                customEndDateIso = custom?.endDate?.toString(),
                accountId = criteria.accountId?.value,
                currencyId = criteria.currencyId?.value,
                categoryIds = criteria.categoryIds.map { it.value }.sorted(),
                payeeIds = criteria.payeeIds.map { it.value }.sorted(),
                projectIds = criteria.projectIds.map { it.value }.sorted(),
                locationIds = criteria.locationIds.map { it.value }.sorted(),
                noteQuery = criteria.normalizedNoteQuery,
                status = criteria.status,
            )
        }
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
    val periodPreset: PeriodPreset? = null,
    val customStartDateIso: String? = null,
    val customEndDateIso: String? = null,
    val accountId: Long? = null,
    val accountTitle: String? = null,
    val currencyId: Long? = null,
    val categoryIds: List<Long> = emptyList(),
    val payeeIds: List<Long> = emptyList(),
    val projectIds: List<Long> = emptyList(),
    val locationIds: List<Long> = emptyList(),
    val noteQuery: String? = null,
    val status: TransactionStatus? = null,
    val isAccountBlotter: Boolean = false,
) : NavKey {

    fun toFilterCriteria(): BlotterFilterCriteria {
        val period = when {
            periodPreset != null && periodPreset != PeriodPreset.CUSTOM -> {
                BlotterPeriod.Preset(periodPreset)
            }
            customStartDateIso != null && customEndDateIso != null -> {
                BlotterPeriod.Custom(
                    startDate = LocalDate.parse(customStartDateIso),
                    endDate = LocalDate.parse(customEndDateIso),
                )
            }
            else -> null
        }

        return BlotterFilterCriteria(
            period = period,
            accountId = accountId?.let(::AccountId),
            currencyId = currencyId?.let(::CurrencyId),
            categoryIds = categoryIds.map(::CategoryId).toSet(),
            payeeIds = payeeIds.map(::PayeeId).toSet(),
            projectIds = projectIds.map(::ProjectId).toSet(),
            locationIds = locationIds.map(::LocationId).toSet(),
            noteQuery = noteQuery,
            status = status,
        )
    }

    companion object {
        fun from(
            criteria: BlotterFilterCriteria,
            accountTitle: String? = null,
            isAccountBlotter: Boolean = false,
        ): BlotterTotalsNavKey {
            val preset = (criteria.period as? BlotterPeriod.Preset)?.preset
            val custom = criteria.period as? BlotterPeriod.Custom
            return BlotterTotalsNavKey(
                periodPreset = preset,
                customStartDateIso = custom?.startDate?.toString(),
                customEndDateIso = custom?.endDate?.toString(),
                accountId = criteria.accountId?.value,
                accountTitle = accountTitle,
                currencyId = criteria.currencyId?.value,
                categoryIds = criteria.categoryIds.map { it.value }.sorted(),
                payeeIds = criteria.payeeIds.map { it.value }.sorted(),
                projectIds = criteria.projectIds.map { it.value }.sorted(),
                locationIds = criteria.locationIds.map { it.value }.sorted(),
                noteQuery = criteria.normalizedNoteQuery,
                status = criteria.status,
                isAccountBlotter = isAccountBlotter,
            )
        }
    }
}
