package dev.jmakovicka.fintozzi.ui.reports.api

import androidx.navigation3.runtime.NavKey
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterCriteria
import dev.jmakovicka.fintozzi.data.blotter.SerializedBlotterFilter
import dev.jmakovicka.fintozzi.data.reports.BarReportKind
import dev.jmakovicka.fintozzi.data.reports.ReportIncomeExpenseMode
import dev.jmakovicka.fintozzi.ui.navigation.AppDestination
import dev.jmakovicka.fintozzi.ui.navigation.TopNavKey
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
    val filter: SerializedBlotterFilter = SerializedBlotterFilter(),
) : NavKey {

    fun toFilterCriteria(): BlotterFilterCriteria = filter.toFilterCriteria()

    companion object {
        fun from(
            kind: BarReportKind,
            criteria: BlotterFilterCriteria = BlotterFilterCriteria.EMPTY,
            parentCategoryId: Long? = null,
            parentCategoryTitle: String? = null,
            initialMode: ReportIncomeExpenseMode = ReportIncomeExpenseMode.BOTH,
        ): BarReportNavKey = BarReportNavKey(
            kind = kind,
            parentCategoryId = parentCategoryId,
            parentCategoryTitle = parentCategoryTitle,
            initialMode = initialMode,
            filter = SerializedBlotterFilter.from(criteria),
        )
    }
}
