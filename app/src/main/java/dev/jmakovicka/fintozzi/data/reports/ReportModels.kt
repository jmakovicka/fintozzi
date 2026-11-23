package dev.jmakovicka.fintozzi.data.reports

import dev.jmakovicka.fintozzi.data.blotter.PeriodPreset
import dev.jmakovicka.fintozzi.db.entities.Currency
import kotlinx.serialization.Serializable
import kotlin.math.abs

@Serializable
enum class BarReportKind {
    BY_PERIOD,
    BY_CATEGORY,
    BY_PAYEE,
    BY_LOCATION,
    BY_PROJECT,
}

@Serializable
enum class ReportIncomeExpenseMode {
    BOTH,
    EXPENSE,
    INCOME,
    SUMMARY,
}

data class ReportBarItem(
    val key: String,
    val entityId: Long? = null,
    val periodPreset: PeriodPreset? = null,
    val label: String = "",
    val income: Long,
    val expense: Long,
    val hasSubCategories: Boolean = false,
    val transactionCount: Int,
    val missingExchangeRate: Boolean = false,
) {
    val expenseMagnitude: Long
        get() = abs(expense)

    val netAmount: Long
        get() = income + expense

    val maxMagnitude: Long
        get() = maxOf(abs(income), abs(expense))
}

data class BarReportData(
    val kind: BarReportKind,
    val mode: ReportIncomeExpenseMode,
    val currency: Currency?,
    val items: List<ReportBarItem>,
    val totalIncome: Long,
    val totalExpense: Long,
    val showTotals: Boolean,
    val hasMissingExchangeRates: Boolean,
) {
    val totalNet: Long
        get() = totalIncome + totalExpense

    companion object {
        fun empty(
            kind: BarReportKind,
            mode: ReportIncomeExpenseMode,
            currency: Currency? = null,
        ): BarReportData = BarReportData(
            kind = kind,
            mode = mode,
            currency = currency,
            items = emptyList(),
            totalIncome = 0L,
            totalExpense = 0L,
            showTotals = kind != BarReportKind.BY_PERIOD,
            hasMissingExchangeRates = false,
        )
    }
}
