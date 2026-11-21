package dev.jmakovicka.fintozzi.ui.account.impl

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoDelete
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.AccountType
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import kotlin.time.Instant

internal enum class AccountQuickAction {
    NEW_TRANSACTION,
    NEW_TRANSFER,
    UPDATE_BALANCE,
    BLOTTER,
    EDIT,
    TOGGLE_ACTIVE,
    PURGE_OLD_TRANSACTIONS,
    DELETE,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AccountActionsBottomSheet(
    account: AccountListItemUiModel,
    onDismiss: () -> Unit,
    onActionClick: (AccountQuickAction) -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        AccountActionsSheetContent(
            account = account,
            onActionClick = onActionClick,
        )
    }
}

@Composable
internal fun AccountActionsSheetContent(
    account: AccountListItemUiModel,
    onActionClick: (AccountQuickAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val subtitle = buildAccountSubtitle(
        issuer = account.issuer,
        number = account.number,
        fallbackTypeLabel = stringResource(account.type.labelRes()),
        closedSuffix = if (account.isActive) null else stringResource(R.string.account_closed_label),
    )
    val isAmountMuted = !account.isIncludeIntoTotals || !account.isActive

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(bottom = 16.dp),
    ) {
        // Account summary header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AccountTypeIconBadge(
                    type = account.type,
                    isActive = account.isActive,
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = account.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = account.formattedPrimaryAmount,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = if (isAmountMuted) FontWeight.Medium else FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = amountColor(account.primaryAmountSign, muted = isAmountMuted),
                        maxLines = 1,
                        softWrap = false,
                    )
                    if (account.currencyName != null) {
                        Text(
                            text = account.currencyName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.End,
                        )
                    }
                }
            }

            if (account.note != null) {
                Text(
                    text = account.note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 8.dp),
            thickness = Dp.Hairline,
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        if (account.isActive) {
            AccountActionItem(
                labelRes = R.string.account_action_new_transaction,
                icon = Icons.Default.Add,
                onClick = { onActionClick(AccountQuickAction.NEW_TRANSACTION) },
            )
            AccountActionItem(
                labelRes = R.string.account_action_new_transfer,
                icon = Icons.Default.SwapHoriz,
                onClick = { onActionClick(AccountQuickAction.NEW_TRANSFER) },
            )
            AccountActionItem(
                labelRes = R.string.account_action_update_balance,
                icon = Icons.Default.Calculate,
                onClick = { onActionClick(AccountQuickAction.UPDATE_BALANCE) },
            )
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 4.dp),
                thickness = Dp.Hairline,
                color = MaterialTheme.colorScheme.outlineVariant,
            )
        }

        AccountActionItem(
            labelRes = R.string.account_action_blotter,
            icon = Icons.Default.Receipt,
            onClick = { onActionClick(AccountQuickAction.BLOTTER) },
        )
        AccountActionItem(
            labelRes = R.string.account_action_edit,
            icon = Icons.Default.Edit,
            onClick = { onActionClick(AccountQuickAction.EDIT) },
        )
        AccountActionItem(
            labelRes = if (account.isActive) {
                R.string.account_action_close
            } else {
                R.string.account_action_reopen
            },
            icon = if (account.isActive) Icons.Default.Lock else Icons.Default.LockOpen,
            onClick = { onActionClick(AccountQuickAction.TOGGLE_ACTIVE) },
        )

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 4.dp),
            thickness = Dp.Hairline,
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        AccountActionItem(
            labelRes = R.string.account_action_purge,
            icon = Icons.Default.AutoDelete,
            onClick = { onActionClick(AccountQuickAction.PURGE_OLD_TRANSACTIONS) },
        )
        AccountActionItem(
            labelRes = R.string.account_action_delete,
            icon = Icons.Default.Delete,
            isDestructive = true,
            onClick = { onActionClick(AccountQuickAction.DELETE) },
        )
    }
}

@Composable
private fun AccountActionItem(
    @StringRes labelRes: Int,
    icon: ImageVector,
    onClick: () -> Unit,
    isDestructive: Boolean = false,
) {
    val contentColor = if (isDestructive) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val iconTint = if (isDestructive) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    ListItem(
        onClick = onClick,
        leadingContent = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    ) {
        Text(
            text = stringResource(labelRes),
            color = contentColor,
        )
    }
}

@Preview(name = "Account Actions Sheet Light", showBackground = true)
@Composable
private fun AccountActionsSheetPreview() {
    FintozziTheme(darkTheme = false, dynamicColor = false) {
        Surface {
            AccountActionsSheetContent(
                account = AccountListItemUiModel(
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
                    currencyName = "Euro",
                    note = "Primary household account for salary and monthly bills",
                ),
                onActionClick = {},
            )
        }
    }
}

@Preview(name = "Account Actions Sheet No Note", showBackground = true)
@Composable
private fun AccountActionsSheetNoNotePreview() {
    FintozziTheme(darkTheme = false, dynamicColor = false) {
        Surface {
            AccountActionsSheetContent(
                account = AccountListItemUiModel(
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
                    currencyName = "Euro",
                ),
                onActionClick = {},
            )
        }
    }
}
