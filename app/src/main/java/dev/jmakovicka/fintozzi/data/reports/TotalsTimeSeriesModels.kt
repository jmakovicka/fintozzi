package dev.jmakovicka.fintozzi.data.reports

import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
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
    val amount: Long,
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
    val currentAmount: Long,
    val startAmount: Long,
    val hasMissingExchangeRates: Boolean,
    val includedAccountCount: Int,
) {
    val deltaAmount: Long
        get() = currentAmount - startAmount

    val deltaPercent: Double?
        get() = if (startAmount == 0L) {
            null
        } else {
            (deltaAmount.toDouble() / kotlin.math.abs(startAmount.toDouble())) * 100.0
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
            currentAmount = 0L,
            startAmount = 0L,
            hasMissingExchangeRates = false,
            includedAccountCount = 0,
        )
    }
}
