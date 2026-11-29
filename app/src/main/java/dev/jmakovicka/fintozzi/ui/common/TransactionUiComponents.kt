package dev.jmakovicka.fintozzi.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import dev.jmakovicka.fintozzi.ui.theme.LocalFintozziColors
import dev.jmakovicka.fintozzi.ui.theme.increaseFontSize

enum class TransactionEntryKind {
    INCOME,
    EXPENSE,
    TRANSFER,
    SPLIT,
    NEUTRAL;

    fun icon(): ImageVector? = when (this) {
        INCOME -> Icons.Default.ArrowUpward
        EXPENSE -> Icons.Default.ArrowDownward
        TRANSFER -> Icons.Default.SwapHoriz
        SPLIT -> Icons.AutoMirrored.Filled.CallSplit
        NEUTRAL -> null
    }

    @Composable
    fun iconColor(): Color = when (this) {
        INCOME -> LocalFintozziColors.current.positiveAmount
        EXPENSE -> LocalFintozziColors.current.negativeAmount
        TRANSFER -> LocalFintozziColors.current.transferAmount
        SPLIT -> LocalFintozziColors.current.splitIndicator
        NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    companion object {
        fun of(
            isTransfer: Boolean,
            isSplitParent: Boolean,
            fromAmount: Amount,
            categoryType: CategoryType? = null,
        ): TransactionEntryKind = when {
            isTransfer -> TRANSFER
            isSplitParent -> SPLIT
            fromAmount.isPositive -> INCOME
            fromAmount.isNegative -> EXPENSE
            categoryType == CategoryType.INCOME -> INCOME
            categoryType == CategoryType.EXPENSE -> EXPENSE
            else -> NEUTRAL
        }
    }
}

@Composable
fun TransactionKindIconBadge(
    kind: TransactionEntryKind,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    iconSize: Dp = 20.dp,
) {
    val icon = kind.icon() ?: Icons.AutoMirrored.Filled.ReceiptLong
    Box(
        modifier = modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = kind.iconColor(),
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
fun TransactionInfoDetailRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    trailingAmount: String? = null,
    trailingAmountColor: Color = MaterialTheme.colorScheme.onSurface,
    isTabularValue: Boolean = false,
    maxValueLines: Int = 2,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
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
                color = valueColor,
                textAlign = TextAlign.End,
                modifier = if (trailingAmount != null) Modifier.weight(1f, fill = false) else Modifier,
                maxLines = maxValueLines,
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
