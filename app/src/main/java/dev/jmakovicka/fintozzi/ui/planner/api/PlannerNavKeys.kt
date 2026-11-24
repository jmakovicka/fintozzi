package dev.jmakovicka.fintozzi.ui.planner.api

import androidx.navigation3.runtime.NavKey
import dev.jmakovicka.fintozzi.data.planner.PlannerPeriod
import dev.jmakovicka.fintozzi.data.planner.PlannerPeriodPreset
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

@Serializable
data object PlannerNavKey : NavKey

@Serializable
data class PlannerTotalsNavKey(
    val presetName: String = PlannerPeriodPreset.THIS_MONTH.name,
    val customStartDate: String? = null,
    val customEndDate: String? = null,
) : NavKey {
    fun toPlannerPeriod(): PlannerPeriod {
        val preset = PlannerPeriodPreset.entries.firstOrNull { it.name == presetName }
            ?: PlannerPeriodPreset.THIS_MONTH
        if (preset == PlannerPeriodPreset.CUSTOM) {
            val start = customStartDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            val end = customEndDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            if (start != null && end != null) {
                return PlannerPeriod.Custom(startDate = start, endDate = end)
            }
            return PlannerPeriod.DEFAULT
        }
        return PlannerPeriod.Preset(preset)
    }

    companion object {
        fun from(period: PlannerPeriod): PlannerTotalsNavKey = when (period) {
            is PlannerPeriod.Preset -> PlannerTotalsNavKey(presetName = period.preset.name)
            is PlannerPeriod.Custom -> PlannerTotalsNavKey(
                presetName = PlannerPeriodPreset.CUSTOM.name,
                customStartDate = period.startDate.toString(),
                customEndDate = period.endDate.toString(),
            )
        }
    }
}
