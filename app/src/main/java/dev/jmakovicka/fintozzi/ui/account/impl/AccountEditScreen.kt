package dev.jmakovicka.fintozzi.ui.account.impl

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.format.MoneyFormatter
import dev.jmakovicka.fintozzi.db.entities.AccountType
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.ui.common.FuzzySearchMatcher
import dev.jmakovicka.fintozzi.ui.common.PickerSearchField
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import dev.jmakovicka.fintozzi.ui.theme.LocalFintozziColors

@Composable
internal fun AccountEditScreen(
    viewModel: AccountEditViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val resources = LocalResources.current

    LaunchedEffect(uiState.isSaved) {
        if (uiState.isSaved) {
            onNavigateBack()
        }
    }

    AccountEditScreenContent(
        uiState = uiState,
        onNavigateBack = onNavigateBack,
        onSaveClick = {
            viewModel.save { title ->
                resources.getString(R.string.account_opening_amount_note, title)
            }
        },
        onTypeSelected = viewModel::onTypeSelected,
        onTitleChanged = viewModel::onTitleChanged,
        onCurrencySelected = viewModel::onCurrencySelected,
        onIssuerChanged = viewModel::onIssuerChanged,
        onNumberChanged = viewModel::onNumberChanged,
        onLimitAmountChanged = viewModel::onLimitAmountChanged,
        onOpeningAmountChanged = viewModel::onOpeningAmountChanged,
        onOpeningAmountSignChanged = viewModel::onOpeningAmountSignChanged,
        onNoteChanged = viewModel::onNoteChanged,
        onSortOrderChanged = viewModel::onSortOrderChanged,
        onIncludeIntoTotalsChanged = viewModel::onIncludeIntoTotalsChanged,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AccountEditScreenContent(
    uiState: AccountEditUiState,
    onNavigateBack: () -> Unit,
    onSaveClick: () -> Unit,
    onTypeSelected: (AccountType) -> Unit,
    onTitleChanged: (String) -> Unit,
    onCurrencySelected: (CurrencyId) -> Unit,
    onIssuerChanged: (String) -> Unit,
    onNumberChanged: (String) -> Unit,
    onLimitAmountChanged: (String) -> Unit,
    onOpeningAmountChanged: (String) -> Unit,
    onOpeningAmountSignChanged: (Boolean) -> Unit,
    onNoteChanged: (String) -> Unit,
    onSortOrderChanged: (String) -> Unit,
    onIncludeIntoTotalsChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showTypePicker by remember { mutableStateOf(false) }
    var showCurrencyPicker by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()
    val isScrolled by remember(scrollState) {
        derivedStateOf { scrollState.canScrollBackward }
    }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    text = stringResource(
                        if (uiState.isEditMode) {
                            R.string.account_edit_title
                        } else {
                            R.string.account_edit_new_title
                        },
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            navigationIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.account_edit_close),
                    )
                }
            },
            actions = {
                TextButton(
                    onClick = onSaveClick,
                    enabled = !uiState.isLoading && !uiState.isSaving && !uiState.accountNotFound,
                ) {
                    Text(text = stringResource(R.string.account_edit_save))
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

        when {
            uiState.isLoading -> {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }
            uiState.accountNotFound -> {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.account_edit_not_found),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            else -> {
                val selectedCurrency = uiState.selectedCurrency
                val currencySymbol = selectedCurrency?.symbol.orEmpty()
                val amountPlaceholder = MoneyFormatter.formatEditableAmount(
                    amountMinorUnits = 0L,
                    decimals = selectedCurrency?.decimals,
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(scrollState)
                        .imePadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // Account type selector
                    SelectorField(
                        label = stringResource(R.string.account_edit_type_label),
                        value = stringResource(uiState.type.labelRes()),
                        onClick = { showTypePicker = true },
                        leadingContent = {
                            AccountTypeIconBadge(
                                type = uiState.type,
                                isActive = true,
                            )
                        },
                    )

                    // Account title
                    OutlinedTextField(
                        value = uiState.title,
                        onValueChange = onTitleChanged,
                        label = { Text(stringResource(R.string.account_edit_title_label)) },
                        singleLine = true,
                        isError = uiState.titleError,
                        supportingText = if (uiState.titleError) {
                            { Text(stringResource(R.string.account_edit_title_error)) }
                        } else {
                            null
                        },
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Next,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    // Currency selector
                    val currencyValue = when {
                        selectedCurrency != null -> buildCurrencyDisplayLabel(selectedCurrency)
                        uiState.currencies.isEmpty() -> stringResource(R.string.account_edit_currency_empty)
                        else -> stringResource(R.string.account_edit_currency_select)
                    }
                    SelectorField(
                        label = stringResource(R.string.account_edit_currency_label),
                        value = currencyValue,
                        isPlaceholder = selectedCurrency == null,
                        isError = uiState.currencyError,
                        errorText = if (uiState.currencyError) {
                            stringResource(R.string.account_edit_currency_error)
                        } else {
                            null
                        },
                        enabled = uiState.currencies.isNotEmpty(),
                        onClick = { showCurrencyPicker = true },
                        leadingContent = {
                            CurrencySymbolBadge(symbol = selectedCurrency?.symbol)
                        },
                    )

                    // Conditional: Issuer (Bank, Debit card, Credit card, Electronic)
                    AnimatedVisibility(visible = uiState.type.hasIssuer) {
                        val placeholderRes = if (uiState.type == AccountType.ELECTRONIC) {
                            R.string.account_edit_issuer_electronic_placeholder
                        } else {
                            R.string.account_edit_issuer_placeholder
                        }
                        OutlinedTextField(
                            value = uiState.issuer,
                            onValueChange = onIssuerChanged,
                            label = { Text(stringResource(R.string.account_edit_issuer_label)) },
                            placeholder = { Text(stringResource(placeholderRes)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Words,
                                imeAction = ImeAction.Next,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    // Conditional: Card number (Debit card, Credit card)
                    AnimatedVisibility(visible = uiState.type.hasNumber) {
                        OutlinedTextField(
                            value = uiState.number,
                            onValueChange = onNumberChanged,
                            label = { Text(stringResource(R.string.account_edit_card_number_label)) },
                            placeholder = { Text(stringResource(R.string.account_edit_card_number_placeholder)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Next,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    // Conditional: Credit limit (Credit card)
                    AnimatedVisibility(visible = uiState.type.hasCreditLimit) {
                        OutlinedTextField(
                            value = uiState.limitAmountText,
                            onValueChange = onLimitAmountChanged,
                            label = { Text(stringResource(R.string.account_edit_credit_limit_label)) },
                            placeholder = { Text(amountPlaceholder) },
                            suffix = if (currencySymbol.isNotEmpty()) {
                                { Text(currencySymbol) }
                            } else {
                                null
                            },
                            singleLine = true,
                            isError = uiState.limitAmountError,
                            supportingText = if (uiState.limitAmountError) {
                                { Text(stringResource(R.string.account_edit_credit_limit_error)) }
                            } else {
                                null
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Decimal,
                                imeAction = ImeAction.Next,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    // Create mode only: Opening amount
                    if (!uiState.isEditMode) {
                        OpeningAmountField(
                            amountText = uiState.openingAmountText,
                            amountPlaceholder = amountPlaceholder,
                            isNegative = uiState.isOpeningAmountNegative,
                            currencySymbol = currencySymbol,
                            isError = uiState.openingAmountError,
                            onAmountChanged = onOpeningAmountChanged,
                            onSignChanged = onOpeningAmountSignChanged,
                        )
                    }

                    // Note
                    OutlinedTextField(
                        value = uiState.note,
                        onValueChange = onNoteChanged,
                        label = { Text(stringResource(R.string.account_edit_note_label)) },
                        minLines = 2,
                        maxLines = 4,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Default,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    // Sort order (0–999)
                    OutlinedTextField(
                        value = uiState.sortOrderText,
                        onValueChange = onSortOrderChanged,
                        label = { Text(stringResource(R.string.account_edit_sort_order_label)) },
                        placeholder = { Text("0") },
                        singleLine = true,
                        isError = uiState.sortOrderError,
                        supportingText = {
                            Text(
                                text = stringResource(
                                    if (uiState.sortOrderError) {
                                        R.string.account_edit_sort_order_error
                                    } else {
                                        R.string.account_edit_sort_order_hint
                                    },
                                ),
                            )
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Done,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    // Include into totals
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(Dp.Hairline, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onIncludeIntoTotalsChanged(!uiState.isIncludeIntoTotals) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.account_edit_include_in_totals),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = stringResource(R.string.account_edit_include_in_totals_summary),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = uiState.isIncludeIntoTotals,
                                onCheckedChange = onIncludeIntoTotalsChanged,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showTypePicker) {
        AccountTypePickerSheet(
            selectedType = uiState.type,
            onSelect = { type ->
                onTypeSelected(type)
                showTypePicker = false
            },
            onDismiss = { showTypePicker = false },
        )
    }

    if (showCurrencyPicker) {
        CurrencyPickerSheet(
            currencies = uiState.currencies,
            selectedCurrencyId = uiState.selectedCurrencyId,
            onSelect = { currencyId ->
                onCurrencySelected(currencyId)
                showCurrencyPicker = false
            },
            onDismiss = { showCurrencyPicker = false },
        )
    }
}

@Composable
private fun OpeningAmountField(
    amountText: String,
    amountPlaceholder: String,
    isNegative: Boolean,
    currencySymbol: String,
    isError: Boolean,
    onAmountChanged: (String) -> Unit,
    onSignChanged: (Boolean) -> Unit,
) {
    val signTint = if (isNegative) {
        LocalFintozziColors.current.negativeAmount
    } else {
        LocalFintozziColors.current.positiveAmount
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilledTonalIconButton(
            onClick = { onSignChanged(!isNegative) },
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                contentColor = signTint,
            ),
            modifier = Modifier
                .padding(top = 8.dp)
                .size(48.dp),
        ) {
            Icon(
                imageVector = if (isNegative) Icons.Default.Remove else Icons.Default.Add,
                contentDescription = stringResource(
                    if (isNegative) {
                        R.string.account_edit_opening_amount_negative
                    } else {
                        R.string.account_edit_opening_amount_positive
                    },
                ),
            )
        }

        OutlinedTextField(
            value = amountText,
            onValueChange = onAmountChanged,
            label = { Text(stringResource(R.string.account_edit_opening_amount_label)) },
            placeholder = { Text(amountPlaceholder) },
            suffix = if (currencySymbol.isNotEmpty()) {
                { Text(currencySymbol) }
            } else {
                null
            },
            singleLine = true,
            isError = isError,
            supportingText = {
                Text(
                    text = stringResource(
                        if (isError) {
                            R.string.account_edit_opening_amount_error
                        } else {
                            R.string.account_edit_opening_amount_hint
                        },
                    ),
                )
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Decimal,
                imeAction = ImeAction.Next,
            ),
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun SelectorField(
    label: String,
    value: String,
    onClick: () -> Unit,
    leadingContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    isPlaceholder: Boolean = false,
    isError: Boolean = false,
    errorText: String? = null,
    enabled: Boolean = true,
) {
    val borderColor = if (isError) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.outline
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Surface(
            onClick = onClick,
            enabled = enabled,
            shape = RoundedCornerShape(12.dp),
            color = Color.Transparent,
            border = BorderStroke(width = if (isError) 1.5.dp else 1.dp, color = borderColor),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                leadingContent()

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isError) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    Text(
                        text = value,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (isPlaceholder) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (errorText != null) {
            Text(
                text = errorText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(start = 16.dp),
            )
        }
    }
}

@Composable
private fun CurrencySymbolBadge(
    symbol: String?,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(40.dp)
            .padding(2.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        if (!symbol.isNullOrBlank()) {
            Text(
                text = symbol,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1,
                softWrap = false,
            )
        } else {
            Icon(
                imageVector = Icons.Default.CurrencyExchange,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccountTypePickerSheet(
    selectedType: AccountType,
    onSelect: (AccountType) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            Text(
                text = stringResource(R.string.account_edit_type_label),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            HorizontalDivider(
                thickness = Dp.Hairline,
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            AccountType.entries.forEach { type ->
                val isSelected = type == selectedType
                ListItem(
                    onClick = { onSelect(type) },
                    leadingContent = {
                        AccountTypeIconBadge(type = type, isActive = true)
                    },
                    trailingContent = if (isSelected) {
                        {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    } else {
                        null
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                ) {
                    Text(
                        text = stringResource(type.labelRes()),
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CurrencyPickerSheet(
    currencies: List<CurrencyOption>,
    selectedCurrencyId: CurrencyId?,
    onSelect: (CurrencyId) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    var query by remember { mutableStateOf("") }
    val filteredCurrencies = remember(currencies, query) {
        FuzzySearchMatcher.filterAndRank(
            items = currencies,
            query = query,
            primaryText = { it.name },
            secondaryText = { "${it.title} ${it.symbol}" },
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            Text(
                text = stringResource(R.string.account_edit_currency_label),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            if (currencies.size >= 6) {
                PickerSearchField(
                    query = query,
                    onQueryChange = { query = it },
                )
            }
            HorizontalDivider(
                thickness = Dp.Hairline,
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            if (filteredCurrencies.isEmpty()) {
                Text(
                    text = stringResource(R.string.blotter_filter_empty_options),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                ) {
                    filteredCurrencies.forEach { currency ->
                        val isSelected = currency.id == selectedCurrencyId
                        ListItem(
                            onClick = { onSelect(currency.id) },
                            leadingContent = {
                                CurrencySymbolBadge(symbol = currency.symbol)
                            },
                            supportingContent = if (currency.title.isNotBlank() && currency.title != currency.name) {
                                { Text(currency.title) }
                            } else {
                                null
                            },
                            trailingContent = if (isSelected) {
                                {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            } else {
                                null
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        ) {
                            Text(
                                text = currency.name,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun buildCurrencyDisplayLabel(currency: CurrencyOption): String {
    val trimmedTitle = currency.title.trim()
    return if (trimmedTitle.isNotEmpty() && trimmedTitle != currency.name) {
        "${currency.name} · $trimmedTitle"
    } else {
        currency.name
    }
}

private val previewCurrencies = listOf(
    CurrencyOption(CurrencyId(1), "EUR", "Euro", "€", Currency.MAX_DECIMALS, isDefault = true),
    CurrencyOption(CurrencyId(2), "USD", "US Dollar", "$", Currency.MAX_DECIMALS, isDefault = false),
)

@Preview(name = "New Account (Cash)", showBackground = true)
@Composable
private fun AccountEditNewCashPreview() {
    FintozziTheme(darkTheme = false, dynamicColor = false) {
        Surface {
            AccountEditScreenContent(
                uiState = AccountEditUiState(
                    isEditMode = false,
                    isLoading = false,
                    currencies = previewCurrencies,
                    type = AccountType.CASH,
                    selectedCurrencyId = CurrencyId(1),
                ),
                onNavigateBack = {},
                onSaveClick = {},
                onTypeSelected = {},
                onTitleChanged = {},
                onCurrencySelected = {},
                onIssuerChanged = {},
                onNumberChanged = {},
                onLimitAmountChanged = {},
                onOpeningAmountChanged = {},
                onOpeningAmountSignChanged = {},
                onNoteChanged = {},
                onSortOrderChanged = {},
                onIncludeIntoTotalsChanged = {},
            )
        }
    }
}

@Preview(name = "Edit Credit Card", showBackground = true)
@Composable
private fun AccountEditCreditCardPreview() {
    FintozziTheme(darkTheme = false, dynamicColor = false) {
        Surface {
            AccountEditScreenContent(
                uiState = AccountEditUiState(
                    isEditMode = true,
                    isLoading = false,
                    currencies = previewCurrencies,
                    type = AccountType.CREDIT_CARD,
                    title = "Travel Credit Card",
                    selectedCurrencyId = CurrencyId(1),
                    issuer = "Demo Bank",
                    number = "9012",
                    limitAmountText = "2000.00",
                    note = "Zero foreign transaction fees",
                    sortOrderText = "10",
                    isIncludeIntoTotals = true,
                ),
                onNavigateBack = {},
                onSaveClick = {},
                onTypeSelected = {},
                onTitleChanged = {},
                onCurrencySelected = {},
                onIssuerChanged = {},
                onNumberChanged = {},
                onLimitAmountChanged = {},
                onOpeningAmountChanged = {},
                onOpeningAmountSignChanged = {},
                onNoteChanged = {},
                onSortOrderChanged = {},
                onIncludeIntoTotalsChanged = {},
            )
        }
    }
}
