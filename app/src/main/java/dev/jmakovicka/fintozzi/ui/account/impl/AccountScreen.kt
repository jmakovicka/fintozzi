package dev.jmakovicka.fintozzi.ui.account.impl

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Contactless
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.RequestQuote
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.AccountType
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import dev.jmakovicka.fintozzi.ui.theme.LocalFintozziColors
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.time.Instant

@Composable
internal fun AccountScreen(
    modifier: Modifier = Modifier,
    viewModel: AccountViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()

    AccountScreenContent(
        uiState = uiState,
        onAccountClick = {},
        onCreateAccountClick = {},
        onTotalClick = {},
        modifier = modifier,
    )
}

@Composable
internal fun AccountScreenContent(
    uiState: AccountListUiState,
    onAccountClick: (AccountId) -> Unit,
    onCreateAccountClick: () -> Unit,
    onTotalClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalLocale.current.platformLocale
    val dateFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT)
            .withLocale(locale)
            .withZone(ZoneId.systemDefault())
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (!uiState.isLoading && uiState.accounts.isEmpty()) {
            EmptyAccountsState(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 32.dp)
                    .padding(bottom = 88.dp),
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 4.dp, bottom = 96.dp),
            ) {
                itemsIndexed(
                    items = uiState.accounts,
                    key = { _, item -> item.id.value },
                ) { index, item ->
                    AccountListRow(
                        item = item,
                        formattedDate = formatAccountDate(item.displayDate, dateFormatter),
                        onClick = { onAccountClick(item.id) },
                    )
                    if (index < uiState.accounts.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 80.dp, end = 16.dp),
                            thickness = Dp.Hairline,
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                }
            }
        }

        // Floating bottom controls: currency total pill (bottom-start) + standard FAB (bottom-end)
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.BottomStart,
            ) {
                if (uiState.total != null) {
                    AccountTotalPill(
                        total = uiState.total,
                        onClick = onTotalClick,
                    )
                }
            }

            FloatingActionButton(
                onClick = onCreateAccountClick,
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = stringResource(R.string.account_create),
                )
            }
        }
    }
}

@Composable
private fun AccountListRow(
    item: AccountListItemUiModel,
    formattedDate: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val titleColor = if (item.isActive) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val subtitle = buildAccountSubtitle(
        issuer = item.issuer,
        number = item.number,
        fallbackTypeLabel = stringResource(item.type.labelRes()),
        closedSuffix = if (item.isActive) null else stringResource(R.string.account_closed_label),
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            AccountTypeIconBadge(
                type = item.type,
                isActive = item.isActive,
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = formattedDate,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            val isAmountMuted = !item.isIncludeIntoTotals || !item.isActive
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = item.formattedPrimaryAmount,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = if (isAmountMuted) FontWeight.Medium else FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = amountColor(item.primaryAmountSign, muted = isAmountMuted),
                    maxLines = 1,
                    softWrap = false,
                )
                if (item.formattedSecondaryAmount != null && item.secondaryAmountSign != null) {
                    Text(
                        text = item.formattedSecondaryAmount,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        color = amountColor(item.secondaryAmountSign, muted = isAmountMuted),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }

        if (item.creditLimitProgress != null) {
            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { item.creditLimitProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 64.dp)
                    .height(4.dp)
                    .clip(CircleShape),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                strokeCap = StrokeCap.Round,
                drawStopIndicator = {},
            )
        }
    }
}

@Composable
private fun AccountTypeIconBadge(
    type: AccountType,
    isActive: Boolean,
    modifier: Modifier = Modifier,
) {
    val containerColor = if (isActive) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val iconColor = if (isActive) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Box(modifier = modifier.size(48.dp)) {
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .size(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(containerColor)
                .alpha(if (isActive) 1f else 0.65f),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = type.icon(),
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(24.dp),
            )
        }

        if (!isActive) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(
                        width = 1.5.dp,
                        color = MaterialTheme.colorScheme.surface,
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(11.dp),
                )
            }
        }
    }
}

@Composable
private fun AccountTotalPill(
    total: AccountsTotalUiModel,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pillDescription = stringResource(R.string.account_total_content_description)
    Surface(
        onClick = onClick,
        modifier = modifier
            .defaultMinSize(minHeight = 56.dp)
            .semantics { contentDescription = pillDescription },
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
        border = BorderStroke(
            width = Dp.Hairline,
            color = MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                    text = stringResource(R.string.account_total_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                when (total) {
                    is AccountsTotalUiModel.Value -> {
                        Text(
                            text = total.formattedAmount,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum",
                            ),
                            color = amountColor(total.sign),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    is AccountsTotalUiModel.MissingRate -> {
                        Text(
                            text = stringResource(R.string.account_total_not_available),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 1,
                        )
                    }
                }
            }

            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun EmptyAccountsState(
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Default.AccountBalanceWallet,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(32.dp),
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.account_empty_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.account_empty_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun amountColor(sign: AmountSign, muted: Boolean = false): Color = when (sign) {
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

internal fun buildAccountSubtitle(
    issuer: String?,
    number: String?,
    fallbackTypeLabel: String,
    closedSuffix: String? = null,
): String {
    val base = buildString {
        val trimmedIssuer = issuer?.trim().orEmpty()
        val trimmedNumber = number?.trim().orEmpty()
        if (trimmedIssuer.isNotEmpty()) {
            append(trimmedIssuer)
        }
        if (trimmedNumber.isNotEmpty()) {
            if (isNotEmpty()) append(' ')
            append('#').append(trimmedNumber)
        }
        if (isEmpty()) {
            append(fallbackTypeLabel)
        }
    }
    return if (closedSuffix != null) "$base · $closedSuffix" else base
}

private fun formatAccountDate(instant: Instant, formatter: DateTimeFormatter): String {
    val javaInstant = java.time.Instant.ofEpochMilli(instant.toEpochMilliseconds())
    return formatter.format(javaInstant)
}

private fun AccountType.icon(): ImageVector = when (this) {
    AccountType.CASH -> Icons.Default.Payments
    AccountType.BANK -> Icons.Default.AccountBalance
    AccountType.DEBIT_CARD -> Icons.Default.CreditCard
    AccountType.CREDIT_CARD -> Icons.Default.CreditCard
    AccountType.ELECTRONIC -> Icons.Default.Contactless
    AccountType.ASSET -> Icons.Default.Savings
    AccountType.LIABILITY -> Icons.Default.RequestQuote
    AccountType.OTHER -> Icons.Default.AccountBalanceWallet
}

@StringRes
private fun AccountType.labelRes(): Int = when (this) {
    AccountType.CASH -> R.string.account_type_cash
    AccountType.BANK -> R.string.account_type_bank
    AccountType.DEBIT_CARD -> R.string.account_type_debit_card
    AccountType.CREDIT_CARD -> R.string.account_type_credit_card
    AccountType.ELECTRONIC -> R.string.account_type_electronic
    AccountType.ASSET -> R.string.account_type_asset
    AccountType.LIABILITY -> R.string.account_type_liability
    AccountType.OTHER -> R.string.account_type_other
}

private val previewAccountsState = AccountListUiState(
    isLoading = false,
    accounts = listOf(
        AccountListItemUiModel(
            id = AccountId(1),
            title = "Wallet",
            type = AccountType.CASH,
            cardIssuer = null,
            issuer = null,
            number = null,
            isActive = true,
            isIncludeIntoTotals = true,
            displayDate = Instant.fromEpochMilliseconds(1763683200000L),
            formattedPrimaryAmount = "245.50 €",
            primaryAmountSign = AmountSign.POSITIVE,
        ),
        AccountListItemUiModel(
            id = AccountId(2),
            title = "Main Checking",
            type = AccountType.BANK,
            cardIssuer = null,
            issuer = "Demo Bank",
            number = "4821",
            isActive = true,
            isIncludeIntoTotals = true,
            displayDate = Instant.fromEpochMilliseconds(1763596800000L),
            formattedPrimaryAmount = "4,820.00 €",
            primaryAmountSign = AmountSign.POSITIVE,
        ),
        AccountListItemUiModel(
            id = AccountId(3),
            title = "Travel Credit Card",
            type = AccountType.CREDIT_CARD,
            cardIssuer = "VISA",
            issuer = "Demo Bank",
            number = "9012",
            isActive = true,
            isIncludeIntoTotals = true,
            displayDate = Instant.fromEpochMilliseconds(1763510400000L),
            formattedPrimaryAmount = "1,650.00 €",
            primaryAmountSign = AmountSign.POSITIVE,
            formattedSecondaryAmount = "-350.00 €",
            secondaryAmountSign = AmountSign.NEGATIVE,
            creditLimitProgress = 0.825f,
        ),
        AccountListItemUiModel(
            id = AccountId(4),
            title = "Emergency Reserve",
            type = AccountType.ASSET,
            cardIssuer = null,
            issuer = "Demo Bank",
            number = null,
            isActive = true,
            isIncludeIntoTotals = false,
            displayDate = Instant.fromEpochMilliseconds(1763424000000L),
            formattedPrimaryAmount = "2,500.00 €",
            primaryAmountSign = AmountSign.POSITIVE,
        ),
        AccountListItemUiModel(
            id = AccountId(5),
            title = "Online Wallet",
            type = AccountType.ELECTRONIC,
            cardIssuer = "PAYPAL",
            issuer = "PayPal",
            number = null,
            isActive = true,
            isIncludeIntoTotals = true,
            displayDate = Instant.fromEpochMilliseconds(1763424000000L),
            formattedPrimaryAmount = "$0.00",
            primaryAmountSign = AmountSign.ZERO,
        ),
        AccountListItemUiModel(
            id = AccountId(6),
            title = "Old Savings Account",
            type = AccountType.ASSET,
            cardIssuer = null,
            issuer = "Archive Bank",
            number = null,
            isActive = false,
            isIncludeIntoTotals = false,
            displayDate = Instant.fromEpochMilliseconds(1700000000000L),
            formattedPrimaryAmount = "0.00 €",
            primaryAmountSign = AmountSign.ZERO,
        ),
    ),
    total = AccountsTotalUiModel.Value(
        formattedAmount = "4,715.50 €",
        sign = AmountSign.POSITIVE,
    ),
)

@Preview(name = "Account List Light", showBackground = true)
@Composable
private fun AccountScreenLightPreview() {
    FintozziTheme(darkTheme = false, dynamicColor = false) {
        Surface {
            AccountScreenContent(
                uiState = previewAccountsState,
                onAccountClick = {},
                onCreateAccountClick = {},
                onTotalClick = {},
            )
        }
    }
}

@Preview(name = "Account List Dark", showBackground = true)
@Composable
private fun AccountScreenDarkPreview() {
    FintozziTheme(darkTheme = true, dynamicColor = false) {
        Surface {
            AccountScreenContent(
                uiState = previewAccountsState,
                onAccountClick = {},
                onCreateAccountClick = {},
                onTotalClick = {},
            )
        }
    }
}

@Preview(name = "Account List Empty", showBackground = true)
@Composable
private fun AccountScreenEmptyPreview() {
    FintozziTheme(darkTheme = false, dynamicColor = false) {
        Surface {
            AccountScreenContent(
                uiState = AccountListUiState(isLoading = false),
                onAccountClick = {},
                onCreateAccountClick = {},
                onTotalClick = {},
            )
        }
    }
}
