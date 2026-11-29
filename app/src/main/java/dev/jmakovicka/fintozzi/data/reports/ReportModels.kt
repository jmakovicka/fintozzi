package dev.jmakovicka.fintozzi.data.reports

import dev.jmakovicka.fintozzi.data.blotter.PeriodPreset
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Currency
import kotlinx.serialization.Serializable

@Serializable
enum class BarReportKind {
    BY_PERIOD,
    BY_CATEGORY,
    BY_PAYEE,
    BY_TAG,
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
    val color: Int? = null,
    val income: Amount,
    val expense: Amount,
    val hasSubCategories: Boolean = false,
    val transactionCount: Int,
    val missingExchangeRate: Boolean = false,
) {
    val expenseMagnitude: Amount
        get() = expense.abs()

    val netAmount: Amount
        get() = income + expense

    val maxMagnitude: Amount
        get() = maxOf(income.abs(), expense.abs())
}

data class BarReportData(
    val kind: BarReportKind,
    val mode: ReportIncomeExpenseMode,
    val currency: Currency?,
    val items: List<ReportBarItem>,
    val totalIncome: Amount,
    val totalExpense: Amount,
    val showTotals: Boolean,
    val hasMissingExchangeRates: Boolean,
) {
    val totalNet: Amount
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
            totalIncome = Amount.ZERO,
            totalExpense = Amount.ZERO,
            showTotals = kind != BarReportKind.BY_PERIOD,
            hasMissingExchangeRates = false,
        )
    }
}
