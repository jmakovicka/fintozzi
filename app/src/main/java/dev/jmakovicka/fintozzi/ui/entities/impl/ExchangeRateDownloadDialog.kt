package dev.jmakovicka.fintozzi.ui.entities.impl

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.preferences.ExchangeRateProvider
import dev.jmakovicka.fintozzi.data.rates.RatesDownloadSummary
import dev.jmakovicka.fintozzi.data.transaction.ExchangeRateMath

@StringRes
private fun ExchangeRateProvider.displayNameRes(): Int = when (this) {
    ExchangeRateProvider.FREE_CURRENCY -> R.string.preferences_provider_free_currency_name
    ExchangeRateProvider.FRANKFURTER -> R.string.preferences_provider_frankfurter_name
}

@Composable
internal fun ExchangeRateDownloadResultDialog(
    summary: RatesDownloadSummary,
    onDismiss: () -> Unit,
) {
    val titleRes = when {
        summary.succeededCount > 0 && summary.failedCount == 0 ->
            R.string.exchange_rate_download_result_updated
        summary.succeededCount > 0 ->
            R.string.exchange_rate_download_result_partial
        else ->
            R.string.exchange_rate_download_result_failed
    }
    val providerName = stringResource(summary.provider.displayNameRes())
    val unknownError = stringResource(R.string.exchange_rate_download_unknown_error)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(titleRes)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.exchange_rate_download_result_provider, providerName),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                HorizontalDivider(
                    thickness = Dp.Hairline,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    summary.results.forEach { item ->
                        val rate = item.rate
                        if (item.isSuccess && rate != null) {
                            Text(
                                text = stringResource(
                                    R.string.exchange_rate_download_result_pair_ok,
                                    item.fromCurrency.name,
                                    item.toCurrency.name,
                                    ExchangeRateMath.formatRateFixed(rate),
                                ),
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontFeatureSettings = "tnum",
                                ),
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        } else {
                            Text(
                                text = stringResource(
                                    R.string.exchange_rate_download_result_pair_error,
                                    item.fromCurrency.name,
                                    item.toCurrency.name,
                                    item.errorMessage ?: unknownError,
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_ok))
            }
        },
    )
}
