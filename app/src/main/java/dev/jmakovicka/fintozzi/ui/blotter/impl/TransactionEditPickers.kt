package dev.jmakovicka.fintozzi.ui.blotter.impl

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.blotter.CategoryTreeNode
import dev.jmakovicka.fintozzi.data.format.MoneyFormatter
import dev.jmakovicka.fintozzi.data.transaction.CategoryAttributeResolver
import dev.jmakovicka.fintozzi.data.transaction.ExchangeRateMath
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Attribute
import dev.jmakovicka.fintozzi.db.entities.AttributeId
import dev.jmakovicka.fintozzi.db.entities.AttributeType
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.ProjectId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.ui.common.CalculatorBottomSheet
import dev.jmakovicka.fintozzi.ui.common.FuzzySearchMatcher
import dev.jmakovicka.fintozzi.ui.common.PickerSearchField
import dev.jmakovicka.fintozzi.ui.theme.LocalFintozziColors
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant as JavaInstant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlin.time.Instant

internal data class SimplePickerOption<T>(
    val id: T,
    val title: String,
    val subtitle: String? = null,
)

@Composable
internal fun TransactionSelectorField(
    label: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    isPlaceholder: Boolean = false,
    isError: Boolean = false,
    errorText: String? = null,
    enabled: Boolean = true,
    onClear: (() -> Unit)? = null,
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
                    .padding(start = 12.dp, end = if (onClear != null) 4.dp else 12.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (leadingContent != null) {
                    leadingContent()
                } else if (leadingIcon != null) {
                    Icon(
                        imageVector = leadingIcon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                }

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

                if (onClear != null && !isPlaceholder && enabled) {
                    IconButton(
                        onClick = onClear,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = stringResource(R.string.blotter_filter_clear),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                } else {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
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
internal fun AmountWithCalculatorRow(
    label: String,
    amountText: String,
    currency: Currency?,
    isError: Boolean,
    onAmountChanged: (String) -> Unit,
    modifier: Modifier = Modifier,
    showSignToggle: Boolean = false,
    isExpense: Boolean = true,
    onSignChanged: ((Boolean) -> Unit)? = null,
    positiveSignContentDescription: String? = null,
    negativeSignContentDescription: String? = null,
    imeAction: ImeAction = ImeAction.Next,
) {
    val placeholder = MoneyFormatter.formatEditableAmount(
        amountMinorUnits = 0L,
        decimals = currency?.decimals,
    )
    val currencySymbol = currency?.symbol.orEmpty()
    val effectiveDecimals = Currency.clampDecimals(currency?.decimals ?: Currency.MAX_DECIMALS)
    val focusManager = LocalFocusManager.current
    var showCalculator by remember { mutableStateOf(false) }

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (showSignToggle && onSignChanged != null) {
            val signTint = if (isExpense) {
                LocalFintozziColors.current.negativeAmount
            } else {
                LocalFintozziColors.current.positiveAmount
            }
            FilledTonalIconButton(
                onClick = { onSignChanged(!isExpense) },
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    contentColor = signTint,
                ),
                modifier = Modifier
                    .padding(top = 8.dp)
                    .size(48.dp),
            ) {
                Icon(
                    imageVector = if (isExpense) Icons.Default.Remove else Icons.Default.Add,
                    contentDescription = if (isExpense) {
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
            placeholder = { Text(placeholder) },
            suffix = if (currencySymbol.isNotEmpty()) {
                { Text(currencySymbol) }
            } else {
                null
            },
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
            singleLine = true,
            isError = isError,
            supportingText = if (isError) {
                { Text(stringResource(R.string.transaction_edit_amount_error)) }
            } else {
                null
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Decimal,
                imeAction = imeAction,
            ),
            modifier = Modifier.weight(1f),
        )

        FilledTonalIconButton(
            onClick = {
                focusManager.clearFocus()
                showCalculator = true
            },
            modifier = Modifier
                .padding(top = 8.dp)
                .size(48.dp),
        ) {
            Icon(
                imageVector = Icons.Default.Calculate,
                contentDescription = stringResource(R.string.transaction_edit_calculator),
            )
        }
    }

    if (showCalculator) {
        CalculatorBottomSheet(
            initialValue = amountText,
            title = label,
            maxDecimals = effectiveDecimals,
            onConfirm = { result ->
                val scaled = result.setScale(effectiveDecimals, RoundingMode.HALF_UP)
                val formatted = if (scaled.compareTo(BigDecimal.ZERO) == 0) {
                    BigDecimal.ZERO.setScale(effectiveDecimals, RoundingMode.UNNECESSARY)
                        .toPlainString()
                } else {
                    scaled.toPlainString()
                }
                onAmountChanged(formatted)
            },
            onDismiss = { showCalculator = false },
        )
    }
}

@Composable
internal fun ExchangeRateSection(
    rateText: String,
    fromCurrency: Currency,
    toCurrency: Currency,
    onRateChanged: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current
    var showCalculator by remember { mutableStateOf(false) }
    val rateLabel = stringResource(R.string.transaction_edit_rate_label)
    val parsedRate = ExchangeRateMath.parseRate(rateText)
    val rateInfoText = if (parsedRate != null && parsedRate > 0.0) {
        stringResource(
            R.string.transaction_edit_rate_info,
            fromCurrency.name,
            ExchangeRateMath.formatRateFixed(parsedRate),
            toCurrency.name,
            ExchangeRateMath.formatRateFixed(1.0 / parsedRate),
        )
    } else {
        null
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = rateText,
                onValueChange = onRateChanged,
                label = { Text(rateLabel) },
                placeholder = { Text("1.00000") },
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
                singleLine = true,
                supportingText = if (rateInfoText != null) {
                    {
                        Text(
                            text = rateInfoText,
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        )
                    }
                } else {
                    null
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Decimal,
                    imeAction = ImeAction.Next,
                ),
                modifier = Modifier.weight(1f),
            )

            FilledTonalIconButton(
                onClick = {
                    focusManager.clearFocus()
                    showCalculator = true
                },
                modifier = Modifier
                    .padding(top = 8.dp)
                    .size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Calculate,
                    contentDescription = stringResource(R.string.transaction_edit_calculator),
                )
            }
        }
    }

    if (showCalculator) {
        CalculatorBottomSheet(
            initialValue = rateText,
            title = rateLabel,
            maxDecimals = ExchangeRateMath.RATE_SCALE,
            onConfirm = { result ->
                onRateChanged(ExchangeRateMath.formatRateForInput(result.abs().toDouble()))
            },
            onDismiss = { showCalculator = false },
        )
    }
}

@Composable
internal fun CategoryAttributesSection(
    attributes: List<Attribute>,
    values: Map<AttributeId, String?>,
    onValueChanged: (AttributeId, String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (attributes.isEmpty()) return

    var pickingListAttribute by remember { mutableStateOf<Attribute?>(null) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.transaction_edit_attributes_header),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )

        attributes.forEach { attribute ->
            val label = attribute.title.orEmpty().ifBlank { "#${attribute.id.value}" }
            val currentValue = values[attribute.id]
            when (attribute.type) {
                AttributeType.TEXT -> {
                    OutlinedTextField(
                        value = currentValue.orEmpty(),
                        onValueChange = { onValueChanged(attribute.id, it) },
                        label = { Text(label) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Next,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                AttributeType.NUMBER -> {
                    OutlinedTextField(
                        value = currentValue.orEmpty(),
                        onValueChange = { onValueChanged(attribute.id, it) },
                        label = { Text(label) },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Decimal,
                            imeAction = ImeAction.Next,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                AttributeType.LIST -> {
                    val hasValue = !currentValue.isNullOrBlank()
                    TransactionSelectorField(
                        label = label,
                        value = currentValue?.takeIf(String::isNotBlank)
                            ?: stringResource(R.string.transaction_edit_attribute_select),
                        isPlaceholder = !hasValue,
                        onClick = { pickingListAttribute = attribute },
                        onClear = if (hasValue) {
                            { onValueChanged(attribute.id, null) }
                        } else {
                            null
                        },
                    )
                }
                AttributeType.CHECKBOX -> {
                    val checked = currentValue.equals("true", ignoreCase = true)
                    val subtitle = attribute.listValues
                        ?.split(';')
                        ?.map(String::trim)
                        ?.filter(String::isNotEmpty)
                        ?.takeIf { it.isNotEmpty() }
                        ?.joinToString(" / ")
                        ?: "${stringResource(R.string.attribute_checkbox_yes)} / ${stringResource(R.string.attribute_checkbox_no)}"

                    Surface(
                        onClick = { onValueChanged(attribute.id, (!checked).toString()) },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = checked,
                                onCheckedChange = { onValueChanged(attribute.id, it.toString()) },
                            )
                        }
                    }
                }
            }
        }
    }

    pickingListAttribute?.let { attr ->
        val options = remember(attr.listValues) {
            attr.listValues?.split(';')?.map(String::trim)?.filter(String::isNotEmpty).orEmpty()
        }
        AttributeListPickerSheet(
            title = attr.title.orEmpty(),
            options = options,
            selectedValue = values[attr.id],
            onSelect = { selected ->
                onValueChanged(attr.id, selected)
                pickingListAttribute = null
            },
            onDismiss = { pickingListAttribute = null },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StatusPickerSheet(
    selectedStatus: TransactionStatus,
    onSelect: (TransactionStatus) -> Unit,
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
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            Text(
                text = stringResource(R.string.transaction_edit_status_label),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
            )
            HorizontalDivider(thickness = Dp.Hairline)

            TransactionStatus.entries.forEach { status ->
                val isSelected = status == selectedStatus
                val statusColor = blotterStatusColor(status)
                ListItem(
                    onClick = { onSelect(status) },
                    leadingContent = {
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(statusColor),
                        )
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
                        text = stringResource(status.labelRes()),
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AccountPickerSheet(
    title: String,
    accounts: List<Account>,
    currenciesById: Map<CurrencyId, Currency>,
    selectedAccountId: AccountId?,
    onSelect: (AccountId) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val locale = LocalLocale.current.platformLocale
    var query by remember { mutableStateOf("") }
    val filteredAccounts = remember(accounts, currenciesById, query) {
        FuzzySearchMatcher.filterAndRank(
            items = accounts,
            query = query,
            primaryText = { it.title },
            secondaryText = { account ->
                listOfNotNull(
                    currenciesById[account.currencyId]?.name,
                    account.issuer,
                ).joinToString(" ").ifBlank { null }
            },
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
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
            )
            if (accounts.size >= 6) {
                PickerSearchField(
                    query = query,
                    onQueryChange = { query = it },
                )
            }
            HorizontalDivider(thickness = Dp.Hairline)

            if (filteredAccounts.isEmpty()) {
                Text(
                    text = stringResource(R.string.blotter_filter_empty_options),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                ) {
                    items(filteredAccounts, key = { it.id.value }) { account ->
                        val isSelected = account.id == selectedAccountId
                        val currency = currenciesById[account.currencyId]
                        val balanceText = MoneyFormatter.formatAmount(
                            amountMinorUnits = account.totalAmount,
                            currency = currency,
                            locale = locale,
                        )
                        val subtitle = buildList {
                            currency?.name?.let(::add)
                            if (!account.isActive) add(stringResource(R.string.account_closed_label))
                        }.joinToString(" · ")

                        ListItem(
                            onClick = { onSelect(account.id) },
                            leadingContent = {
                                Icon(
                                    imageVector = Icons.Default.AccountBalanceWallet,
                                    contentDescription = null,
                                    tint = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            },
                            supportingContent = if (subtitle.isNotEmpty()) {
                                { Text(text = subtitle) }
                            } else {
                                null
                            },
                            trailingContent = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = balanceText,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        ) {
                            Text(
                                text = account.title,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CategoryPickerSheet(
    categoryTree: List<CategoryTreeNode>,
    selectedCategoryId: CategoryId?,
    isSplitSelected: Boolean,
    allowSplitOption: Boolean,
    onSelectCategory: (CategoryId?) -> Unit,
    onSelectSplit: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    var query by remember { mutableStateOf("") }
    val filteredTree = remember(categoryTree, query) {
        FuzzySearchMatcher.filterAndRank(
            items = categoryTree,
            query = query,
            primaryText = { it.category.title },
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
                text = stringResource(R.string.transaction_edit_category_label),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
            )
            PickerSearchField(
                query = query,
                onQueryChange = { query = it },
            )
            HorizontalDivider(thickness = Dp.Hairline)

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
            ) {
                if (query.isBlank()) {
                    item(key = "no_category") {
                        val isNoneSelected = !isSplitSelected && selectedCategoryId == null
                        ListItem(
                            onClick = { onSelectCategory(null) },
                            trailingContent = if (isNoneSelected) {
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
                                text = stringResource(R.string.blotter_no_category),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = if (isNoneSelected) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }

                    if (allowSplitOption) {
                        item(key = "split_option") {
                            ListItem(
                                onClick = onSelectSplit,
                                leadingContent = {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.CallSplit,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                },
                                trailingContent = if (isSplitSelected) {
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
                                    text = stringResource(R.string.transaction_edit_split_option),
                                    fontWeight = if (isSplitSelected) FontWeight.SemiBold else FontWeight.Medium,
                                )
                            }
                        }
                        item(key = "split_divider") {
                            HorizontalDivider(thickness = Dp.Hairline)
                        }
                    }
                }

                items(filteredTree, key = { it.category.id.value }) { node ->
                    val isSelected = !isSplitSelected && node.category.id == selectedCategoryId
                    val indent = (node.depth * 16).dp
                    val typeColor = if (node.category.type == CategoryType.INCOME) {
                        LocalFintozziColors.current.positiveAmount
                    } else {
                        LocalFintozziColors.current.negativeAmount
                    }
                    ListItem(
                        onClick = { onSelectCategory(node.category.id) },
                        leadingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (query.isBlank() && node.depth > 0) {
                                    Spacer(modifier = Modifier.size(width = indent, height = 1.dp))
                                }
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(typeColor),
                                )
                            }
                        },
                        supportingContent = if (node.depth == 0) {
                            {
                                Text(
                                    text = stringResource(
                                        if (node.category.type == CategoryType.INCOME) {
                                            R.string.transaction_edit_category_type_income
                                        } else {
                                            R.string.transaction_edit_category_type_expense
                                        },
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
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
                            text = node.category.title,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OriginalCurrencyPickerSheet(
    currencies: List<Currency>,
    accountCurrency: Currency?,
    selectedCurrencyId: CurrencyId?,
    onSelect: (CurrencyId?) -> Unit,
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
                text = stringResource(R.string.transaction_edit_currency_label),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
            )
            if (currencies.size >= 6) {
                PickerSearchField(
                    query = query,
                    onQueryChange = { query = it },
                )
            }
            HorizontalDivider(thickness = Dp.Hairline)

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
            ) {
                if (query.isBlank()) {
                    item(key = "same_as_account") {
                        val isSameSelected = selectedCurrencyId == null
                        ListItem(
                            onClick = { onSelect(null) },
                            leadingContent = {
                                Icon(
                                    imageVector = Icons.Default.CurrencyExchange,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                            supportingContent = accountCurrency?.let { curr ->
                                { Text(text = "${curr.name} (${curr.symbol})") }
                            },
                            trailingContent = if (isSameSelected) {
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
                                text = stringResource(R.string.transaction_edit_currency_as_account),
                                fontWeight = if (isSameSelected) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }

                    item(key = "currency_divider") {
                        HorizontalDivider(thickness = Dp.Hairline)
                    }
                }

                items(filteredCurrencies, key = { it.id.value }) { currency ->
                    val isSelected = selectedCurrencyId == currency.id
                    ListItem(
                        onClick = { onSelect(currency.id) },
                        supportingContent = if (currency.title.isNotBlank() && currency.title != currency.name) {
                            { Text(text = currency.title) }
                        } else {
                            null
                        },
                        trailingContent = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = currency.symbol,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T> SimpleEntityPickerSheet(
    title: String,
    noneLabel: String,
    options: List<SimplePickerOption<T>>,
    selectedId: T?,
    onSelect: (T?) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    var query by remember { mutableStateOf("") }
    val filteredOptions = remember(options, query) {
        FuzzySearchMatcher.filterAndRank(
            items = options,
            query = query,
            primaryText = { it.title },
            secondaryText = { it.subtitle },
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
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
            )

            if (options.size >= 6) {
                PickerSearchField(
                    query = query,
                    onQueryChange = { query = it },
                )
            }

            HorizontalDivider(thickness = Dp.Hairline)

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
            ) {
                if (query.isBlank()) {
                    item(key = "none_option") {
                        val isNone = selectedId == null
                        ListItem(
                            onClick = { onSelect(null) },
                            trailingContent = if (isNone) {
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
                                text = noneLabel,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = if (isNone) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                }

                if (filteredOptions.isEmpty()) {
                    item(key = "empty_options") {
                        Text(
                            text = stringResource(R.string.blotter_filter_empty_options),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(24.dp),
                        )
                    }
                } else {
                    items(filteredOptions, key = { it.id.hashCode() }) { option ->
                        val isSelected = option.id == selectedId
                        ListItem(
                            onClick = { onSelect(option.id) },
                            supportingContent = option.subtitle?.takeIf(String::isNotBlank)?.let { sub ->
                                { Text(text = sub, maxLines = 1, overflow = TextOverflow.Ellipsis) }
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
                                text = option.title,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AttributeListPickerSheet(
    title: String,
    options: List<String>,
    selectedValue: String?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    var query by remember { mutableStateOf("") }
    val filteredOptions = remember(options, query) {
        FuzzySearchMatcher.filterAndRank(
            items = options,
            query = query,
            primaryText = { it },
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
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
            )
            if (options.size >= 6) {
                PickerSearchField(
                    query = query,
                    onQueryChange = { query = it },
                )
            }
            HorizontalDivider(thickness = Dp.Hairline)

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
            ) {
                if (query.isBlank()) {
                    item(key = "attr_clear") {
                        val isNone = selectedValue.isNullOrBlank()
                        ListItem(
                            onClick = { onSelect(null) },
                            trailingContent = if (isNone) {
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
                                text = stringResource(R.string.transaction_edit_attribute_clear),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                items(filteredOptions) { option ->
                    val isSelected = option.equals(selectedValue, ignoreCase = true)
                    ListItem(
                        onClick = { onSelect(option) },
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
                            text = option,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SplitEditorBottomSheet(
    parentState: TransactionEditUiState,
    editor: SplitEditorDialogState,
    onCategorySelected: (CategoryId?) -> Unit,
    onToAccountSelected: (AccountId) -> Unit,
    onFromAmountChanged: (String) -> Unit,
    onExpenseSignChanged: (Boolean) -> Unit,
    onToAmountChanged: (String) -> Unit,
    onRateChanged: (String) -> Unit,
    onProjectSelected: (ProjectId?) -> Unit,
    onNoteChanged: (String) -> Unit,
    onAttributeValueChanged: (AttributeId, String?) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    var showCategoryPicker by remember { mutableStateOf(false) }
    var showToAccountPicker by remember { mutableStateOf(false) }
    var showProjectPicker by remember { mutableStateOf(false) }

    val locale = LocalLocale.current.platformLocale
    val currenciesById = parentState.currenciesById
    val primaryCurrency = parentState.primaryCurrency
    val toAccount = editor.toAccountId?.let { id -> parentState.accounts.firstOrNull { it.id == id } }
    val toCurrency = toAccount?.currencyId?.let { currenciesById[it] }
    val isSplitMultiCurrency = editor.isTransfer &&
        primaryCurrency != null &&
        toCurrency != null &&
        primaryCurrency.id != toCurrency.id

    val currentSignedFrom = MoneyFormatter.parseAmountToMinorUnits(editor.fromAmountText)
        ?.takeIf { it >= 0L }
        ?.let { mag ->
            when {
                mag == 0L -> 0L
                editor.isTransfer -> -mag
                editor.isExpense -> -mag
                else -> mag
            }
        } ?: 0L
    val remainingUnsplit = editor.baseUnsplitAmount - currentSignedFrom

    val splitAttributes = remember(
        editor.isTransfer,
        editor.categoryId,
        parentState.categories,
        parentState.categoryAttributes,
        parentState.attributes,
    ) {
        if (editor.isTransfer) {
            emptyList()
        } else {
            CategoryAttributeResolver.attributesForCategory(
                categoryId = editor.categoryId,
                categories = parentState.categories,
                categoryAttributes = parentState.categoryAttributes,
                attributes = parentState.attributes,
            )
        }
    }

    val titleRes = when {
        editor.isTransfer && editor.isNew -> R.string.transaction_edit_split_transfer_new_title
        editor.isTransfer -> R.string.transaction_edit_split_transfer_edit_title
        editor.isNew -> R.string.transaction_edit_split_new_title
        else -> R.string.transaction_edit_split_edit_title
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(titleRes),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (remainingUnsplit == 0L) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.errorContainer
                    },
                ) {
                    Text(
                        text = "${stringResource(R.string.transaction_edit_unsplit_amount_label)}: ${
                            MoneyFormatter.formatAmount(remainingUnsplit, primaryCurrency, locale = locale)
                        }",
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = if (remainingUnsplit == 0L) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onErrorContainer
                        },
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            HorizontalDivider(thickness = Dp.Hairline)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (editor.isTransfer) {
                    val toAccountErrorText = when {
                        editor.sameAccountError -> stringResource(R.string.transaction_edit_same_account_error)
                        editor.toAccountError -> stringResource(R.string.transaction_edit_account_to_error)
                        else -> null
                    }
                    TransactionSelectorField(
                        label = stringResource(R.string.transaction_edit_account_to_label),
                        value = toAccount?.title ?: stringResource(R.string.transaction_edit_account_select),
                        leadingIcon = Icons.Default.AccountBalanceWallet,
                        isPlaceholder = toAccount == null,
                        isError = editor.toAccountError || editor.sameAccountError,
                        errorText = toAccountErrorText,
                        onClick = { showToAccountPicker = true },
                    )

                    val fromLabel = if (isSplitMultiCurrency) {
                        stringResource(R.string.transaction_edit_amount_from_label, primaryCurrency.name)
                    } else if (primaryCurrency != null) {
                        stringResource(R.string.transaction_edit_amount_with_currency_label, primaryCurrency.name)
                    } else {
                        stringResource(R.string.transaction_edit_amount_label)
                    }
                    AmountWithCalculatorRow(
                        label = fromLabel,
                        amountText = editor.fromAmountText,
                        currency = primaryCurrency,
                        isError = editor.fromAmountError,
                        onAmountChanged = onFromAmountChanged,
                        showSignToggle = false,
                    )

                    if (isSplitMultiCurrency) {
                        AmountWithCalculatorRow(
                            label = stringResource(R.string.transaction_edit_amount_to_label, toCurrency.name),
                            amountText = editor.toAmountText,
                            currency = toCurrency,
                            isError = editor.toAmountError,
                            onAmountChanged = onToAmountChanged,
                            showSignToggle = false,
                        )
                        ExchangeRateSection(
                            rateText = editor.rateText,
                            fromCurrency = primaryCurrency,
                            toCurrency = toCurrency,
                            onRateChanged = onRateChanged,
                        )
                    }
                } else {
                    val selectedCategory = editor.categoryId?.let { id ->
                        parentState.categories.firstOrNull { it.id == id }
                    }
                    TransactionSelectorField(
                        label = stringResource(R.string.transaction_edit_category_label),
                        value = selectedCategory?.title ?: stringResource(R.string.blotter_no_category),
                        leadingIcon = Icons.Default.Category,
                        isPlaceholder = selectedCategory == null,
                        onClick = { showCategoryPicker = true },
                        onClear = if (selectedCategory != null) {
                            { onCategorySelected(null) }
                        } else {
                            null
                        },
                    )

                    val amountLabel = if (primaryCurrency != null) {
                        stringResource(R.string.transaction_edit_amount_with_currency_label, primaryCurrency.name)
                    } else {
                        stringResource(R.string.transaction_edit_amount_label)
                    }
                    AmountWithCalculatorRow(
                        label = amountLabel,
                        amountText = editor.fromAmountText,
                        currency = primaryCurrency,
                        isError = editor.fromAmountError,
                        onAmountChanged = onFromAmountChanged,
                        showSignToggle = true,
                        isExpense = editor.isExpense,
                        onSignChanged = onExpenseSignChanged,
                    )

                    CategoryAttributesSection(
                        attributes = splitAttributes,
                        values = editor.attributeValues,
                        onValueChanged = onAttributeValueChanged,
                    )
                }

                OutlinedTextField(
                    value = editor.note,
                    onValueChange = onNoteChanged,
                    label = { Text(stringResource(R.string.transaction_edit_note_label)) },
                    minLines = 2,
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Done,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                if (parentState.showSplitProjectField) {
                    val selectedProject = editor.projectId?.let { id ->
                        parentState.projects.firstOrNull { it.id == id }
                    }
                    TransactionSelectorField(
                        label = stringResource(R.string.transaction_edit_project_label),
                        value = selectedProject?.title.orEmpty().ifBlank {
                            stringResource(R.string.transaction_edit_no_project)
                        },
                        leadingIcon = Icons.Default.Folder,
                        isPlaceholder = selectedProject == null,
                        onClick = { showProjectPicker = true },
                        onClear = if (selectedProject != null) {
                            { onProjectSelected(null) }
                        } else {
                            null
                        },
                    )
                }
            }

            HorizontalDivider(thickness = Dp.Hairline)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.transaction_edit_dialog_cancel))
                }
                Button(
                    onClick = onSave,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.transaction_edit_save))
                }
            }
        }
    }

    if (showCategoryPicker) {
        CategoryPickerSheet(
            categoryTree = parentState.categoryTree,
            selectedCategoryId = editor.categoryId,
            isSplitSelected = false,
            allowSplitOption = false,
            onSelectCategory = { id ->
                onCategorySelected(id)
                showCategoryPicker = false
            },
            onSelectSplit = {},
            onDismiss = { showCategoryPicker = false },
        )
    }

    if (showToAccountPicker) {
        AccountPickerSheet(
            title = stringResource(R.string.transaction_edit_account_to_label),
            accounts = parentState.accounts.filter { it.id != parentState.fromAccountId },
            currenciesById = currenciesById,
            selectedAccountId = editor.toAccountId,
            onSelect = { id ->
                onToAccountSelected(id)
                showToAccountPicker = false
            },
            onDismiss = { showToAccountPicker = false },
        )
    }

    if (showProjectPicker && parentState.showSplitProjectField) {
        val projectOptions = remember(parentState.projects) {
            parentState.projects.map {
                SimplePickerOption(id = it.id, title = it.title.orEmpty())
            }
        }
        SimpleEntityPickerSheet(
            title = stringResource(R.string.transaction_edit_project_label),
            noneLabel = stringResource(R.string.transaction_edit_no_project),
            options = projectOptions,
            selectedId = editor.projectId,
            onSelect = { id ->
                onProjectSelected(id)
                showProjectPicker = false
            },
            onDismiss = { showProjectPicker = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TransactionDatePickerDialog(
    currentDatetime: Instant,
    onDateSelected: (Instant) -> Unit,
    onDismiss: () -> Unit,
) {
    val zone = ZoneId.systemDefault()
    val zoned = remember(currentDatetime, zone) {
        JavaInstant.ofEpochMilli(currentDatetime.toEpochMilliseconds()).atZone(zone)
    }
    val initialUtcMidnightMillis = remember(zoned) {
        zoned.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }
    val datePickerState = rememberDatePickerState(
        initialSelectedDateMillis = initialUtcMidnightMillis,
    )

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    val selectedMillis = datePickerState.selectedDateMillis
                    if (selectedMillis != null) {
                        val pickedDate: LocalDate = JavaInstant.ofEpochMilli(selectedMillis)
                            .atZone(ZoneOffset.UTC)
                            .toLocalDate()
                        val updatedZoned = ZonedDateTime.of(pickedDate, zoned.toLocalTime(), zone)
                        onDateSelected(Instant.fromEpochMilliseconds(updatedZoned.toInstant().toEpochMilli()))
                    }
                    onDismiss()
                },
            ) {
                Text(stringResource(R.string.transaction_edit_dialog_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.transaction_edit_dialog_cancel))
            }
        },
    ) {
        DatePicker(state = datePickerState)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TransactionTimePickerDialog(
    currentDatetime: Instant,
    onTimeSelected: (Instant) -> Unit,
    onDismiss: () -> Unit,
) {
    val zone = ZoneId.systemDefault()
    val zoned = remember(currentDatetime, zone) {
        JavaInstant.ofEpochMilli(currentDatetime.toEpochMilliseconds()).atZone(zone)
    }
    val timePickerState = rememberTimePickerState(
        initialHour = zoned.hour,
        initialMinute = zoned.minute,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.transaction_edit_time_label)) },
        text = {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                TimePicker(state = timePickerState)
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val pickedTime = LocalTime.of(timePickerState.hour, timePickerState.minute)
                    val updatedZoned = ZonedDateTime.of(zoned.toLocalDate(), pickedTime, zone)
                    onTimeSelected(Instant.fromEpochMilliseconds(updatedZoned.toInstant().toEpochMilli()))
                    onDismiss()
                },
            ) {
                Text(stringResource(R.string.transaction_edit_dialog_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.transaction_edit_dialog_cancel))
            }
        },
    )
}
