package dev.jmakovicka.fintozzi.ui.budgets.impl

import android.content.res.Resources
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.blotter.CategoryTreeNode
import dev.jmakovicka.fintozzi.data.budget.BudgetRecurInterval
import dev.jmakovicka.fintozzi.data.budget.BudgetRecurPeriod
import dev.jmakovicka.fintozzi.data.budget.BudgetRecurrence
import dev.jmakovicka.fintozzi.data.format.MoneyFormatter
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Tag
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.ui.common.ExpandedModalBottomSheet
import dev.jmakovicka.fintozzi.ui.common.FuzzySearchMatcher
import dev.jmakovicka.fintozzi.ui.common.LocalDatePickerDialog
import dev.jmakovicka.fintozzi.ui.common.PickerSearchField
import dev.jmakovicka.fintozzi.ui.common.TagColorDot
import dev.jmakovicka.fintozzi.ui.common.displayTitle
import dev.jmakovicka.fintozzi.ui.common.formatLocalDate
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun BudgetScopePickerSheet(
    currencies: List<Currency>,
    accounts: List<Account>,
    currenciesById: Map<CurrencyId, Currency>,
    selectedScope: BudgetScope?,
    onSelect: (BudgetScope) -> Unit,
    onDismiss: () -> Unit,
) {
    val locale = LocalLocale.current.platformLocale
    var query by remember { mutableStateOf("") }

    val filteredCurrencies = remember(currencies, query) {
        FuzzySearchMatcher.filterAndRank(
            items = currencies,
            query = query,
            primaryText = { it.name },
            secondaryText = { listOfNotNull(it.title, it.symbol).joinToString(" ").ifBlank { null } },
        )
    }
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
    val totalCount = currencies.size + accounts.size

    ExpandedModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            Text(
                text = stringResource(R.string.budget_edit_scope_label),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
            )
            if (totalCount >= 6) {
                PickerSearchField(
                    query = query,
                    onQueryChange = { query = it },
                )
            }
            HorizontalDivider(thickness = Dp.Hairline)

            if (filteredCurrencies.isEmpty() && filteredAccounts.isEmpty()) {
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
                        .heightIn(max = 440.dp),
                ) {
                    if (filteredCurrencies.isNotEmpty()) {
                        item(key = "header_currencies") {
                            Text(
                                text = stringResource(R.string.budget_edit_scope_currencies_header),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(
                                    start = 24.dp,
                                    end = 24.dp,
                                    top = 12.dp,
                                    bottom = 4.dp,
                                ),
                            )
                        }
                        items(filteredCurrencies, key = { "curr_${it.id.value}" }) { currency ->
                            val scope = BudgetScope.CurrencyScope(currency.id)
                            val isSelected = selectedScope == scope
                            val subtitle = listOfNotNull(
                                currency.title.takeIf { it.isNotBlank() && it != currency.name },
                                currency.symbol.takeIf { it.isNotBlank() && it != currency.name },
                            ).joinToString(" · ")

                            ListItem(
                                onClick = { onSelect(scope) },
                                leadingContent = {
                                    Icon(
                                        imageVector = Icons.Default.CurrencyExchange,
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
                                    text = stringResource(
                                        R.string.budget_all_accounts_in_currency,
                                        currency.name,
                                    ),
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    if (filteredAccounts.isNotEmpty()) {
                        item(key = "header_accounts") {
                            if (filteredCurrencies.isNotEmpty()) {
                                HorizontalDivider(
                                    thickness = Dp.Hairline,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                            Text(
                                text = stringResource(R.string.budget_edit_scope_accounts_header),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(
                                    start = 24.dp,
                                    end = 24.dp,
                                    top = 12.dp,
                                    bottom = 4.dp,
                                ),
                            )
                        }
                        items(filteredAccounts, key = { "acct_${it.id.value}" }) { account ->
                            val scope = BudgetScope.AccountScope(account.id)
                            val isSelected = selectedScope == scope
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
                                onClick = { onSelect(scope) },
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
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontFeatureSettings = "tnum",
                                            ),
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
}

@Composable
internal fun BudgetCategoryMultiPickerSheet(
    categoryTree: List<CategoryTreeNode>,
    initialSelectedIds: Set<CategoryId>,
    onConfirm: (Set<CategoryId>) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedIds by remember(initialSelectedIds) { mutableStateOf(initialSelectedIds) }
    var query by remember { mutableStateOf("") }

    val filteredNodes = remember(categoryTree, query) {
        if (query.isBlank()) {
            categoryTree
        } else {
            FuzzySearchMatcher.filterAndRank(
                items = categoryTree,
                query = query,
                primaryText = { it.category.title },
                secondaryText = { node -> node.displayTitle.takeIf { it != node.category.title } },
            )
        }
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
                        text = stringResource(R.string.budget_edit_categories_picker_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (selectedIds.isEmpty()) {
                            stringResource(R.string.budget_all_categories)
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
                    Text(text = stringResource(R.string.budget_edit_done))
                }
            }

            if (categoryTree.size >= 6) {
                PickerSearchField(
                    query = query,
                    onQueryChange = { query = it },
                )
            }
            HorizontalDivider(thickness = Dp.Hairline)

            if (filteredNodes.isEmpty()) {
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
                    items(filteredNodes, key = { it.category.id.value }) { node ->
                        val isChecked = node.category.id in selectedIds
                        val indentDp = if (query.isBlank()) (node.depth.coerceAtMost(5) * 16).dp else 0.dp
                        val typeLabel = if (node.category.type == CategoryType.INCOME) {
                            stringResource(R.string.transaction_edit_category_type_income)
                        } else {
                            stringResource(R.string.transaction_edit_category_type_expense)
                        }

                        ListItem(
                            onClick = {
                                selectedIds = if (isChecked) {
                                    selectedIds - node.category.id
                                } else {
                                    selectedIds + node.category.id
                                }
                            },
                            leadingContent = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (indentDp > 0.dp) {
                                        Spacer(modifier = Modifier.width(indentDp))
                                    }
                                    Checkbox(
                                        checked = isChecked,
                                        onCheckedChange = null,
                                    )
                                }
                            },
                            supportingContent = if (node.depth == 0) {
                                {
                                    Text(
                                        text = typeLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            } else {
                                null
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        ) {
                            Text(
                                text = if (query.isBlank()) node.category.title else node.displayTitle,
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
internal fun BudgetTagMultiPickerSheet(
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
                        text = stringResource(R.string.budget_edit_tags_picker_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (selectedIds.isEmpty()) {
                            stringResource(R.string.budget_edit_tags_all)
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
                    Text(text = stringResource(R.string.budget_edit_done))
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
internal fun BudgetRecurrenceBottomSheet(
    initialRecurrence: BudgetRecurrence,
    onConfirm: (BudgetRecurrence) -> Unit,
    onDismiss: () -> Unit,
) {
    ExpandedModalBottomSheet(onDismissRequest = onDismiss) {
        BudgetRecurrenceSheetContent(
            initialRecurrence = initialRecurrence,
            onConfirm = { updated ->
                onConfirm(updated)
                onDismiss()
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun BudgetRecurrenceSheetContent(
    initialRecurrence: BudgetRecurrence,
    onConfirm: (BudgetRecurrence) -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalLocale.current.platformLocale
    val dateFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            .withLocale(locale)
            .withZone(ZoneOffset.UTC)
    }

    var interval by remember(initialRecurrence) { mutableStateOf(initialRecurrence.interval) }
    var startDate by remember(initialRecurrence) { mutableStateOf(initialRecurrence.startDate) }
    var period by remember(initialRecurrence) { mutableStateOf(initialRecurrence.period) }
    var stopsOnDate by remember(initialRecurrence) { mutableStateOf(initialRecurrence.stopsOnDate) }
    var timesText by remember(initialRecurrence) {
        mutableStateOf(initialRecurrence.times.coerceAtLeast(1).toString())
    }
    var everyXDaysText by remember(initialRecurrence) {
        mutableStateOf(initialRecurrence.everyXDays.coerceAtLeast(1).toString())
    }
    var pickingStartDate by remember { mutableStateOf(false) }
    var pickingStopDate by remember { mutableStateOf(false) }

    val parsedTimes = timesText.trim().toIntOrNull()
    val parsedEveryXDays = everyXDaysText.trim().toIntOrNull()
    val timesInvalid = interval.isRecurring &&
        period == BudgetRecurPeriod.EXACTLY_TIMES &&
        (parsedTimes == null || parsedTimes !in 1..BudgetRecurrence.MAX_GENERATED_PERIODS)
    val daysInvalid = interval == BudgetRecurInterval.EVERY_X_DAY &&
        (parsedEveryXDays == null || parsedEveryXDays < 1)
    val dateInvalid = (interval == BudgetRecurInterval.NO_RECUR ||
        period == BudgetRecurPeriod.STOPS_ON_DATE) &&
        stopsOnDate < startDate

    val candidateRecurrence = BudgetRecurrence(
        interval = interval,
        startDate = startDate,
        period = if (interval == BudgetRecurInterval.NO_RECUR) BudgetRecurPeriod.STOPS_ON_DATE else period,
        stopsOnDate = stopsOnDate,
        times = parsedTimes?.coerceIn(1, BudgetRecurrence.MAX_GENERATED_PERIODS) ?: 1,
        everyXDays = parsedEveryXDays?.coerceAtLeast(1) ?: 1,
        firstDay = initialRecurrence.firstDay,
        secondDay = initialRecurrence.secondDay,
    )
    val isValid = !timesInvalid && !daysInvalid && !dateInvalid
    val previewPeriods = remember(candidateRecurrence, isValid) {
        if (isValid) candidateRecurrence.generatePeriods(TimeZone.UTC) else emptyList()
    }

    val intervalOptions = listOf(
        BudgetRecurInterval.NO_RECUR,
        BudgetRecurInterval.WEEKLY,
        BudgetRecurInterval.MONTHLY,
        BudgetRecurInterval.YEARLY,
        BudgetRecurInterval.DAILY,
        BudgetRecurInterval.EVERY_X_DAY,
        BudgetRecurInterval.SEMI_MONTHLY,
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = stringResource(R.string.budget_recur_sheet_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )

        // Repeat interval
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = stringResource(R.string.budget_recur_interval_label),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                intervalOptions.forEach { option ->
                    val selected = interval == option
                    FilterChip(
                        selected = selected,
                        onClick = {
                            interval = option
                            if (option == BudgetRecurInterval.NO_RECUR) {
                                period = BudgetRecurPeriod.STOPS_ON_DATE
                            }
                        },
                        label = { Text(text = stringResource(option.chipLabelRes())) },
                        leadingIcon = if (selected) {
                            { Icon(Icons.Default.Check, contentDescription = null) }
                        } else {
                            null
                        },
                    )
                }
            }
        }

        if (interval == BudgetRecurInterval.EVERY_X_DAY) {
            OutlinedTextField(
                value = everyXDaysText,
                onValueChange = { input ->
                    if (input.length <= 4 && input.all(Char::isDigit)) {
                        everyXDaysText = input
                    }
                },
                label = { Text(stringResource(R.string.budget_recur_days_count_label)) },
                singleLine = true,
                isError = daysInvalid,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        HorizontalDivider(thickness = Dp.Hairline, color = MaterialTheme.colorScheme.outlineVariant)

        // Start date
        OutlinedButton(
            onClick = { pickingStartDate = true },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(
                imageVector = Icons.Default.CalendarToday,
                contentDescription = null,
                modifier = Modifier
                    .padding(end = 8.dp)
                    .size(18.dp),
            )
            Text(
                text = "${stringResource(R.string.budget_recur_start_date)}: ${
                    formatLocalDate(startDate, dateFormatter)
                }",
            )
        }

        // End condition
        if (interval.isRecurring) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val options = listOf(
                    BudgetRecurPeriod.STOPS_ON_DATE to R.string.budget_recur_stops_on_date,
                    BudgetRecurPeriod.EXACTLY_TIMES to R.string.budget_recur_exactly_times,
                )
                options.forEachIndexed { index, (option, labelRes) ->
                    SegmentedButton(
                        selected = period == option,
                        onClick = { period = option },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                    ) {
                        Text(text = stringResource(labelRes), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        if (!interval.isRecurring || period == BudgetRecurPeriod.STOPS_ON_DATE) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(
                    onClick = { pickingStopDate = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = Icons.Default.CalendarToday,
                        contentDescription = null,
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .size(18.dp),
                    )
                    Text(
                        text = "${stringResource(R.string.budget_recur_end_date)}: ${
                            formatLocalDate(stopsOnDate, dateFormatter)
                        }",
                    )
                }
                if (dateInvalid) {
                    Text(
                        text = stringResource(R.string.budget_recur_date_error),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        } else {
            OutlinedTextField(
                value = timesText,
                onValueChange = { input ->
                    if (input.length <= 3 && input.all(Char::isDigit)) {
                        timesText = input
                    }
                },
                label = { Text(stringResource(R.string.budget_recur_times_label)) },
                singleLine = true,
                isError = timesInvalid,
                supportingText = if (timesInvalid) {
                    {
                        Text(
                            stringResource(
                                R.string.budget_recur_times_error,
                                BudgetRecurrence.MAX_GENERATED_PERIODS,
                            ),
                        )
                    }
                } else {
                    null
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // Live preview card
        if (previewPeriods.isNotEmpty()) {
            val firstStart = previewPeriods.first().startDate.toLocalDateTime(TimeZone.UTC).date
            val lastEnd = previewPeriods.last().endDate.toLocalDateTime(TimeZone.UTC).date
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(Dp.Hairline, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.EventRepeat,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = pluralStringResource(
                                R.plurals.budget_recur_preview_periods,
                                previewPeriods.size,
                                previewPeriods.size,
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "${formatLocalDate(firstStart, dateFormatter)} – ${
                                formatLocalDate(lastEnd, dateFormatter)
                            }",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        Button(
            onClick = { onConfirm(candidateRecurrence) },
            enabled = isValid,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(text = stringResource(R.string.budget_edit_done))
        }
    }

    if (pickingStartDate) {
        LocalDatePickerDialog(
            initialDate = startDate,
            onDateSelected = { picked ->
                startDate = picked
                if (stopsOnDate < picked) {
                    stopsOnDate = picked
                }
                pickingStartDate = false
            },
            onDismiss = { pickingStartDate = false },
            confirmLabelRes = R.string.blotter_filter_apply,
        )
    }

    if (pickingStopDate) {
        LocalDatePickerDialog(
            initialDate = stopsOnDate,
            onDateSelected = { picked ->
                stopsOnDate = picked
                pickingStopDate = false
            },
            onDismiss = { pickingStopDate = false },
            confirmLabelRes = R.string.blotter_filter_apply,
        )
    }
}

private fun BudgetRecurInterval.chipLabelRes(): Int = when (this) {
    BudgetRecurInterval.NO_RECUR -> R.string.budget_recur_no_recur
    BudgetRecurInterval.DAILY -> R.string.budget_recur_daily
    BudgetRecurInterval.EVERY_X_DAY -> R.string.budget_recur_every_x_days_label
    BudgetRecurInterval.WEEKLY -> R.string.budget_recur_weekly
    BudgetRecurInterval.SEMI_MONTHLY -> R.string.budget_recur_semi_monthly
    BudgetRecurInterval.MONTHLY -> R.string.budget_recur_monthly
    BudgetRecurInterval.YEARLY -> R.string.budget_recur_yearly
}

internal fun formatBudgetRecurrenceInterval(
    recurrence: BudgetRecurrence,
    resources: Resources,
): String = when (recurrence.interval) {
    BudgetRecurInterval.NO_RECUR -> resources.getString(R.string.budget_recur_no_recur)
    BudgetRecurInterval.DAILY -> resources.getString(R.string.budget_recur_daily)
    BudgetRecurInterval.EVERY_X_DAY -> resources.getString(
        R.string.budget_recur_every_x_days,
        recurrence.everyXDays.coerceAtLeast(1),
    )
    BudgetRecurInterval.WEEKLY -> resources.getString(R.string.budget_recur_weekly)
    BudgetRecurInterval.SEMI_MONTHLY -> resources.getString(R.string.budget_recur_semi_monthly)
    BudgetRecurInterval.MONTHLY -> resources.getString(R.string.budget_recur_monthly)
    BudgetRecurInterval.YEARLY -> resources.getString(R.string.budget_recur_yearly)
}

internal fun formatBudgetRecurrenceSummary(
    recurrence: BudgetRecurrence,
    dateFormatter: DateTimeFormatter,
    resources: Resources,
): String {
    val startStr = formatLocalDate(recurrence.startDate, dateFormatter)
    if (!recurrence.isRecurring) {
        val endStr = formatLocalDate(recurrence.stopsOnDate, dateFormatter)
        return resources.getString(R.string.budget_recur_summary_single, startStr, endStr)
    }

    val intervalLabel = formatBudgetRecurrenceInterval(recurrence, resources)
    return when (recurrence.period) {
        BudgetRecurPeriod.STOPS_ON_DATE -> {
            val endStr = formatLocalDate(recurrence.stopsOnDate, dateFormatter)
            resources.getString(R.string.budget_recur_summary_until, intervalLabel, startStr, endStr)
        }
        BudgetRecurPeriod.EXACTLY_TIMES -> {
            val count = recurrence.times.coerceAtLeast(1)
            resources.getQuantityString(
                R.plurals.budget_recur_summary_times,
                count,
                intervalLabel,
                startStr,
                count,
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun BudgetRecurrenceSheetPreview() {
    FintozziTheme {
        Surface {
            BudgetRecurrenceSheetContent(
                initialRecurrence = BudgetRecurrence(
                    interval = BudgetRecurInterval.MONTHLY,
                    startDate = LocalDate(2026, 11, 1),
                    period = BudgetRecurPeriod.EXACTLY_TIMES,
                    stopsOnDate = LocalDate(2027, 10, 31),
                    times = 12,
                ),
                onConfirm = {},
            )
        }
    }
}
