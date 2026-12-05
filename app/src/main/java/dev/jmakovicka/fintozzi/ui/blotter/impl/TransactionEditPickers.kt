package dev.jmakovicka.fintozzi.ui.blotter.impl

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.pluralStringResource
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
import dev.jmakovicka.fintozzi.data.attribute.AttributeValueCodec
import dev.jmakovicka.fintozzi.data.blotter.CategoryTreeNode
import dev.jmakovicka.fintozzi.data.format.MoneyFormatter
import dev.jmakovicka.fintozzi.data.transaction.CategoryAttributeResolver
import dev.jmakovicka.fintozzi.data.transaction.ExchangeRateMath
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Attribute
import dev.jmakovicka.fintozzi.db.entities.AttributeId
import dev.jmakovicka.fintozzi.db.entities.AttributeType
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Tag
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.ui.common.AmountInputRow
import dev.jmakovicka.fintozzi.ui.common.CalculatorBottomSheet
import dev.jmakovicka.fintozzi.ui.common.EntitySelectorField
import dev.jmakovicka.fintozzi.ui.common.ExpandedModalBottomSheet
import dev.jmakovicka.fintozzi.ui.common.FuzzySearchMatcher
import dev.jmakovicka.fintozzi.ui.common.LocalDatePickerDialog
import dev.jmakovicka.fintozzi.ui.common.PickerSearchField
import dev.jmakovicka.fintozzi.ui.common.TagColorDot
import dev.jmakovicka.fintozzi.ui.common.displayTitle
import dev.jmakovicka.fintozzi.ui.common.indicatorColor
import dev.jmakovicka.fintozzi.ui.common.statusLabelRes
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import dev.jmakovicka.fintozzi.ui.theme.LocalFintozziColors
import kotlinx.datetime.LocalDate as KxLocalDate
import java.time.Instant as JavaInstant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.time.Instant

internal data class SimplePickerOption<T>(
    val id: T,
    val title: String,
    val subtitle: String? = null,
)

@Composable
internal fun ExchangeRateSection(
    rateText: String,
    fromCurrency: Currency,
    toCurrency: Currency,
    onRateChanged: (String) -> Unit,
    modifier: Modifier = Modifier,
    isDownloadingRate: Boolean = false,
    onDownloadRateClick: (() -> Unit)? = null,
    downloadErrorMessage: String? = null,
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
                enabled = !isDownloadingRate,
                label = { Text(rateLabel) },
                placeholder = { Text("1.00000") },
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Decimal,
                    imeAction = ImeAction.Next,
                ),
                modifier = Modifier.weight(1f),
            )

            if (onDownloadRateClick != null) {
                FilledTonalIconButton(
                    onClick = {
                        focusManager.clearFocus()
                        onDownloadRateClick()
                    },
                    enabled = !isDownloadingRate,
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .size(48.dp),
                ) {
                    if (isDownloadingRate) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.CloudDownload,
                            contentDescription = stringResource(R.string.exchange_rate_download_single),
                        )
                    }
                }
            }

            FilledTonalIconButton(
                onClick = {
                    focusManager.clearFocus()
                    showCalculator = true
                },
                enabled = !isDownloadingRate,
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

        if (rateInfoText != null) {
            Text(
                text = rateInfoText,
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }

        if (downloadErrorMessage != null) {
            Text(
                text = downloadErrorMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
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
                    EntitySelectorField(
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
                    val checked = AttributeValueCodec.parseCheckboxDefault(currentValue)
                    val (checkedLabel, uncheckedLabel) =
                        AttributeValueCodec.parseCheckboxLabels(attribute.listValues)
                    val subtitle = if (checkedLabel.isNotEmpty() && uncheckedLabel.isNotEmpty()) {
                        "$checkedLabel / $uncheckedLabel"
                    } else {
                        "${stringResource(R.string.attribute_checkbox_yes)} / ${stringResource(R.string.attribute_checkbox_no)}"
                    }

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
            AttributeValueCodec.parseListOptions(attr.listValues)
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

@Composable
internal fun StatusPickerSheet(
    selectedStatus: TransactionStatus,
    onSelect: (TransactionStatus) -> Unit,
    onDismiss: () -> Unit,
) {
    ExpandedModalBottomSheet(onDismissRequest = onDismiss) {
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
                val statusColor = status.indicatorColor()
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
                        text = stringResource(status.statusLabelRes()),
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}

@Composable
internal fun AccountPickerSheet(
    title: String,
    accounts: List<Account>,
    currenciesById: Map<CurrencyId, Currency>,
    selectedAccountId: AccountId?,
    onSelect: (AccountId) -> Unit,
    onDismiss: () -> Unit,
) {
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

    ExpandedModalBottomSheet(onDismissRequest = onDismiss) {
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
                            amount = account.totalAmount,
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

internal data class RecentCategoryChipModel(
    val id: CategoryId,
    val label: String,
    val type: CategoryType,
)

internal fun <T> buildRecentCategoryChips(
    recentCategoryIds: List<CategoryId>,
    items: List<T>,
    idOf: (T) -> CategoryId,
    titleOf: (T) -> String,
    displayTitleOf: (T) -> String,
    typeOf: (T) -> CategoryType,
): List<RecentCategoryChipModel> {
    if (recentCategoryIds.isEmpty() || items.isEmpty()) return emptyList()
    val byId = items.associateBy(idOf)
    val resolved = recentCategoryIds.distinct().mapNotNull { byId[it] }
    if (resolved.isEmpty()) return emptyList()

    val titleCounts = resolved.groupingBy { titleOf(it).lowercase() }.eachCount()
    return resolved.map { item ->
        val shortTitle = titleOf(item)
        val label = if ((titleCounts[shortTitle.lowercase()] ?: 0) > 1) {
            displayTitleOf(item)
        } else {
            shortTitle
        }
        RecentCategoryChipModel(
            id = idOf(item),
            label = label,
            type = typeOf(item),
        )
    }
}

@Composable
internal fun RecentCategoryChipsSection(
    chips: List<RecentCategoryChipModel>,
    selectedCategoryIds: Set<CategoryId>,
    onSelectCategory: (CategoryId) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (chips.isEmpty()) return
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.category_picker_recently_used),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 2.dp),
        )
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items(chips, key = { it.id.value }) { chip ->
                val isSelected = chip.id in selectedCategoryIds
                val typeColor = if (chip.type == CategoryType.INCOME) {
                    LocalFintozziColors.current.positiveAmount
                } else {
                    LocalFintozziColors.current.negativeAmount
                }
                FilterChip(
                    selected = isSelected,
                    onClick = { onSelectCategory(chip.id) },
                    leadingIcon = {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(typeColor),
                        )
                    },
                    trailingIcon = if (isSelected) {
                        {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    } else {
                        null
                    },
                    label = {
                        Text(
                            text = chip.label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
        }
        HorizontalDivider(
            thickness = Dp.Hairline,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun PickerSheetHeader(
    title: String,
    onCreateNew: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = 24.dp,
                end = if (onCreateNew != null) 12.dp else 24.dp,
                top = if (onCreateNew != null) 4.dp else 12.dp,
                bottom = if (onCreateNew != null) 4.dp else 12.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (onCreateNew != null) {
            TextButton(onClick = onCreateNew) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(text = stringResource(R.string.action_new))
            }
        }
    }
}

@Composable
internal fun CategoryPickerSheet(
    categoryTree: List<CategoryTreeNode>,
    selectedCategoryId: CategoryId?,
    isSplitSelected: Boolean,
    allowSplitOption: Boolean,
    onSelectCategory: (CategoryId?) -> Unit,
    onSelectSplit: () -> Unit,
    onDismiss: () -> Unit,
    recentCategoryIds: List<CategoryId> = emptyList(),
    onCreateNew: ((initialTitle: String?) -> Unit)? = null,
) {
    ExpandedModalBottomSheet(onDismissRequest = onDismiss) {
        CategoryPickerContent(
            categoryTree = categoryTree,
            selectedCategoryId = selectedCategoryId,
            isSplitSelected = isSplitSelected,
            allowSplitOption = allowSplitOption,
            onSelectCategory = onSelectCategory,
            onSelectSplit = onSelectSplit,
            recentCategoryIds = recentCategoryIds,
            onCreateNew = onCreateNew,
        )
    }
}

@Composable
private fun CategoryPickerContent(
    categoryTree: List<CategoryTreeNode>,
    selectedCategoryId: CategoryId?,
    isSplitSelected: Boolean,
    allowSplitOption: Boolean,
    onSelectCategory: (CategoryId?) -> Unit,
    onSelectSplit: () -> Unit,
    recentCategoryIds: List<CategoryId> = emptyList(),
    onCreateNew: ((initialTitle: String?) -> Unit)? = null,
) {
    var query by remember { mutableStateOf("") }
    val filteredTree = remember(categoryTree, query) {
        FuzzySearchMatcher.filterAndRank(
            items = categoryTree,
            query = query,
            primaryText = { it.category.title },
            secondaryText = { node -> node.displayTitle.takeIf { it != node.category.title } },
        )
    }
    val recentChips = remember(recentCategoryIds, categoryTree) {
        buildRecentCategoryChips(
            recentCategoryIds = recentCategoryIds,
            items = categoryTree,
            idOf = { it.category.id },
            titleOf = { it.category.title },
            displayTitleOf = { it.displayTitle },
            typeOf = { it.category.type },
        )
    }
    val selectedIdSet = remember(selectedCategoryId, isSplitSelected) {
        if (!isSplitSelected && selectedCategoryId != null) setOf(selectedCategoryId) else emptySet()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(bottom = 16.dp),
    ) {
        PickerSheetHeader(
            title = stringResource(R.string.transaction_edit_category_label),
            onCreateNew = onCreateNew?.let { callback ->
                { callback(query.trim().takeIf(String::isNotEmpty)) }
            },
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
                if (recentChips.isNotEmpty()) {
                    item(key = "recent_categories") {
                        RecentCategoryChipsSection(
                            chips = recentChips,
                            selectedCategoryIds = selectedIdSet,
                            onSelectCategory = { onSelectCategory(it) },
                        )
                    }
                }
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
                            text = if (query.isBlank()) node.category.title else node.displayTitle,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }

@Preview(name = "Category Picker With Recent Light", showBackground = true)
@Composable
private fun CategoryPickerContentLightPreview() {
    val food = Category(id = CategoryId(1), title = "Food", type = CategoryType.EXPENSE)
    val groceries = Category(id = CategoryId(2), title = "Groceries", parentId = CategoryId(1), type = CategoryType.EXPENSE)
    val dining = Category(id = CategoryId(3), title = "Dining", parentId = CategoryId(1), type = CategoryType.EXPENSE)
    val salary = Category(id = CategoryId(4), title = "Salary", type = CategoryType.INCOME)
    val nodes = listOf(
        CategoryTreeNode(category = food, depth = 0, displayTitle = "Food"),
        CategoryTreeNode(category = groceries, depth = 1, displayTitle = "Food : Groceries"),
        CategoryTreeNode(category = dining, depth = 1, displayTitle = "Food : Dining"),
        CategoryTreeNode(category = salary, depth = 0, displayTitle = "Salary"),
    )
    FintozziTheme(darkTheme = false, dynamicColor = false) {
        Surface {
            CategoryPickerContent(
                categoryTree = nodes,
                selectedCategoryId = CategoryId(2),
                isSplitSelected = false,
                allowSplitOption = true,
                onSelectCategory = {},
                onSelectSplit = {},
                recentCategoryIds = listOf(CategoryId(2), CategoryId(3), CategoryId(4)),
                onCreateNew = {},
            )
        }
    }
}

@Composable
internal fun OriginalCurrencyPickerSheet(
    currencies: List<Currency>,
    accountCurrency: Currency?,
    selectedCurrencyId: CurrencyId?,
    onSelect: (CurrencyId?) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filteredCurrencies = remember(currencies, query) {
        FuzzySearchMatcher.filterAndRank(
            items = currencies,
            query = query,
            primaryText = { it.name },
            secondaryText = { "${it.title} ${it.symbol}" },
        )
    }

    ExpandedModalBottomSheet(onDismissRequest = onDismiss) {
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

@Composable
internal fun <T> SimpleEntityPickerSheet(
    title: String,
    noneLabel: String,
    options: List<SimplePickerOption<T>>,
    selectedId: T?,
    onSelect: (T?) -> Unit,
    onDismiss: () -> Unit,
    onCreateNew: ((initialTitle: String?) -> Unit)? = null,
) {
    ExpandedModalBottomSheet(onDismissRequest = onDismiss) {
        SimpleEntityPickerContent(
            title = title,
            noneLabel = noneLabel,
            options = options,
            selectedId = selectedId,
            onSelect = onSelect,
            onCreateNew = onCreateNew,
        )
    }
}

@Composable
private fun <T> SimpleEntityPickerContent(
    title: String,
    noneLabel: String,
    options: List<SimplePickerOption<T>>,
    selectedId: T?,
    onSelect: (T?) -> Unit,
    onCreateNew: ((initialTitle: String?) -> Unit)? = null,
) {
    var query by remember { mutableStateOf("") }
    val filteredOptions = remember(options, query) {
        FuzzySearchMatcher.filterAndRank(
            items = options,
            query = query,
            primaryText = { it.title },
            secondaryText = { it.subtitle },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(bottom = 16.dp),
    ) {
        PickerSheetHeader(
            title = title,
            onCreateNew = onCreateNew?.let { callback ->
                { callback(query.trim().takeIf(String::isNotEmpty)) }
            },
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

@Preview(name = "Payee Picker Light", showBackground = true)
@Composable
private fun PayeePickerContentLightPreview() {
    val options = listOf(
        SimplePickerOption(id = 1L, title = "Supermarket"),
        SimplePickerOption(id = 2L, title = "Coffee Shop"),
        SimplePickerOption(id = 3L, title = "Utility Company"),
    )
    FintozziTheme(darkTheme = false, dynamicColor = false) {
        Surface {
            SimpleEntityPickerContent(
                title = stringResource(R.string.transaction_edit_payee_label),
                noneLabel = stringResource(R.string.transaction_edit_no_payee),
                options = options,
                selectedId = 2L,
                onSelect = {},
                onCreateNew = {},
            )
        }
    }
}

@Composable
private fun AttributeListPickerSheet(
    title: String,
    options: List<String>,
    selectedValue: String?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filteredOptions = remember(options, query) {
        FuzzySearchMatcher.filterAndRank(
            items = options,
            query = query,
            primaryText = { it },
        )
    }

    ExpandedModalBottomSheet(onDismissRequest = onDismiss) {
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

@Composable
internal fun TransactionTagMultiPickerSheet(
    tags: List<Tag>,
    initialSelectedIds: Set<TagId>,
    onConfirm: (Set<TagId>) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedIds by remember(initialSelectedIds) { mutableStateOf(initialSelectedIds) }
    var query by remember { mutableStateOf("") }

    val filteredTags = remember(tags, query) {
        FuzzySearchMatcher.filterAndRank(
            items = tags,
            query = query,
            primaryText = { it.title.orEmpty() },
        )
    }

    ExpandedModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 12.dp, top = 4.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.transaction_edit_tags_picker_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (selectedIds.isEmpty()) {
                            stringResource(R.string.transaction_edit_no_tags)
                        } else {
                            pluralStringResource(
                                R.plurals.budget_edit_selected_count,
                                selectedIds.size,
                                selectedIds.size,
                            )
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (selectedIds.isNotEmpty()) {
                    TextButton(onClick = { selectedIds = emptySet() }) {
                        Text(text = stringResource(R.string.blotter_filter_clear))
                    }
                }
                TextButton(
                    onClick = {
                        onConfirm(selectedIds)
                        onDismiss()
                    },
                ) {
                    Text(text = stringResource(R.string.blotter_filter_done))
                }
            }

            if (tags.size >= 6) {
                PickerSearchField(
                    query = query,
                    onQueryChange = { query = it },
                )
            }
            HorizontalDivider(thickness = Dp.Hairline)

            if (filteredTags.isEmpty()) {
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
                    items(filteredTags, key = { it.id.value }) { tag ->
                        val isChecked = tag.id in selectedIds
                        ListItem(
                            onClick = {
                                selectedIds = if (isChecked) {
                                    selectedIds - tag.id
                                } else {
                                    selectedIds + tag.id
                                }
                            },
                            leadingContent = {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = null,
                                )
                            },
                            trailingContent = if (tag.color != null) {
                                { TagColorDot(colorArgb = tag.color) }
                            } else {
                                null
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        ) {
                            Text(
                                text = tag.displayTitle(),
                                fontWeight = if (isChecked) FontWeight.SemiBold else FontWeight.Normal,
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

@Composable
internal fun SplitEditorBottomSheet(
    parentState: TransactionEditUiState,
    editor: SplitEditorDialogState,
    onCategorySelected: (CategoryId?) -> Unit,
    onTransferDirectionChanged: (Boolean) -> Unit = {},
    onToAccountSelected: (AccountId) -> Unit,
    onFromAmountChanged: (String) -> Unit,
    onExpenseSignChanged: (Boolean) -> Unit,
    onToAmountChanged: (String) -> Unit,
    onRateChanged: (String) -> Unit,
    onDownloadRateClick: () -> Unit = {},
    onTagsSelected: (Set<TagId>) -> Unit,
    onNoteChanged: (String) -> Unit,
    onAttributeValueChanged: (AttributeId, String?) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
    onCreateNewCategory: ((initialTitle: String?) -> Unit)? = null,
) {
    var showCategoryPicker by remember { mutableStateOf(false) }
    var showToAccountPicker by remember { mutableStateOf(false) }
    var showTagPicker by remember { mutableStateOf(false) }

    val locale = LocalLocale.current.platformLocale
    val currenciesById = parentState.currenciesById
    val primaryCurrency = parentState.primaryCurrency
    val toAccount = editor.toAccountId?.let { id -> parentState.accounts.firstOrNull { it.id == id } }
    val toCurrency = toAccount?.currencyId?.let { currenciesById[it] }
    val isSplitMultiCurrency = editor.isTransfer &&
        primaryCurrency != null &&
        toCurrency != null &&
        primaryCurrency.id != toCurrency.id

    val currentSignedFrom = MoneyFormatter.parseAmountToMinorUnits(editor.fromAmountText, primaryCurrency)
        ?.takeIf { !it.isNegative }
        ?.let { mag ->
            when {
                mag.isZero -> Amount.ZERO
                editor.isTransfer -> if (editor.isIncomingTransfer) mag else -mag
                editor.isExpense -> -mag
                else -> mag
            }
        } ?: Amount.ZERO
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

    ExpandedModalBottomSheet(onDismissRequest = onDismiss) {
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
                    color = if (remainingUnsplit.isZero) {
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
                        color = if (remainingUnsplit.isZero) {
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
                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        SegmentedButton(
                            selected = !editor.isIncomingTransfer,
                            onClick = { onTransferDirectionChanged(false) },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                            label = { Text(stringResource(R.string.transaction_edit_split_transfer_out)) },
                        )
                        SegmentedButton(
                            selected = editor.isIncomingTransfer,
                            onClick = { onTransferDirectionChanged(true) },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                            label = { Text(stringResource(R.string.transaction_edit_split_transfer_in)) },
                        )
                    }

                    val accountLabelRes = if (editor.isIncomingTransfer) {
                        R.string.transaction_edit_account_from_label
                    } else {
                        R.string.transaction_edit_account_to_label
                    }
                    val toAccountErrorText = when {
                        editor.sameAccountError -> stringResource(R.string.transaction_edit_same_account_error)
                        editor.toAccountError -> stringResource(
                            if (editor.isIncomingTransfer) {
                                R.string.transaction_edit_account_from_error
                            } else {
                                R.string.transaction_edit_account_to_error
                            },
                        )
                        else -> null
                    }
                    EntitySelectorField(
                        label = stringResource(accountLabelRes),
                        value = toAccount?.title ?: stringResource(R.string.transaction_edit_account_select),
                        leadingIcon = Icons.Default.AccountBalanceWallet,
                        isPlaceholder = toAccount == null,
                        isError = editor.toAccountError || editor.sameAccountError,
                        errorText = toAccountErrorText,
                        onClick = { showToAccountPicker = true },
                    )

                    val fromLabel = if (isSplitMultiCurrency) {
                        stringResource(
                            if (editor.isIncomingTransfer) {
                                R.string.transaction_edit_amount_to_label
                            } else {
                                R.string.transaction_edit_amount_from_label
                            },
                            primaryCurrency.name,
                        )
                    } else if (primaryCurrency != null) {
                        stringResource(R.string.transaction_edit_amount_with_currency_label, primaryCurrency.name)
                    } else {
                        stringResource(R.string.transaction_edit_amount_label)
                    }
                    AmountInputRow(
                        label = fromLabel,
                        amountText = editor.fromAmountText,
                        currency = primaryCurrency,
                        isError = editor.fromAmountError,
                        supportingText = if (editor.fromAmountError) {
                            stringResource(R.string.transaction_edit_amount_error)
                        } else {
                            null
                        },
                        onAmountChanged = onFromAmountChanged,
                        showSignToggle = false,
                    )

                    if (isSplitMultiCurrency) {
                        val counterpartyAmountLabel = stringResource(
                            if (editor.isIncomingTransfer) {
                                R.string.transaction_edit_amount_from_label
                            } else {
                                R.string.transaction_edit_amount_to_label
                            },
                            toCurrency.name,
                        )
                        AmountInputRow(
                            label = counterpartyAmountLabel,
                            amountText = editor.toAmountText,
                            currency = toCurrency,
                            isError = editor.toAmountError,
                            supportingText = if (editor.toAmountError) {
                                stringResource(R.string.transaction_edit_amount_error)
                            } else {
                                null
                            },
                            onAmountChanged = onToAmountChanged,
                            showSignToggle = false,
                        )
                        val splitRateErrorMessage = editor.rateDownloadError?.let { raw ->
                            val detail = raw.ifBlank {
                                stringResource(R.string.exchange_rate_download_unknown_error)
                            }
                            stringResource(R.string.exchange_rate_download_single_error, detail)
                        }
                        ExchangeRateSection(
                            rateText = editor.rateText,
                            fromCurrency = primaryCurrency,
                            toCurrency = toCurrency,
                            onRateChanged = onRateChanged,
                            isDownloadingRate = editor.isDownloadingRate,
                            onDownloadRateClick = onDownloadRateClick,
                            downloadErrorMessage = splitRateErrorMessage,
                        )
                    }
                } else {
                    val selectedCategory = editor.categoryId?.let { id ->
                        parentState.categories.firstOrNull { it.id == id }
                    }
                    EntitySelectorField(
                        label = stringResource(R.string.transaction_edit_category_label),
                        value = selectedCategory?.let { parentState.categoryDisplayName(it.id) ?: it.title }
                            ?: stringResource(R.string.blotter_no_category),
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
                    AmountInputRow(
                        label = amountLabel,
                        amountText = editor.fromAmountText,
                        currency = primaryCurrency,
                        isError = editor.fromAmountError,
                        supportingText = if (editor.fromAmountError) {
                            stringResource(R.string.transaction_edit_amount_error)
                        } else {
                            null
                        },
                        onAmountChanged = onFromAmountChanged,
                        showSignToggle = true,
                        isNegative = editor.isExpense,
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

                if (parentState.showSplitTagField) {
                    val selectedTagNames = remember(parentState.tags, editor.tagIds) {
                        parentState.tags
                            .filter { it.id in editor.tagIds }
                            .map { it.displayTitle() }
                    }
                    EntitySelectorField(
                        label = stringResource(R.string.transaction_edit_tags_label),
                        value = if (selectedTagNames.isEmpty()) {
                            stringResource(R.string.transaction_edit_no_tags)
                        } else {
                            selectedTagNames.joinToString(", ")
                        },
                        leadingIcon = Icons.AutoMirrored.Filled.Label,
                        isPlaceholder = selectedTagNames.isEmpty(),
                        valueMaxLines = 2,
                        onClick = { showTagPicker = true },
                        onClear = if (editor.tagIds.isNotEmpty()) {
                            { onTagsSelected(emptySet()) }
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
            recentCategoryIds = parentState.recentCategoryIds,
            onCreateNew = onCreateNewCategory?.let { callback ->
                { initialTitle ->
                    showCategoryPicker = false
                    callback(initialTitle)
                }
            },
        )
    }

    if (showToAccountPicker) {
        AccountPickerSheet(
            title = stringResource(
                if (editor.isIncomingTransfer) {
                    R.string.transaction_edit_account_from_label
                } else {
                    R.string.transaction_edit_account_to_label
                },
            ),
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

    if (showTagPicker && parentState.showSplitTagField) {
        TransactionTagMultiPickerSheet(
            tags = parentState.tags,
            initialSelectedIds = editor.tagIds,
            onConfirm = onTagsSelected,
            onDismiss = { showTagPicker = false },
        )
    }
}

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
    val initialDate = remember(zoned) {
        KxLocalDate(zoned.year, zoned.monthValue, zoned.dayOfMonth)
    }

    LocalDatePickerDialog(
        initialDate = initialDate,
        onDateSelected = { picked ->
            val pickedDate = LocalDate.of(picked.year, picked.month.ordinal + 1, picked.day)
            val updatedZoned = ZonedDateTime.of(pickedDate, zoned.toLocalTime(), zone)
            onDateSelected(Instant.fromEpochMilliseconds(updatedZoned.toInstant().toEpochMilli()))
            onDismiss()
        },
        onDismiss = onDismiss,
        confirmLabelRes = R.string.transaction_edit_dialog_confirm,
        dismissLabelRes = R.string.transaction_edit_dialog_cancel,
    )
}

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
