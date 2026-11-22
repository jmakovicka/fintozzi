package dev.jmakovicka.fintozzi.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.format.MoneyFormatter
import dev.jmakovicka.fintozzi.data.totals.CurrencyTotalsBreakdown
import dev.jmakovicka.fintozzi.data.totals.HomeTotalSummary
import dev.jmakovicka.fintozzi.data.transaction.ExchangeRateMath
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import dev.jmakovicka.fintozzi.ui.theme.LocalFintozziColors

enum class TotalsAmountSign {
    POSITIVE,
    NEGATIVE,
    ZERO;

    companion object {
        fun of(amount: Long): TotalsAmountSign = when {
            amount > 0L -> POSITIVE
            amount < 0L -> NEGATIVE
            else -> ZERO
        }
    }
}

@Immutable
sealed interface HomeTotalCardUiModel {
    @Immutable
    data class Value(
        val currencyCode: String,
        val formattedAmount: String,
        val sign: TotalsAmountSign,
    ) : HomeTotalCardUiModel

    @Immutable
    data class MissingRates(
        val homeCurrencyCode: String,
        val missingCurrencyCodes: List<String>,
    ) : HomeTotalCardUiModel
}

@Immutable
data class CurrencyTotalItemUiModel(
    val currencyId: Long,
    val currencyCode: String,
    val currencyTitle: String,
    val currencySymbol: String,
    val isHomeCurrency: Boolean,
    val formattedAmount: String,
    val amountSign: TotalsAmountSign,
    val itemCount: Int,
    val formattedConvertedAmount: String? = null,
    val formattedExchangeRate: String? = null,
    val isMissingExchangeRate: Boolean = false,
    val homeCurrencyCode: String? = null,
)

@Immutable
data class TotalsBreakdownUiState(
    val isLoading: Boolean = true,
    val homeTotal: HomeTotalCardUiModel? = null,
    val items: List<CurrencyTotalItemUiModel> = emptyList(),
)

/**
 * Maps a domain [CurrencyTotalsBreakdown] into a presentation [TotalsBreakdownUiState] shared
 * across Accounts, Blotter, and future Budgets totals breakdown screens.
 */
fun CurrencyTotalsBreakdown.toUiState(): TotalsBreakdownUiState {
    val homeCurrency = when (val summary = homeTotal) {
        HomeTotalSummary.Unavailable -> null
        is HomeTotalSummary.Value -> summary.currency
        is HomeTotalSummary.MissingExchangeRates -> summary.homeCurrency
    }

    val homeCard = when (val summary = homeTotal) {
        HomeTotalSummary.Unavailable -> null
        is HomeTotalSummary.Value -> HomeTotalCardUiModel.Value(
            currencyCode = summary.currency.name,
            formattedAmount = MoneyFormatter.formatAmount(summary.amount, summary.currency),
            sign = TotalsAmountSign.of(summary.amount),
        )
        is HomeTotalSummary.MissingExchangeRates -> HomeTotalCardUiModel.MissingRates(
            homeCurrencyCode = summary.homeCurrency.name,
            missingCurrencyCodes = summary.missingCurrencies.map { it.name },
        )
    }

    val uiItems = entries.map { entry ->
        val currencyCode = entry.currency.name.trim().ifEmpty { "#${entry.currency.id.value}" }
        val currencyTitle = entry.currency.title.trim()
        val formattedConverted = if (!entry.isHomeCurrency && entry.convertedAmount != null && homeCurrency != null) {
            MoneyFormatter.formatAmount(entry.convertedAmount, homeCurrency)
        } else {
            null
        }
        val formattedRate = if (!entry.isHomeCurrency && entry.exchangeRate != null && homeCurrency != null) {
            ExchangeRateMath.formatRateForInput(entry.exchangeRate).takeIf(String::isNotEmpty)
        } else {
            null
        }

        CurrencyTotalItemUiModel(
            currencyId = entry.currency.id.value,
            currencyCode = currencyCode,
            currencyTitle = currencyTitle,
            currencySymbol = entry.currency.symbol.trim(),
            isHomeCurrency = entry.isHomeCurrency,
            formattedAmount = MoneyFormatter.formatAmount(entry.amount, entry.currency),
            amountSign = TotalsAmountSign.of(entry.amount),
            itemCount = entry.itemCount,
            formattedConvertedAmount = formattedConverted,
            formattedExchangeRate = formattedRate,
            isMissingExchangeRate = !entry.isHomeCurrency && entry.convertedAmount == null,
            homeCurrencyCode = homeCurrency?.name,
        )
    }

    return TotalsBreakdownUiState(
        isLoading = false,
        homeTotal = homeCard,
        items = uiItems,
    )
}

/**
 * Reusable full-screen Material 3 breakdown of a total amount by currency.
 */
@Composable
fun TotalsBreakdownScreen(
    title: String,
    uiState: TotalsBreakdownUiState,
    onNavigateBack: () -> Unit,
    itemCountLabel: @Composable (Int) -> String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    emptyTitle: String = stringResource(R.string.totals_breakdown_empty_title),
    emptySubtitle: String? = null,
) {
    val listState = rememberLazyListState()
    val isScrolled by remember(listState) {
        derivedStateOf { listState.canScrollBackward }
    }

    Column(
        modifier = modifier.fillMaxSize(),
    ) {
        TopAppBar(
            title = {
                Column {
                    Text(
                        text = title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            },
            navigationIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.totals_breakdown_back),
                    )
                }
            },
            windowInsets = WindowInsets(0),
        )

        if (isScrolled) {
            HorizontalDivider(
                thickness = Dp.Hairline,
                color = MaterialTheme.colorScheme.outlineVariant,
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            when {
                uiState.isLoading -> {
                    CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
                uiState.homeTotal == null && uiState.items.isEmpty() -> {
                    EmptyTotalsBreakdownState(
                        title = emptyTitle,
                        subtitle = emptySubtitle,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 32.dp),
                    )
                }
                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        uiState.homeTotal?.let { homeTotal ->
                            item(key = "home_total_summary") {
                                HomeTotalSummaryCard(
                                    homeTotal = homeTotal,
                                    currencyCount = uiState.items.size,
                                )
                            }
                        }

                        if (uiState.items.isNotEmpty()) {
                            item(key = "by_currency_header") {
                                Text(
                                    text = stringResource(R.string.totals_breakdown_by_currency_header),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 4.dp, start = 4.dp),
                                )
                            }

                            items(
                                items = uiState.items,
                                key = { it.currencyId },
                            ) { item ->
                                CurrencyTotalCard(
                                    item = item,
                                    countText = itemCountLabel(item.itemCount),
                                )
                            }
                        } else if (!emptySubtitle.isNullOrBlank()) {
                            item(key = "zero_items_hint") {
                                Text(
                                    text = emptySubtitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeTotalSummaryCard(
    homeTotal: HomeTotalCardUiModel,
    currencyCount: Int,
    modifier: Modifier = Modifier,
) {
    when (homeTotal) {
        is HomeTotalCardUiModel.Value -> {
            Surface(
                modifier = modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    width = Dp.Hairline,
                    color = MaterialTheme.colorScheme.outlineVariant,
                ),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(
                            R.string.totals_breakdown_home_total_label,
                            homeTotal.currencyCode,
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = homeTotal.formattedAmount,
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = totalsAmountColor(homeTotal.sign),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (currencyCount > 0) {
                        Text(
                            text = pluralStringResource(
                                R.plurals.totals_breakdown_across_currencies,
                                currencyCount,
                                currencyCount,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        is HomeTotalCardUiModel.MissingRates -> {
            Surface(
                modifier = modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.errorContainer,
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(
                                R.string.totals_breakdown_home_total_label,
                                homeTotal.homeCurrencyCode,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                    Text(
                        text = stringResource(R.string.account_total_not_available),
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    Text(
                        text = stringResource(
                            R.string.totals_breakdown_missing_rate_summary,
                            homeTotal.missingCurrencyCodes.joinToString(", "),
                            homeTotal.homeCurrencyCode,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
        }
    }
}

@Composable
private fun CurrencyTotalCard(
    item: CurrencyTotalItemUiModel,
    countText: String,
    modifier: Modifier = Modifier,
) {
    val badgeText = remember(item.currencySymbol, item.currencyCode) {
        val raw = item.currencySymbol.ifEmpty { item.currencyCode }
        if (raw.length <= 3) raw else raw.take(3)
    }
    val showTitle = item.currencyTitle.isNotEmpty() &&
        !item.currencyTitle.equals(item.currencyCode, ignoreCase = true)
    val metadataText = remember(showTitle, item.currencyTitle, countText) {
        if (showTitle) "${item.currencyTitle} · $countText" else countText
    }
    val hasConversionFooter = !item.isHomeCurrency &&
        (item.formattedConvertedAmount != null || item.isMissingExchangeRate)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = Dp.Hairline,
            color = MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(
                            if (item.isHomeCurrency) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.secondaryContainer
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = if (item.isHomeCurrency) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Clip,
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = item.currencyCode,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (item.isHomeCurrency) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                            ) {
                                Text(
                                    text = stringResource(R.string.totals_breakdown_home_badge),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }

                    Text(
                        text = metadataText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Text(
                    text = item.formattedAmount,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = totalsAmountColor(item.amountSign),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (hasConversionFooter) {
                HorizontalDivider(
                    thickness = Dp.Hairline,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )

                if (item.formattedConvertedAmount != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        val rateLabel = if (item.formattedExchangeRate != null && item.homeCurrencyCode != null) {
                            stringResource(
                                R.string.totals_breakdown_exchange_rate,
                                item.currencyCode,
                                item.formattedExchangeRate,
                                item.homeCurrencyCode,
                            )
                        } else {
                            stringResource(R.string.totals_breakdown_home_equivalent)
                        }
                        Text(
                            text = rateLabel,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFeatureSettings = "tnum",
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Text(
                            text = stringResource(
                                R.string.totals_breakdown_converted_approx,
                                item.formattedConvertedAmount,
                            ),
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontWeight = FontWeight.Medium,
                                fontFeatureSettings = "tnum",
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else if (item.isMissingExchangeRate && item.homeCurrencyCode != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(
                                R.string.totals_breakdown_missing_rate_item,
                                item.homeCurrencyCode,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyTotalsBreakdownState(
    title: String,
    subtitle: String?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Default.CurrencyExchange,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(48.dp),
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun totalsAmountColor(sign: TotalsAmountSign): Color = when (sign) {
    TotalsAmountSign.POSITIVE -> LocalFintozziColors.current.positiveAmount
    TotalsAmountSign.NEGATIVE -> LocalFintozziColors.current.negativeAmount
    TotalsAmountSign.ZERO -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Preview(name = "Accounts Breakdown (Light)", showBackground = true)
@Composable
private fun TotalsBreakdownAccountsLightPreview() {
    FintozziTheme(darkTheme = false, dynamicColor = false) {
        Surface {
            TotalsBreakdownScreen(
                title = "Accounts total",
                subtitle = "Active accounts included in totals",
                uiState = TotalsBreakdownUiState(
                    isLoading = false,
                    homeTotal = HomeTotalCardUiModel.Value(
                        currencyCode = "EUR",
                        formattedAmount = "40,500.00 €",
                        sign = TotalsAmountSign.POSITIVE,
                    ),
                    items = listOf(
                        CurrencyTotalItemUiModel(
                            currencyId = 1,
                            currencyCode = "EUR",
                            currencyTitle = "Euro",
                            currencySymbol = "€",
                            isHomeCurrency = true,
                            formattedAmount = "10,000.00 €",
                            amountSign = TotalsAmountSign.POSITIVE,
                            itemCount = 3,
                            homeCurrencyCode = "EUR",
                        ),
                        CurrencyTotalItemUiModel(
                            currencyId = 2,
                            currencyCode = "GBP",
                            currencyTitle = "British Pound",
                            currencySymbol = "£",
                            isHomeCurrency = false,
                            formattedAmount = "10,000.00 £",
                            amountSign = TotalsAmountSign.POSITIVE,
                            itemCount = 1,
                            formattedConvertedAmount = "12,500.00 €",
                            formattedExchangeRate = "1.25",
                            homeCurrencyCode = "EUR",
                        ),
                        CurrencyTotalItemUiModel(
                            currencyId = 3,
                            currencyCode = "USD",
                            currencyTitle = "US Dollar",
                            currencySymbol = "$",
                            isHomeCurrency = false,
                            formattedAmount = "20,000.00 $",
                            amountSign = TotalsAmountSign.POSITIVE,
                            itemCount = 2,
                            formattedConvertedAmount = "18,000.00 €",
                            formattedExchangeRate = "0.9",
                            homeCurrencyCode = "EUR",
                        ),
                    ),
                ),
                onNavigateBack = {},
                itemCountLabel = { count -> if (count == 1) "1 account" else "$count accounts" },
            )
        }
    }
}

@Preview(name = "Blotter Breakdown Missing Rate (Dark)", showBackground = true)
@Composable
private fun TotalsBreakdownMissingRateDarkPreview() {
    FintozziTheme(darkTheme = true, dynamicColor = false) {
        Surface {
            TotalsBreakdownScreen(
                title = "Blotter total",
                subtitle = "Filtered · 2 filters active",
                uiState = TotalsBreakdownUiState(
                    isLoading = false,
                    homeTotal = HomeTotalCardUiModel.MissingRates(
                        homeCurrencyCode = "CZK",
                        missingCurrencyCodes = listOf("JPY"),
                    ),
                    items = listOf(
                        CurrencyTotalItemUiModel(
                            currencyId = 1,
                            currencyCode = "CZK",
                            currencyTitle = "Czech Koruna",
                            currencySymbol = "Kč",
                            isHomeCurrency = true,
                            formattedAmount = "-12,450.00 Kč",
                            amountSign = TotalsAmountSign.NEGATIVE,
                            itemCount = 18,
                            homeCurrencyCode = "CZK",
                        ),
                        CurrencyTotalItemUiModel(
                            currencyId = 2,
                            currencyCode = "EUR",
                            currencyTitle = "Euro",
                            currencySymbol = "€",
                            isHomeCurrency = false,
                            formattedAmount = "-180.00 €",
                            amountSign = TotalsAmountSign.NEGATIVE,
                            itemCount = 4,
                            formattedConvertedAmount = "-4,527.00 Kč",
                            homeCurrencyCode = "CZK",
                        ),
                        CurrencyTotalItemUiModel(
                            currencyId = 3,
                            currencyCode = "JPY",
                            currencyTitle = "Japanese Yen",
                            currencySymbol = "¥",
                            isHomeCurrency = false,
                            formattedAmount = "-8,500 ¥",
                            amountSign = TotalsAmountSign.NEGATIVE,
                            itemCount = 2,
                            isMissingExchangeRate = true,
                            homeCurrencyCode = "CZK",
                        ),
                    ),
                ),
                onNavigateBack = {},
                itemCountLabel = { count -> if (count == 1) "1 transaction" else "$count transactions" },
            )
        }
    }
}
