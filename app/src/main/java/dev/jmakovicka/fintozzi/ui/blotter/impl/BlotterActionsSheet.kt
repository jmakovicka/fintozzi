package dev.jmakovicka.fintozzi.ui.blotter.impl

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Edit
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import dev.jmakovicka.fintozzi.ui.theme.LocalFintozziColors
import dev.jmakovicka.fintozzi.ui.theme.increaseFontSize
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.time.Instant

internal enum class BlotterQuickAction {
    EDIT,
    DUPLICATE,
    SAVE_AS_TEMPLATE,
    CLEAR,
    RECONCILE,
    DELETE,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BlotterActionsBottomSheet(
    transaction: BlotterTransactionInfoUiModel,
    now: Instant,
    onDismiss: () -> Unit,
    onActionClick: (BlotterQuickAction) -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        BlotterActionsSheetContent(
            transaction = transaction,
            now = now,
            onActionClick = onActionClick,
        )
    }
}

@Composable
internal fun BlotterActionsSheetContent(
    transaction: BlotterTransactionInfoUiModel,
    now: Instant,
    onActionClick: (BlotterQuickAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalLocale.current.platformLocale
    val dateTimeFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withLocale(locale)
            .withZone(ZoneId.systemDefault())
    }
    val formattedDateTime = formatBlotterDateTime(transaction.datetime, dateTimeFormatter)
    val isFuture = transaction.datetime > now

    val headline = when (transaction.kind) {
        BlotterEntryKind.TRANSFER -> stringResource(R.string.blotter_transfer)
        BlotterEntryKind.SPLIT -> stringResource(R.string.blotter_split_transaction)
        else -> transaction.headerTitle ?: stringResource(R.string.blotter_transaction)
    }

    val hasDetailRows = transaction.fromAccountTitle != null ||
        transaction.toAccountTitle != null ||
        transaction.formattedOriginalAmount != null ||
        transaction.payeeTitle != null ||
        transaction.categoryTitle != null ||
        transaction.projectTitle != null ||
        transaction.locationDisplay != null ||
        transaction.attributes.isNotEmpty() ||
        transaction.splits.isNotEmpty()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(bottom = 16.dp),
    ) {
        // Transaction info header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BlotterKindIconBadge(kind = transaction.kind)

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = headline,
                        style = MaterialTheme.typography.titleMedium.increaseFontSize(),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = formattedDateTime,
                        style = MaterialTheme.typography.bodySmall.increaseFontSize().copy(
                            fontWeight = if (isFuture) FontWeight.Medium else FontWeight.Normal,
                        ),
                        color = if (isFuture) {
                            LocalFintozziColors.current.futureDate
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = transaction.formattedPrimaryAmount,
                        style = MaterialTheme.typography.titleMedium.increaseFontSize().copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = blotterAmountColor(transaction.amountTone),
                        maxLines = 1,
                        softWrap = false,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(blotterStatusColor(transaction.status)),
                        )
                        Text(
                            text = stringResource(transaction.status.labelRes()),
                            style = MaterialTheme.typography.bodySmall.increaseFontSize(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.End,
                        )
                    }
                }
            }

            if (hasDetailRows) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (transaction.kind == BlotterEntryKind.TRANSFER) {
                            transaction.fromAccountTitle?.let { accountTitle ->
                                TransactionInfoDetailRow(
                                    label = stringResource(R.string.blotter_info_account_from),
                                    value = accountTitle,
                                    trailingAmount = transaction.formattedFromAmount,
                                    trailingAmountColor = LocalFintozziColors.current.negativeAmount,
                                )
                            }
                            transaction.toAccountTitle?.let { accountTitle ->
                                TransactionInfoDetailRow(
                                    label = stringResource(R.string.blotter_info_account_to),
                                    value = accountTitle,
                                    trailingAmount = transaction.formattedToAmount,
                                    trailingAmountColor = LocalFintozziColors.current.positiveAmount,
                                )
                            }
                            transaction.payeeTitle?.let { payee ->
                                TransactionInfoDetailRow(
                                    label = stringResource(R.string.blotter_info_payee),
                                    value = payee,
                                )
                            }
                            transaction.categoryTitle?.let { category ->
                                TransactionInfoDetailRow(
                                    label = stringResource(R.string.blotter_info_category),
                                    value = category,
                                )
                            }
                        } else {
                            transaction.fromAccountTitle?.let { accountTitle ->
                                TransactionInfoDetailRow(
                                    label = stringResource(R.string.blotter_info_account),
                                    value = accountTitle,
                                )
                            }
                            transaction.formattedOriginalAmount?.let { originalAmount ->
                                TransactionInfoDetailRow(
                                    label = stringResource(R.string.blotter_info_original_amount),
                                    value = originalAmount,
                                    isTabularValue = true,
                                )
                            }
                            transaction.payeeTitle?.let { payee ->
                                TransactionInfoDetailRow(
                                    label = stringResource(R.string.blotter_info_payee),
                                    value = payee,
                                )
                            }
                        }

                        transaction.projectTitle?.let { project ->
                            TransactionInfoDetailRow(
                                label = stringResource(R.string.blotter_info_project),
                                value = project,
                            )
                        }

                        transaction.locationDisplay?.let { location ->
                            TransactionInfoDetailRow(
                                label = stringResource(R.string.blotter_info_location),
                                value = location,
                            )
                        }

                        transaction.attributes.forEach { attribute ->
                            val valueText = when (val attrValue = attribute.value) {
                                is AttributeDisplayValue.Text -> attrValue.text
                                is AttributeDisplayValue.BooleanFlag -> stringResource(
                                    if (attrValue.checked) {
                                        R.string.attribute_checkbox_yes
                                    } else {
                                        R.string.attribute_checkbox_no
                                    },
                                )
                            }
                            TransactionInfoDetailRow(
                                label = attribute.name,
                                value = valueText,
                            )
                        }

                        if (transaction.splits.isNotEmpty()) {
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 2.dp),
                                thickness = Dp.Hairline,
                                color = MaterialTheme.colorScheme.outlineVariant,
                            )
                            Text(
                                text = stringResource(R.string.blotter_info_splits),
                                style = MaterialTheme.typography.labelSmall.increaseFontSize(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            transaction.splits.forEach { split ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = split.label ?: stringResource(R.string.blotter_no_category),
                                        style = MaterialTheme.typography.bodySmall.increaseFontSize(),
                                        color = if (split.label != null) {
                                            MaterialTheme.colorScheme.onSurface
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.weight(1f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = split.formattedAmount,
                                        style = MaterialTheme.typography.bodySmall.increaseFontSize().copy(
                                            fontWeight = FontWeight.Medium,
                                            fontFeatureSettings = "tnum",
                                        ),
                                        color = blotterAmountColor(split.amountTone),
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (transaction.note != null) {
                Text(
                    text = transaction.note,
                    style = MaterialTheme.typography.bodySmall.increaseFontSize(),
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

        BlotterActionItem(
            labelRes = R.string.blotter_action_edit,
            icon = Icons.Default.Edit,
            onClick = { onActionClick(BlotterQuickAction.EDIT) },
        )
        BlotterActionItem(
            labelRes = R.string.blotter_action_duplicate,
            icon = Icons.Default.ContentCopy,
            onClick = { onActionClick(BlotterQuickAction.DUPLICATE) },
        )
        BlotterActionItem(
            labelRes = R.string.blotter_action_save_as_template,
            icon = Icons.Default.BookmarkAdd,
            onClick = { onActionClick(BlotterQuickAction.SAVE_AS_TEMPLATE) },
        )

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 4.dp),
            thickness = Dp.Hairline,
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        BlotterActionItem(
            labelRes = R.string.blotter_action_clear,
            icon = Icons.Default.Done,
            onClick = { onActionClick(BlotterQuickAction.CLEAR) },
        )
        BlotterActionItem(
            labelRes = R.string.blotter_action_reconcile,
            icon = Icons.Default.DoneAll,
            onClick = { onActionClick(BlotterQuickAction.RECONCILE) },
        )

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 4.dp),
            thickness = Dp.Hairline,
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        BlotterActionItem(
            labelRes = R.string.blotter_action_delete,
            icon = Icons.Default.Delete,
            isDestructive = true,
            onClick = { onActionClick(BlotterQuickAction.DELETE) },
        )
    }
}

@Composable
private fun BlotterKindIconBadge(
    kind: BlotterEntryKind,
    modifier: Modifier = Modifier,
) {
    val icon = kind.icon() ?: Icons.AutoMirrored.Filled.ReceiptLong
    Box(
        modifier = modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = entryKindIconColor(kind),
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun TransactionInfoDetailRow(
    label: String,
    value: String,
    trailingAmount: String? = null,
    trailingAmountColor: Color = MaterialTheme.colorScheme.onSurface,
    isTabularValue: Boolean = false,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.increaseFontSize(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall.increaseFontSize().copy(
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = if (isTabularValue) "tnum" else null,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.End,
                modifier = if (trailingAmount != null) Modifier.weight(1f, fill = false) else Modifier,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (trailingAmount != null) {
                Text(
                    text = trailingAmount,
                    style = MaterialTheme.typography.bodySmall.increaseFontSize().copy(
                        fontWeight = FontWeight.Medium,
                        fontFeatureSettings = "tnum",
                    ),
                    color = trailingAmountColor,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun BlotterActionItem(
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

private val previewActionsNow = Instant.fromEpochMilliseconds(1_763_700_000_000L)
private val previewExpenseDatetime = Instant.fromEpochMilliseconds(1_763_683_200_000L)
private val previewTransferDatetime = Instant.fromEpochMilliseconds(1_763_650_000_000L)
private val previewSplitDatetime = Instant.fromEpochMilliseconds(1_763_596_800_000L)

@Preview(name = "Blotter Actions Sheet (Expense)", showBackground = true)
@Composable
private fun BlotterActionsSheetExpensePreview() {
    FintozziTheme(darkTheme = false, dynamicColor = false) {
        Surface {
            BlotterActionsSheetContent(
                transaction = BlotterTransactionInfoUiModel(
                    id = TransactionId(6),
                    kind = BlotterEntryKind.EXPENSE,
                    status = TransactionStatus.CLEARED,
                    datetime = previewExpenseDatetime,
                    headerTitle = "Dining",
                    formattedPrimaryAmount = "-17.10 €",
                    amountTone = BlotterAmountTone.NEGATIVE,
                    formattedOriginalAmount = "-$18.50",
                    fromAccountTitle = "Travel Credit Card",
                    payeeTitle = "Airport Cafe",
                    projectTitle = "Autumn Trip",
                    locationDisplay = "Terminal 2 (Prague Airport)",
                    note = "Coffee and sandwich before boarding",
                    attributes = listOf(
                        BlotterTransactionAttributeUiModel(
                            name = "Reimbursable",
                            value = AttributeDisplayValue.BooleanFlag(true),
                        ),
                    ),
                ),
                now = previewActionsNow,
                onActionClick = {},
            )
        }
    }
}

@Preview(name = "Blotter Actions Sheet (Transfer)", showBackground = true)
@Composable
private fun BlotterActionsSheetTransferPreview() {
    FintozziTheme(darkTheme = false, dynamicColor = false) {
        Surface {
            BlotterActionsSheetContent(
                transaction = BlotterTransactionInfoUiModel(
                    id = TransactionId(3),
                    kind = BlotterEntryKind.TRANSFER,
                    status = TransactionStatus.RECONCILED,
                    datetime = previewTransferDatetime,
                    headerTitle = null,
                    formattedPrimaryAmount = "100.00 € » $108.50",
                    amountTone = BlotterAmountTone.TRANSFER,
                    fromAccountTitle = "Main Checking",
                    formattedFromAmount = "-100.00 €",
                    toAccountTitle = "USD Travel Card",
                    formattedToAmount = "+$108.50",
                    note = "Top up before conference",
                ),
                now = previewActionsNow,
                onActionClick = {},
            )
        }
    }
}

@Preview(name = "Blotter Actions Sheet (Split)", showBackground = true)
@Composable
private fun BlotterActionsSheetSplitPreview() {
    FintozziTheme(darkTheme = false, dynamicColor = false) {
        Surface {
            BlotterActionsSheetContent(
                transaction = BlotterTransactionInfoUiModel(
                    id = TransactionId(4),
                    kind = BlotterEntryKind.SPLIT,
                    status = TransactionStatus.UNRECONCILED,
                    datetime = previewSplitDatetime,
                    headerTitle = null,
                    formattedPrimaryAmount = "-126.40 €",
                    amountTone = BlotterAmountTone.NEGATIVE,
                    fromAccountTitle = "Main Checking",
                    payeeTitle = "Superstore",
                    note = "Weekend shopping",
                    splits = listOf(
                        BlotterSplitInfoUiModel(
                            id = TransactionId(41),
                            label = "Groceries (Produce & dairy)",
                            formattedAmount = "-86.40 €",
                            amountTone = BlotterAmountTone.NEGATIVE,
                        ),
                        BlotterSplitInfoUiModel(
                            id = TransactionId(42),
                            label = "Household",
                            formattedAmount = "-20.00 €",
                            amountTone = BlotterAmountTone.NEGATIVE,
                        ),
                        BlotterSplitInfoUiModel(
                            id = TransactionId(43),
                            label = "Main Checking » Cash Wallet",
                            formattedAmount = "20.00 €",
                            amountTone = BlotterAmountTone.TRANSFER,
                        ),
                    ),
                ),
                now = previewActionsNow,
                onActionClick = {},
            )
        }
    }
}
