package dev.jmakovicka.fintozzi.ui.budgets.api

import androidx.navigation3.runtime.NavKey
import dev.jmakovicka.fintozzi.data.blotter.BlotterPeriod
import dev.jmakovicka.fintozzi.data.blotter.PeriodPreset
import dev.jmakovicka.fintozzi.ui.navigation.AppDestination
import dev.jmakovicka.fintozzi.ui.navigation.NavigationSuiteNavKey
import dev.jmakovicka.fintozzi.ui.navigation.TopNavKey
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

@Serializable
data object BudgetsNavKey : TopNavKey {
    override val destination: AppDestination = AppDestination.BUDGETS
}

@Serializable
data class BudgetBlotterNavKey(
    val budgetId: Long,
    val budgetTitle: String? = null,
) : NavigationSuiteNavKey

@Serializable
data class BudgetBlotterTotalsNavKey(
    val budgetId: Long,
    val budgetTitle: String? = null,
) : NavKey

@Serializable
data class BudgetEditNavKey(
    val budgetId: Long? = null,
) : NavKey

@Serializable
data class BudgetTotalsNavKey(
    val periodPreset: PeriodPreset? = null,
    val customStartDateIso: String? = null,
    val customEndDateIso: String? = null,
) : NavKey {

    fun toBlotterPeriod(): BlotterPeriod? = when {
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

    companion object {
        fun from(period: BlotterPeriod?): BudgetTotalsNavKey {
            val preset = (period as? BlotterPeriod.Preset)?.preset
            val custom = period as? BlotterPeriod.Custom
            return BudgetTotalsNavKey(
                periodPreset = preset,
                customStartDateIso = custom?.startDate?.toString(),
                customEndDateIso = custom?.endDate?.toString(),
            )
        }
    }
}
