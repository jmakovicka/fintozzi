package dev.jmakovicka.fintozzi.ui.common

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import java.math.BigDecimal

/**
 * Reusable bottom sheet calculator using the Financisto 4x5 keypad layout and
 * simple left-to-right immediate execution (no operator precedence).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalculatorBottomSheet(
    initialValue: String,
    onConfirm: (BigDecimal) -> Unit,
    onDismiss: () -> Unit,
    title: String? = null,
    maxDecimals: Int = Currency.MAX_DECIMALS,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    var state by remember(initialValue, maxDecimals) {
        mutableStateOf(CalculatorState.fromInitialValue(initialValue, maxDecimals))
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        CalculatorSheetContent(
            state = state,
            title = title,
            onStateChange = { state = it },
            onCancel = onDismiss,
            onConfirm = {
                val evaluated = state.evaluateForConfirm()
                if (evaluated != null) {
                    onConfirm(evaluated)
                    onDismiss()
                } else {
                    state = state.copy(hasError = true)
                }
            },
        )
    }
}

@Composable
internal fun CalculatorSheetContent(
    state: CalculatorState,
    onStateChange: (CalculatorState) -> Unit,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
) {
    val haptic = LocalHapticFeedback.current
    val keyAction: (() -> CalculatorState) -> Unit = { transform ->
        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
        onStateChange(transform())
    }

    val digitContainer = MaterialTheme.colorScheme.surfaceContainerHigh
    val digitContent = MaterialTheme.colorScheme.onSurface
    val operatorContainer = MaterialTheme.colorScheme.secondaryContainer
    val operatorContent = MaterialTheme.colorScheme.onSecondaryContainer
    val clearContainer = MaterialTheme.colorScheme.errorContainer
    val clearContent = MaterialTheme.colorScheme.onErrorContainer
    val equalsContainer = MaterialTheme.colorScheme.primaryContainer
    val equalsContent = MaterialTheme.colorScheme.onPrimaryContainer

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
        if (!title.isNullOrBlank()) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }

        CalculatorDisplay(
            expressionText = state.expressionText,
            displayText = if (state.hasError) {
                stringResource(R.string.calculator_error)
            } else {
                state.display
            },
            isError = state.hasError,
        )

        Spacer(modifier = Modifier.height(2.dp))

        // Row 1: 7 8 9 + C
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CalcTextKey("7", digitContainer, digitContent) { keyAction { state.pressDigit('7') } }
            CalcTextKey("8", digitContainer, digitContent) { keyAction { state.pressDigit('8') } }
            CalcTextKey("9", digitContainer, digitContent) { keyAction { state.pressDigit('9') } }
            CalcTextKey(
                label = CalculatorOp.ADD.symbol,
                containerColor = operatorContainer,
                contentColor = operatorContent,
                contentDescription = stringResource(R.string.calculator_add),
            ) { keyAction { state.pressOperator(CalculatorOp.ADD) } }
            CalcTextKey(
                label = "C",
                containerColor = clearContainer,
                contentColor = clearContent,
                contentDescription = stringResource(R.string.calculator_clear),
                fontWeight = FontWeight.Bold,
            ) { keyAction { state.pressClear() } }
        }

        // Row 2: 4 5 6 - <
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CalcTextKey("4", digitContainer, digitContent) { keyAction { state.pressDigit('4') } }
            CalcTextKey("5", digitContainer, digitContent) { keyAction { state.pressDigit('5') } }
            CalcTextKey("6", digitContainer, digitContent) { keyAction { state.pressDigit('6') } }
            CalcTextKey(
                label = CalculatorOp.SUBTRACT.symbol,
                containerColor = operatorContainer,
                contentColor = operatorContent,
                contentDescription = stringResource(R.string.calculator_subtract),
            ) { keyAction { state.pressOperator(CalculatorOp.SUBTRACT) } }
            CalcBackspaceKey(
                containerColor = operatorContainer,
                contentColor = operatorContent,
            ) { keyAction { state.pressBackspace() } }
        }

        // Row 3: 1 2 3 * %
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CalcTextKey("1", digitContainer, digitContent) { keyAction { state.pressDigit('1') } }
            CalcTextKey("2", digitContainer, digitContent) { keyAction { state.pressDigit('2') } }
            CalcTextKey("3", digitContainer, digitContent) { keyAction { state.pressDigit('3') } }
            CalcTextKey(
                label = CalculatorOp.MULTIPLY.symbol,
                containerColor = operatorContainer,
                contentColor = operatorContent,
                contentDescription = stringResource(R.string.calculator_multiply),
            ) { keyAction { state.pressOperator(CalculatorOp.MULTIPLY) } }
            CalcTextKey(
                label = "%",
                containerColor = operatorContainer,
                contentColor = operatorContent,
                contentDescription = stringResource(R.string.calculator_percent),
            ) { keyAction { state.pressPercent() } }
        }

        // Row 4: 0 ± . / =
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CalcTextKey("0", digitContainer, digitContent) { keyAction { state.pressDigit('0') } }
            CalcTextKey(
                label = "±",
                containerColor = digitContainer,
                contentColor = digitContent,
                contentDescription = stringResource(R.string.calculator_toggle_sign),
            ) { keyAction { state.pressToggleSign() } }
            CalcTextKey(
                label = ".",
                containerColor = digitContainer,
                contentColor = digitContent,
                contentDescription = stringResource(R.string.calculator_decimal),
            ) { keyAction { state.pressDecimal() } }
            CalcTextKey(
                label = CalculatorOp.DIVIDE.symbol,
                containerColor = operatorContainer,
                contentColor = operatorContent,
                contentDescription = stringResource(R.string.calculator_divide),
            ) { keyAction { state.pressOperator(CalculatorOp.DIVIDE) } }
            CalcTextKey(
                label = "=",
                containerColor = equalsContainer,
                contentColor = equalsContent,
                contentDescription = stringResource(R.string.calculator_equals),
                fontWeight = FontWeight.Bold,
            ) { keyAction { state.pressEquals() } }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
            ) {
                Text(stringResource(R.string.transaction_edit_dialog_cancel))
            }
            Button(
                onClick = onConfirm,
                enabled = !state.hasError,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
            ) {
                Text(stringResource(R.string.action_ok))
            }
        }
        }
    }
}

@Composable
private fun CalculatorDisplay(
    expressionText: String,
    displayText: String,
    isError: Boolean,
) {
    val scrollState = rememberScrollState()
    LaunchedEffect(displayText) {
        scrollState.scrollTo(scrollState.maxValue)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = expressionText.ifEmpty { " " },
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(scrollState),
                horizontalArrangement = Arrangement.End,
            ) {
                Text(
                    text = displayText,
                    style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = "tnum"),
                    color = if (isError) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    softWrap = false,
                    textAlign = TextAlign.End,
                )
            }
        }
    }
}

@Composable
private fun RowScope.CalcTextKey(
    label: String,
    containerColor: Color,
    contentColor: Color,
    contentDescription: String? = null,
    fontWeight: FontWeight = FontWeight.Medium,
    onClick: () -> Unit,
) {
    FilledTonalButton(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(0.dp),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
        modifier = Modifier
            .weight(1f)
            .height(54.dp)
            .then(
                if (contentDescription != null) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                },
            ),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = fontWeight,
            maxLines = 1,
        )
    }
}

@Composable
private fun RowScope.CalcBackspaceKey(
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
) {
    FilledTonalButton(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(0.dp),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
        modifier = Modifier
            .weight(1f)
            .height(54.dp),
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.Backspace,
            contentDescription = stringResource(R.string.calculator_backspace),
            modifier = Modifier.size(22.dp),
        )
    }
}

@Preview(name = "Calculator Light", showBackground = true)
@Composable
private fun CalculatorSheetLightPreview() {
    FintozziTheme(darkTheme = false, dynamicColor = false) {
        Surface {
            CalculatorSheetContent(
                state = CalculatorState(
                    display = "12.5",
                    accumulator = BigDecimal("42.75"),
                    pendingOp = CalculatorOp.ADD,
                    resetOnNextDigit = false,
                ),
                title = "Amount (USD)",
                onStateChange = {},
                onCancel = {},
                onConfirm = {},
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}

@Preview(name = "Calculator Dark", showBackground = true)
@Composable
private fun CalculatorSheetDarkPreview() {
    FintozziTheme(darkTheme = true, dynamicColor = false) {
        Surface {
            CalculatorSheetContent(
                state = CalculatorState(
                    display = "1250.5",
                    accumulator = BigDecimal("250"),
                    pendingOp = CalculatorOp.MULTIPLY,
                    resetOnNextDigit = false,
                ),
                title = "Amount (EUR)",
                onStateChange = {},
                onCancel = {},
                onConfirm = {},
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}
