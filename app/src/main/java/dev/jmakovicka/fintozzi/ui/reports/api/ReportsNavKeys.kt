package dev.jmakovicka.fintozzi.ui.reports.api

import androidx.navigation3.runtime.NavKey
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterCriteria
import dev.jmakovicka.fintozzi.data.blotter.BlotterPeriod
import dev.jmakovicka.fintozzi.data.blotter.PeriodPreset
import dev.jmakovicka.fintozzi.data.reports.BarReportKind
import dev.jmakovicka.fintozzi.data.reports.ReportIncomeExpenseMode
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.LocationId
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.ProjectId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.ui.navigation.AppDestination
import dev.jmakovicka.fintozzi.ui.navigation.TopNavKey
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

@Serializable
data object ReportsNavKey : TopNavKey {
    override val destination: AppDestination = AppDestination.REPORTS
}

@Serializable
data object TotalsReportNavKey : NavKey

@Serializable
data class BarReportNavKey(
    val kind: BarReportKind,
    val parentCategoryId: Long? = null,
    val parentCategoryTitle: String? = null,
    val initialMode: ReportIncomeExpenseMode = ReportIncomeExpenseMode.BOTH,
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
            kind: BarReportKind,
            criteria: BlotterFilterCriteria = BlotterFilterCriteria.EMPTY,
            parentCategoryId: Long? = null,
            parentCategoryTitle: String? = null,
            initialMode: ReportIncomeExpenseMode = ReportIncomeExpenseMode.BOTH,
        ): BarReportNavKey {
            val preset = (criteria.period as? BlotterPeriod.Preset)?.preset
            val custom = criteria.period as? BlotterPeriod.Custom
            return BarReportNavKey(
                kind = kind,
                parentCategoryId = parentCategoryId,
                parentCategoryTitle = parentCategoryTitle,
                initialMode = initialMode,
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
