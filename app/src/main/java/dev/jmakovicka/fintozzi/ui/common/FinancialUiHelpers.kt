package dev.jmakovicka.fintozzi.ui.common

import androidx.annotation.StringRes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.blotter.BlotterPeriod
import dev.jmakovicka.fintozzi.data.blotter.PeriodPreset
import dev.jmakovicka.fintozzi.data.preferences.ExchangeRateProvider
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.ui.theme.LocalFintozziColors
import kotlinx.datetime.LocalDate
import java.time.format.DateTimeFormatter

enum class AmountSign {
    POSITIVE,
    NEGATIVE,
    ZERO;

    companion object {
        fun of(amount: Amount): AmountSign = when {
            amount.isPositive -> POSITIVE
            amount.isNegative -> NEGATIVE
            else -> ZERO
        }
    }
}

@Composable
fun amountColor(sign: AmountSign, muted: Boolean = false): Color = when (sign) {
    AmountSign.POSITIVE -> if (muted) {
        LocalFintozziColors.current.positiveAmountMuted
    } else {
        LocalFintozziColors.current.positiveAmount
    }
    AmountSign.NEGATIVE -> if (muted) {
        LocalFintozziColors.current.negativeAmountMuted
    } else {
        LocalFintozziColors.current.negativeAmount
    }
    AmountSign.ZERO -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
fun TransactionStatus.indicatorColor(): Color = when (this) {
    TransactionStatus.RESTORED -> LocalFintozziColors.current.statusRestored
    TransactionStatus.PENDING -> LocalFintozziColors.current.statusPending
    TransactionStatus.UNRECONCILED -> LocalFintozziColors.current.statusUnreconciled
    TransactionStatus.CLEARED -> LocalFintozziColors.current.statusCleared
    TransactionStatus.RECONCILED -> LocalFintozziColors.current.statusReconciled
}

@StringRes
fun TransactionStatus.statusLabelRes(): Int = when (this) {
    TransactionStatus.RESTORED -> R.string.transaction_status_restored
    TransactionStatus.PENDING -> R.string.transaction_status_pending
    TransactionStatus.UNRECONCILED -> R.string.transaction_status_unreconciled
    TransactionStatus.CLEARED -> R.string.transaction_status_cleared
    TransactionStatus.RECONCILED -> R.string.transaction_status_reconciled
}

@StringRes
fun PeriodPreset.labelRes(): Int = when (this) {
    PeriodPreset.TODAY -> R.string.blotter_filter_period_today
    PeriodPreset.YESTERDAY -> R.string.blotter_filter_period_yesterday
    PeriodPreset.THIS_WEEK -> R.string.blotter_filter_period_this_week
    PeriodPreset.THIS_MONTH -> R.string.blotter_filter_period_this_month
    PeriodPreset.THIS_YEAR -> R.string.blotter_filter_period_this_year
    PeriodPreset.THIS_FISCAL_YEAR -> R.string.blotter_filter_period_this_fiscal_year
    PeriodPreset.LAST_WEEK -> R.string.blotter_filter_period_last_week
    PeriodPreset.LAST_MONTH -> R.string.blotter_filter_period_last_month
    PeriodPreset.LAST_YEAR -> R.string.blotter_filter_period_last_year
    PeriodPreset.LAST_FISCAL_YEAR -> R.string.blotter_filter_period_last_fiscal_year
    PeriodPreset.THIS_AND_LAST_WEEK -> R.string.blotter_filter_period_this_and_last_week
    PeriodPreset.THIS_AND_LAST_MONTH -> R.string.blotter_filter_period_this_and_last_month
    PeriodPreset.THIS_AND_LAST_YEAR -> R.string.blotter_filter_period_this_and_last_year
    PeriodPreset.THIS_AND_LAST_FISCAL_YEAR -> R.string.blotter_filter_period_this_and_last_fiscal_year
    PeriodPreset.CUSTOM -> R.string.blotter_filter_period_custom
}

fun formatLocalDate(date: LocalDate, formatter: DateTimeFormatter): String {
    val javaDate = java.time.LocalDate.of(date.year, date.month.ordinal + 1, date.day)
    return formatter.format(javaDate)
}

@Composable
fun formatPeriodLabel(
    period: BlotterPeriod,
    dateFormatter: DateTimeFormatter,
): String = when (period) {
    is BlotterPeriod.Preset -> stringResource(period.preset.labelRes())
    is BlotterPeriod.Custom -> {
        val start = formatLocalDate(period.startDate, dateFormatter)
        val end = formatLocalDate(period.endDate, dateFormatter)
        if (start == end) start else "$start – $end"
    }
}

@StringRes
fun ExchangeRateProvider.displayNameRes(): Int = when (this) {
    ExchangeRateProvider.FREE_CURRENCY -> R.string.preferences_provider_free_currency_name
    ExchangeRateProvider.FRANKFURTER -> R.string.preferences_provider_frankfurter_name
    ExchangeRateProvider.FLOAT_RATES -> R.string.preferences_provider_float_rates_name
}
