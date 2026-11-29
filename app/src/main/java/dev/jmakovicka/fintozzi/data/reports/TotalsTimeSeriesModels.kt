package dev.jmakovicka.fintozzi.data.reports

import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Currency
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

@Serializable
enum class TotalsTimeRange {
    ONE_MONTH,
    THREE_MONTHS,
    SIX_MONTHS,
    ONE_YEAR,
    FIVE_YEARS,
    ALL,
}

sealed interface TotalsSeriesSelection {
    data object TotalNetWorth : TotalsSeriesSelection
    data class SingleAccount(val accountId: AccountId) : TotalsSeriesSelection
}

data class BalancePoint(
    val date: LocalDate,
    val amount: Amount,
)

data class TotalsAccountOption(
    val account: Account,
    val currency: Currency?,
    val includedInNetWorth: Boolean,
)

data class TotalsChartData(
    val selection: TotalsSeriesSelection,
    val range: TotalsTimeRange,
    val currency: Currency?,
    val points: List<BalancePoint>,
    val currentAmount: Amount,
    val startAmount: Amount,
    val hasMissingExchangeRates: Boolean,
    val includedAccountCount: Int,
) {
    val deltaAmount: Amount
        get() = currentAmount - startAmount

    val deltaPercent: Double?
        get() = if (startAmount.isZero) {
            null
        } else {
            (deltaAmount.value.toDouble() / kotlin.math.abs(startAmount.value.toDouble())) * 100.0
        }

    companion object {
        fun empty(
            selection: TotalsSeriesSelection = TotalsSeriesSelection.TotalNetWorth,
            range: TotalsTimeRange = TotalsTimeRange.ONE_YEAR,
            currency: Currency? = null,
        ): TotalsChartData = TotalsChartData(
            selection = selection,
            range = range,
            currency = currency,
            points = emptyList(),
            currentAmount = Amount.ZERO,
            startAmount = Amount.ZERO,
            hasMissingExchangeRates = false,
            includedAccountCount = 0,
        )
    }
}
