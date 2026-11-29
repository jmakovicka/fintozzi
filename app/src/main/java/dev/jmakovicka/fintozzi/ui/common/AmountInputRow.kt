package dev.jmakovicka.fintozzi.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.format.MoneyFormatter
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.ui.theme.LocalFintozziColors
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Shared monetary amount input row with tabular figures (`tnum`), optional sign toggle (`+` / `-`),
 * and optional inline [CalculatorBottomSheet] button.
 */
@Composable
fun AmountInputRow(
    label: String,
    amountText: String,
    onAmountChanged: (String) -> Unit,
    modifier: Modifier = Modifier,
    currency: Currency? = null,
    placeholder: String = MoneyFormatter.formatEditableAmount(
        amount = Amount.ZERO,
        decimals = currency?.decimals,
    ),
    currencySymbol: String = currency?.symbol.orEmpty(),
    isError: Boolean = false,
    supportingText: String? = null,
    showSignToggle: Boolean = false,
    isNegative: Boolean = false,
    onSignChanged: ((Boolean) -> Unit)? = null,
    positiveSignContentDescription: String? = null,
    negativeSignContentDescription: String? = null,
    showCalculator: Boolean = true,
    calculatorAbsoluteResult: Boolean = false,
    imeAction: ImeAction = ImeAction.Next,
) {
    val effectiveDecimals = Currency.clampDecimals(currency?.decimals ?: Currency.MAX_DECIMALS)
    val focusManager = LocalFocusManager.current
    var showCalculatorSheet by remember { mutableStateOf(false) }
    val amountTextStyle = MaterialTheme.typography.bodyLarge.let { base ->
        base.copy(
            fontSize = base.fontSize * 1.5f,
            lineHeight = base.lineHeight * 1.5f,
            fontFeatureSettings = "tnum",
        )
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (showSignToggle && onSignChanged != null) {
            val signTint = if (isNegative) {
                LocalFintozziColors.current.negativeAmount
            } else {
                LocalFintozziColors.current.positiveAmount
            }
            FilledTonalIconButton(
                onClick = { onSignChanged(!isNegative) },
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    contentColor = signTint,
                ),
                modifier = Modifier
                    .padding(top = 14.dp)
                    .size(48.dp),
            ) {
                Icon(
                    imageVector = if (isNegative) Icons.Default.Remove else Icons.Default.Add,
                    contentDescription = if (isNegative) {
                        negativeSignContentDescription ?: stringResource(R.string.transaction_edit_amount_expense)
                    } else {
                        positiveSignContentDescription ?: stringResource(R.string.transaction_edit_amount_income)
                    },
                )
            }
        }

        OutlinedTextField(
            value = amountText,
            onValueChange = onAmountChanged,
            label = { Text(label) },
            placeholder = { Text(text = placeholder, style = amountTextStyle) },
            suffix = if (currencySymbol.isNotEmpty()) {
                { Text(text = currencySymbol, style = amountTextStyle) }
            } else {
                null
            },
            textStyle = amountTextStyle,
            singleLine = true,
            isError = isError,
            supportingText = supportingText?.let { text -> { Text(text) } },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Decimal,
                imeAction = imeAction,
            ),
            modifier = Modifier.weight(1f),
        )

        if (showCalculator) {
            FilledTonalIconButton(
                onClick = {
                    focusManager.clearFocus()
                    showCalculatorSheet = true
                },
                modifier = Modifier
                    .padding(top = 14.dp)
                    .size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Calculate,
                    contentDescription = stringResource(R.string.transaction_edit_calculator),
                )
            }
        }
    }

    if (showCalculator && showCalculatorSheet) {
        CalculatorBottomSheet(
            initialValue = amountText,
            title = label,
            maxDecimals = effectiveDecimals,
            onConfirm = { result ->
                val adjusted = if (calculatorAbsoluteResult) result.abs() else result
                val scaled = adjusted.setScale(effectiveDecimals, RoundingMode.HALF_UP)
                val formatted = if (scaled.compareTo(BigDecimal.ZERO) == 0) {
                    BigDecimal.ZERO.setScale(effectiveDecimals, RoundingMode.UNNECESSARY)
                        .toPlainString()
                } else {
                    scaled.toPlainString()
                }
                onAmountChanged(formatted)
            },
            onDismiss = { showCalculatorSheet = false },
        )
    }
}
