package dev.jmakovicka.fintozzi.ui.entities.impl

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.currency.CurrencySeparator
import dev.jmakovicka.fintozzi.data.format.MoneyFormatter
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.SymbolFormat
import dev.jmakovicka.fintozzi.ui.common.LabeledSwitchRow
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import java.math.BigDecimal

private val EDIT_PREVIEW_MAJOR_AMOUNT: BigDecimal = BigDecimal("1234.567")

@StringRes
private fun CurrencySeparator.labelRes(): Int = when (this) {
    CurrencySeparator.PERIOD -> R.string.currency_separator_period
    CurrencySeparator.COMMA -> R.string.currency_separator_comma
    CurrencySeparator.SPACE -> R.string.currency_separator_space
    CurrencySeparator.NONE -> R.string.currency_separator_none
}

private fun SymbolFormat.sampleLabel(symbol: String): String {
    val s = symbol.trim().ifEmpty { "$" }
    return when (this) {
        SymbolFormat.RIGHT_SPACE -> "1 $s"
        SymbolFormat.RIGHT -> "1$s"
        SymbolFormat.LEFT_SPACE -> "$s 1"
        SymbolFormat.LEFT -> "${s}1"
    }
}

@Composable
internal fun CurrencyEditScreen(
    viewModel: CurrencyEditViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(uiState.isSaved) {
        if (uiState.isSaved) {
            onNavigateBack()
        }
    }

    CurrencyEditScreenContent(
        uiState = uiState,
        onNavigateBack = onNavigateBack,
        onSaveClick = viewModel::save,
        onTitleChanged = viewModel::onTitleChanged,
        onCodeChanged = viewModel::onCodeChanged,
        onSymbolChanged = viewModel::onSymbolChanged,
        onDecimalsSelected = viewModel::onDecimalsSelected,
        onDecimalSeparatorSelected = viewModel::onDecimalSeparatorSelected,
        onGroupSeparatorSelected = viewModel::onGroupSeparatorSelected,
        onSymbolFormatSelected = viewModel::onSymbolFormatSelected,
        onIsDefaultChanged = viewModel::onIsDefaultChanged,
        onConfirmPrecisionDecrease = viewModel::onConfirmPrecisionDecrease,
        onDismissPrecisionDecrease = viewModel::onDismissPrecisionDecreaseConfirm,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CurrencyEditScreenContent(
    uiState: CurrencyEditUiState,
    onNavigateBack: () -> Unit,
    onSaveClick: () -> Unit,
    onTitleChanged: (String) -> Unit,
    onCodeChanged: (String) -> Unit,
    onSymbolChanged: (String) -> Unit,
    onDecimalsSelected: (Int) -> Unit,
    onDecimalSeparatorSelected: (CurrencySeparator) -> Unit,
    onGroupSeparatorSelected: (CurrencySeparator) -> Unit,
    onSymbolFormatSelected: (SymbolFormat) -> Unit,
    onIsDefaultChanged: (Boolean) -> Unit,
    onConfirmPrecisionDecrease: () -> Unit,
    onDismissPrecisionDecrease: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalLocale.current.platformLocale
    val formattedPreview = remember(
        uiState.symbol,
        uiState.decimals,
        uiState.decimalSeparator,
        uiState.groupSeparator,
        uiState.symbolFormat,
        locale,
    ) {
        MoneyFormatter.formatMajorUnits(
            majorUnits = EDIT_PREVIEW_MAJOR_AMOUNT,
            currency = uiState.toPreviewCurrency(),
            locale = locale,
        )
    }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            navigationIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.action_close),
                    )
                }
            },
            title = {
                Text(
                    text = stringResource(
                        if (uiState.isEditing) {
                            R.string.currency_edit_title
                        } else {
                            R.string.currency_edit_new_title
                        },
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            actions = {
                TextButton(
                    onClick = onSaveClick,
                    enabled = !uiState.isLoading && !uiState.isSaving,
                ) {
                    Text(text = stringResource(R.string.currency_edit_save))
                }
            },
            windowInsets = WindowInsets(0),
        )

        HorizontalDivider(
            thickness = Dp.Hairline,
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        if (uiState.isLoading) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        } else {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Live formatting preview card
                OutlinedCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.currency_edit_preview_label),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = formattedPreview,
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontFeatureSettings = "tnum",
                            ),
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (uiState.saveErrorResId != null) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                    ) {
                        Text(
                            text = stringResource(uiState.saveErrorResId),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                }

                // Name
                OutlinedTextField(
                    value = uiState.title,
                    onValueChange = onTitleChanged,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    label = { Text(stringResource(R.string.currency_edit_name_label)) },
                    placeholder = { Text(stringResource(R.string.currency_edit_name_placeholder)) },
                    isError = uiState.showTitleError,
                    supportingText = if (uiState.showTitleError) {
                        { Text(stringResource(R.string.currency_edit_name_error)) }
                    } else {
                        null
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Next,
                    ),
                )

                // ISO Code + Symbol row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedTextField(
                        value = uiState.code,
                        onValueChange = onCodeChanged,
                        modifier = Modifier.weight(1f),
                        label = { Text(stringResource(R.string.currency_edit_code_label)) },
                        placeholder = { Text(stringResource(R.string.currency_edit_code_placeholder)) },
                        isError = uiState.showCodeError,
                        supportingText = if (uiState.showCodeError) {
                            { Text(stringResource(R.string.currency_edit_code_error)) }
                        } else {
                            null
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters,
                            imeAction = ImeAction.Next,
                        ),
                    )

                    OutlinedTextField(
                        value = uiState.symbol,
                        onValueChange = onSymbolChanged,
                        modifier = Modifier.weight(1f),
                        label = { Text(stringResource(R.string.currency_edit_symbol_label)) },
                        placeholder = { Text(stringResource(R.string.currency_edit_symbol_placeholder)) },
                        isError = uiState.showSymbolError,
                        supportingText = if (uiState.showSymbolError) {
                            { Text(stringResource(R.string.currency_edit_symbol_error)) }
                        } else {
                            null
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    )
                }

                // Decimals selector (0..MAX_DECIMALS)
                val decimalChoices = remember { (0..Currency.MAX_DECIMALS).toList() }
                SegmentedOptionSection(
                    label = stringResource(R.string.currency_edit_decimals_label),
                    modifier = Modifier.padding(horizontal = 16.dp),
                ) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        decimalChoices.forEachIndexed { index, value ->
                            SegmentedButton(
                                selected = uiState.decimals == value,
                                onClick = { onDecimalsSelected(value) },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = decimalChoices.size,
                                ),
                                icon = {},
                            ) {
                                Text(text = value.toString(), maxLines = 1)
                            }
                        }
                    }
                }

                // Decimal separator
                val decimalSeparators = CurrencySeparator.decimalOptions
                SegmentedOptionSection(
                    label = stringResource(R.string.currency_edit_decimal_separator_label),
                    modifier = Modifier.padding(horizontal = 16.dp),
                ) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        decimalSeparators.forEachIndexed { index, sep ->
                            SegmentedButton(
                                selected = uiState.decimalSeparator == sep,
                                onClick = { onDecimalSeparatorSelected(sep) },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = decimalSeparators.size,
                                ),
                                icon = {},
                            ) {
                                Text(text = stringResource(sep.labelRes()), maxLines = 1)
                            }
                        }
                    }
                }

                // Group separator
                val groupSeparators = CurrencySeparator.groupOptions
                SegmentedOptionSection(
                    label = stringResource(R.string.currency_edit_group_separator_label),
                    modifier = Modifier.padding(horizontal = 16.dp),
                ) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        groupSeparators.forEachIndexed { index, sep ->
                            SegmentedButton(
                                selected = uiState.groupSeparator == sep,
                                onClick = { onGroupSeparatorSelected(sep) },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = groupSeparators.size,
                                ),
                                icon = {},
                            ) {
                                Text(text = stringResource(sep.labelRes()), maxLines = 1)
                            }
                        }
                    }
                }

                // Symbol format
                val symbolFormats = SymbolFormat.entries
                SegmentedOptionSection(
                    label = stringResource(R.string.currency_edit_symbol_format_label),
                    modifier = Modifier.padding(horizontal = 16.dp),
                ) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        symbolFormats.forEachIndexed { index, format ->
                            SegmentedButton(
                                selected = uiState.symbolFormat == format,
                                onClick = { onSymbolFormatSelected(format) },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = symbolFormats.size,
                                ),
                                icon = {},
                            ) {
                                Text(
                                    text = format.sampleLabel(uiState.symbol),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(
                    thickness = Dp.Hairline,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )

                // Home / default currency toggle
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(Dp.Hairline, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    LabeledSwitchRow(
                        title = stringResource(R.string.currency_edit_is_default_title),
                        summary = stringResource(R.string.currency_edit_is_default_subtitle),
                        checked = uiState.isDefault,
                        onCheckedChange = onIsDefaultChanged,
                        enabled = !uiState.isDefaultLocked,
                    )
                }
            }
        }
    }

    if (uiState.showPrecisionDecreaseConfirm && uiState.initialDecimals != null) {
        AlertDialog(
            onDismissRequest = onDismissPrecisionDecrease,
            title = {
                Text(text = stringResource(R.string.currency_edit_precision_decrease_title))
            },
            text = {
                Text(
                    text = stringResource(
                        R.string.currency_edit_precision_decrease_message,
                        uiState.initialDecimals,
                        uiState.decimals,
                    ),
                )
            },
            confirmButton = {
                TextButton(onClick = onConfirmPrecisionDecrease) {
                    Text(text = stringResource(R.string.currency_edit_precision_decrease_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissPrecisionDecrease) {
                    Text(text = stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun SegmentedOptionSection(
    label: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        content()
    }
}

@Preview(showBackground = true)
@Composable
private fun CurrencyEditScreenPreview() {
    FintozziTheme {
        Surface {
            CurrencyEditScreenContent(
                uiState = CurrencyEditUiState(
                    isLoading = false,
                    isEditing = true,
                    title = "Czech koruna",
                    code = "CZK",
                    symbol = "Kč",
                    decimals = 2,
                    decimalSeparator = CurrencySeparator.COMMA,
                    groupSeparator = CurrencySeparator.SPACE,
                    symbolFormat = SymbolFormat.RIGHT_SPACE,
                    isDefault = true,
                ),
                onNavigateBack = {},
                onSaveClick = {},
                onTitleChanged = {},
                onCodeChanged = {},
                onSymbolChanged = {},
                onDecimalsSelected = {},
                onDecimalSeparatorSelected = {},
                onGroupSeparatorSelected = {},
                onSymbolFormatSelected = {},
                onIsDefaultChanged = {},
                onConfirmPrecisionDecrease = {},
                onDismissPrecisionDecrease = {},
            )
        }
    }
}
