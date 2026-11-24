package dev.jmakovicka.fintozzi.ui.scheduled.impl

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
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.ui.common.ExpandedModalBottomSheet
import dev.jmakovicka.fintozzi.ui.common.SheetActionItem
import dev.jmakovicka.fintozzi.ui.common.amountColor
import dev.jmakovicka.fintozzi.ui.common.formatScheduledRecurrenceFull
import dev.jmakovicka.fintozzi.ui.common.indicatorColor
import dev.jmakovicka.fintozzi.ui.common.statusLabelRes
import dev.jmakovicka.fintozzi.ui.theme.LocalFintozziColors
import dev.jmakovicka.fintozzi.ui.theme.increaseFontSize
import java.time.Instant as JavaInstant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

internal enum class ScheduledQuickAction {
    EDIT,
    POST_NOW,
    DELETE,
}

@Composable
internal fun ScheduledActionsBottomSheet(
    details: ScheduledTransactionDetailsUiModel,
    onDismiss: () -> Unit,
    onActionClick: (ScheduledQuickAction) -> Unit,
) {
    ExpandedModalBottomSheet(onDismissRequest = onDismiss) {
        ScheduledActionsSheetContent(
            details = details,
            onActionClick = onActionClick,
        )
    }
}

@Composable
internal fun ScheduledActionsSheetContent(
    details: ScheduledTransactionDetailsUiModel,
    onActionClick: (ScheduledQuickAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalLocale.current.platformLocale
    val resources = LocalResources.current
    val dateTimeFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withLocale(locale)
            .withZone(ZoneId.systemDefault())
    }
    val nextOccurrenceText = remember(details.nextOccurrence, details.isUpcoming, dateTimeFormatter, resources) {
        val next = details.nextOccurrence
        if (next != null) {
            dateTimeFormatter.format(JavaInstant.ofEpochMilli(next.toEpochMilliseconds()))
        } else {
            resources.getString(R.string.scheduled_expired)
        }
    }
    val recurrenceSummary = remember(details.recurrence, resources, locale) {
        formatScheduledRecurrenceFull(
            recurrence = details.recurrence,
            resources = resources,
            locale = locale,
        )
    }

    val headline = when (details.kind) {
        ScheduledEntryKind.TRANSFER -> stringResource(R.string.blotter_transfer)
        ScheduledEntryKind.SPLIT -> stringResource(R.string.blotter_split_transaction)
        else -> details.headerTitle ?: stringResource(R.string.blotter_transaction)
    }

    val primaryAmountColor = if (details.isTransfer) {
        LocalFintozziColors.current.transferAmount
    } else {
        amountColor(details.amountSign)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(bottom = 16.dp),
    ) {
        // Header summary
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
                ScheduledKindIconBadge(kind = details.kind)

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
                        text = nextOccurrenceText,
                        style = MaterialTheme.typography.bodySmall.increaseFontSize().copy(
                            fontWeight = if (details.isUpcoming) FontWeight.Medium else FontWeight.Normal,
                        ),
                        color = if (details.isUpcoming) {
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
                        text = details.formattedPrimaryAmount,
                        style = MaterialTheme.typography.titleMedium.increaseFontSize().copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = primaryAmountColor,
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
                                .background(details.status.indicatorColor()),
                        )
                        Text(
                            text = stringResource(details.status.statusLabelRes()),
                            style = MaterialTheme.typography.labelSmall.increaseFontSize(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }

            // Details container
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
                    ScheduledDetailRow(
                        label = stringResource(R.string.scheduled_detail_recurrence),
                        value = recurrenceSummary,
                    )
                    ScheduledDetailRow(
                        label = stringResource(R.string.scheduled_detail_next_occurrence),
                        value = nextOccurrenceText,
                        valueColor = if (details.isUpcoming) {
                            LocalFintozziColors.current.futureDate
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    ScheduledDetailRow(
                        label = stringResource(R.string.scheduled_detail_notifications),
                        value = stringResource(
                            if (details.isNotificationsEnabled) {
                                R.string.scheduled_notifications_on
                            } else {
                                R.string.scheduled_notifications_off
                            },
                        ),
                    )
                    if (details.isTransfer) {
                        details.fromAccountTitle?.let { fromTitle ->
                            val value = details.formattedFromAmount?.let { "$fromTitle ($it)" } ?: fromTitle
                            ScheduledDetailRow(
                                label = stringResource(R.string.blotter_info_account_from),
                                value = value,
                            )
                        }
                        details.toAccountTitle?.let { toTitle ->
                            val value = details.formattedToAmount?.let { "$toTitle ($it)" } ?: toTitle
                            ScheduledDetailRow(
                                label = stringResource(R.string.blotter_info_account_to),
                                value = value,
                            )
                        }
                    } else {
                        details.fromAccountTitle?.let { accountTitle ->
                            ScheduledDetailRow(
                                label = stringResource(R.string.blotter_info_account),
                                value = accountTitle,
                            )
                        }
                    }
                    details.formattedOriginalAmount?.let { origAmount ->
                        ScheduledDetailRow(
                            label = stringResource(R.string.blotter_info_original_amount),
                            value = origAmount,
                        )
                    }
                    details.categoryTitle?.let { cat ->
                        ScheduledDetailRow(
                            label = stringResource(R.string.blotter_info_category),
                            value = cat,
                        )
                    }
                    details.payeeTitle?.let { payee ->
                        ScheduledDetailRow(
                            label = stringResource(R.string.blotter_info_payee),
                            value = payee,
                        )
                    }
                    details.projectTitle?.let { project ->
                        ScheduledDetailRow(
                            label = stringResource(R.string.blotter_info_project),
                            value = project,
                        )
                    }
                    details.note?.let { note ->
                        ScheduledDetailRow(
                            label = stringResource(R.string.blotter_info_note),
                            value = note,
                        )
                    }
                    if (details.splits.isNotEmpty()) {
                        HorizontalDivider(
                            thickness = Dp.Hairline,
                            color = MaterialTheme.colorScheme.outlineVariant,
                            modifier = Modifier.padding(vertical = 2.dp),
                        )
                        Text(
                            text = stringResource(R.string.blotter_info_splits),
                            style = MaterialTheme.typography.labelSmall.increaseFontSize(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        details.splits.forEach { split ->
                            val splitColor = if (split.isTransfer) {
                                LocalFintozziColors.current.transferAmount
                            } else {
                                amountColor(split.amountSign)
                            }
                            ScheduledDetailRow(
                                label = split.title.ifBlank { stringResource(R.string.blotter_no_category) },
                                value = split.formattedAmount,
                                valueColor = splitColor,
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider(
            thickness = Dp.Hairline,
            color = MaterialTheme.colorScheme.outlineVariant,
            modifier = Modifier.padding(vertical = 4.dp),
        )

        SheetActionItem(
            icon = Icons.Default.Edit,
            labelRes = R.string.blotter_action_edit,
            onClick = { onActionClick(ScheduledQuickAction.EDIT) },
        )
        SheetActionItem(
            icon = Icons.Default.PlayArrow,
            labelRes = R.string.scheduled_action_post_now,
            onClick = { onActionClick(ScheduledQuickAction.POST_NOW) },
        )

        HorizontalDivider(
            thickness = Dp.Hairline,
            color = MaterialTheme.colorScheme.outlineVariant,
            modifier = Modifier.padding(vertical = 4.dp),
        )

        SheetActionItem(
            icon = Icons.Default.Delete,
            labelRes = R.string.blotter_action_delete,
            isDestructive = true,
            onClick = { onActionClick(ScheduledQuickAction.DELETE) },
        )
    }
}

@Composable
private fun ScheduledKindIconBadge(kind: ScheduledEntryKind) {
    val colors = LocalFintozziColors.current
    val (icon, tint) = when (kind) {
        ScheduledEntryKind.INCOME -> Icons.Default.ArrowUpward to colors.positiveAmount
        ScheduledEntryKind.EXPENSE -> Icons.Default.ArrowDownward to colors.negativeAmount
        ScheduledEntryKind.TRANSFER -> Icons.Default.SwapHoriz to colors.transferAmount
        ScheduledEntryKind.SPLIT -> Icons.AutoMirrored.Filled.CallSplit to colors.splitIndicator
        ScheduledEntryKind.NEUTRAL -> Icons.AutoMirrored.Filled.ReceiptLong to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(tint.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun ScheduledDetailRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.increaseFontSize(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.42f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.increaseFontSize().copy(
                fontFeatureSettings = "tnum",
            ),
            color = valueColor,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.58f),
        )
    }
}
