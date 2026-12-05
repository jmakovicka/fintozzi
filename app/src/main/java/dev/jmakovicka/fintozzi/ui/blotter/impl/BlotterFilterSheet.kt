package dev.jmakovicka.fintozzi.ui.blotter.impl

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterCriteria
import dev.jmakovicka.fintozzi.data.blotter.BlotterPeriod
import dev.jmakovicka.fintozzi.data.blotter.BlotterSortOrder
import dev.jmakovicka.fintozzi.data.blotter.PeriodPreset
import dev.jmakovicka.fintozzi.data.preferences.FiscalYearStart
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.ui.common.BlotterPeriodSelector
import dev.jmakovicka.fintozzi.ui.common.ExpandedModalBottomSheet
import dev.jmakovicka.fintozzi.ui.common.FuzzySearchMatcher
import dev.jmakovicka.fintozzi.ui.common.PickerSearchField
import dev.jmakovicka.fintozzi.ui.common.TagColorDot
import dev.jmakovicka.fintozzi.ui.common.formatPeriodLabel
import dev.jmakovicka.fintozzi.ui.common.indicatorColor
import dev.jmakovicka.fintozzi.ui.common.statusLabelRes
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import dev.jmakovicka.fintozzi.ui.theme.LocalFintozziColors
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.time.Clock

internal enum class BlotterFilterPage {
    OVERVIEW,
    PERIOD,
    ACCOUNT,
    CURRENCY,
    CATEGORIES,
    PAYEES,
    TAGS,
    NOTE,
    STATUS,
}

@Composable
internal fun BlotterFilterBottomSheet(
    currentFilter: BlotterFilterCriteria,
    options: BlotterFilterOptions,
    initialPage: BlotterFilterPage = BlotterFilterPage.OVERVIEW,
    showPeriodFilter: Boolean = true,
    showSortOrder: Boolean = true,
    firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
    fiscalYearStart: FiscalYearStart = FiscalYearStart.DEFAULT,
    onApply: (BlotterFilterCriteria) -> Unit,
    onDismiss: () -> Unit,
) {
    ExpandedModalBottomSheet(onDismissRequest = onDismiss) {
        BlotterFilterSheetContent(
            initialFilter = currentFilter,
            options = options,
            initialPage = initialPage,
            showPeriodFilter = showPeriodFilter,
            showSortOrder = showSortOrder,
            firstDayOfWeek = firstDayOfWeek,
            fiscalYearStart = fiscalYearStart,
            onApply = onApply,
            onDismiss = onDismiss,
        )
    }
}

@Composable
internal fun BlotterFilterSheetContent(
    initialFilter: BlotterFilterCriteria,
    options: BlotterFilterOptions,
    initialPage: BlotterFilterPage = BlotterFilterPage.OVERVIEW,
    showPeriodFilter: Boolean = true,
    showSortOrder: Boolean = true,
    firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
    fiscalYearStart: FiscalYearStart = FiscalYearStart.DEFAULT,
    onApply: (BlotterFilterCriteria) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var draft by remember(initialFilter) { mutableStateOf(initialFilter) }
    var currentPage by remember(initialPage, showPeriodFilter) {
        mutableStateOf(
            if (!showPeriodFilter && initialPage == BlotterFilterPage.PERIOD) {
                BlotterFilterPage.OVERVIEW
            } else {
                initialPage
            },
        )
    }

    val locale = LocalLocale.current.platformLocale
    val dateFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            .withLocale(locale)
            .withZone(ZoneId.systemDefault())
    }
    val today = remember {
        Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding(),
    ) {
        when (currentPage) {
            BlotterFilterPage.OVERVIEW -> FilterOverviewPage(
                draft = draft,
                options = options,
                dateFormatter = dateFormatter,
                showPeriodFilter = showPeriodFilter,
                showSortOrder = showSortOrder,
                onOpenPage = { currentPage = it },
                onUpdateDraft = { draft = it },
                onClearAll = { draft = BlotterFilterCriteria.EMPTY },
                onCancel = onDismiss,
                onApply = { onApply(draft) },
            )

            BlotterFilterPage.PERIOD -> PeriodPickerPage(
                selectedPeriod = draft.period,
                today = today,
                firstDayOfWeek = firstDayOfWeek,
                fiscalYearStart = fiscalYearStart,
                dateFormatter = dateFormatter,
                onSelectPeriod = { period ->
                    draft = draft.copy(period = period)
                    currentPage = BlotterFilterPage.OVERVIEW
                },
                onClear = {
                    draft = draft.copy(period = null)
                    currentPage = BlotterFilterPage.OVERVIEW
                },
                onBack = { currentPage = BlotterFilterPage.OVERVIEW },
            )

            BlotterFilterPage.ACCOUNT -> SingleChoiceSearchPickerPage(
                title = stringResource(R.string.blotter_filter_account),
                items = options.accounts,
                selectedKey = draft.accountId,
                keyOf = { it.id },
                labelOf = { account ->
                    if (account.isActive) {
                        account.title
                    } else {
                        "${account.title} · ${stringResource(R.string.account_closed_label)}"
                    }
                },
                trailingTextOf = { it.currencySymbol.takeIf(String::isNotEmpty) },
                searchTextOf = { it.title },
                onSelect = { id ->
                    draft = draft.copy(accountId = id)
                    currentPage = BlotterFilterPage.OVERVIEW
                },
                onClear = {
                    draft = draft.copy(accountId = null)
                    currentPage = BlotterFilterPage.OVERVIEW
                },
                onBack = { currentPage = BlotterFilterPage.OVERVIEW },
            )

            BlotterFilterPage.CURRENCY -> SingleChoiceSearchPickerPage(
                title = stringResource(R.string.blotter_filter_currency),
                items = options.currencies,
                selectedKey = draft.currencyId,
                keyOf = { it.id },
                labelOf = { "${it.name} — ${it.title}" },
                trailingTextOf = { it.symbol.takeIf(String::isNotEmpty) },
                searchTextOf = { "${it.name} ${it.title} ${it.symbol}" },
                onSelect = { id ->
                    draft = draft.copy(currencyId = id)
                    currentPage = BlotterFilterPage.OVERVIEW
                },
                onClear = {
                    draft = draft.copy(currencyId = null)
                    currentPage = BlotterFilterPage.OVERVIEW
                },
                onBack = { currentPage = BlotterFilterPage.OVERVIEW },
            )

            BlotterFilterPage.CATEGORIES -> CategoryMultiPickerPage(
                categories = options.categories,
                recentCategoryIds = options.recentCategoryIds,
                selectedIds = draft.categoryIds,
                includeNoCategory = draft.includeNoCategory,
                includeSubCategories = draft.includeSubCategories,
                onToggle = { id ->
                    val next = if (id in draft.categoryIds) draft.categoryIds - id else draft.categoryIds + id
                    draft = draft.copy(categoryIds = next)
                },
                onToggleNoCategory = {
                    draft = draft.copy(includeNoCategory = !draft.includeNoCategory)
                },
                onToggleIncludeSubCategories = {
                    draft = draft.copy(includeSubCategories = !draft.includeSubCategories)
                },
                onClear = {
                    draft = draft.copy(
                        categoryIds = emptySet(),
                        includeNoCategory = false,
                        includeSubCategories = true,
                    )
                },
                onDone = { currentPage = BlotterFilterPage.OVERVIEW },
            )

            BlotterFilterPage.PAYEES -> MultiChoiceSearchPickerPage(
                title = stringResource(R.string.blotter_filter_payees),
                items = options.payees,
                selectedKeys = draft.payeeIds,
                keyOf = { it.id },
                labelOf = { it.title },
                secondarySearchTextOf = { it.searchKeywords },
                isActiveOf = { it.isActive },
                noneOptionLabel = stringResource(R.string.blotter_no_payee),
                includeNoneOption = draft.includeNoPayee,
                onToggleNoneOption = {
                    draft = draft.copy(includeNoPayee = !draft.includeNoPayee)
                },
                onToggle = { id ->
                    val next = if (id in draft.payeeIds) draft.payeeIds - id else draft.payeeIds + id
                    draft = draft.copy(payeeIds = next)
                },
                onClear = {
                    draft = draft.copy(
                        payeeIds = emptySet(),
                        includeNoPayee = false,
                    )
                },
                onDone = { currentPage = BlotterFilterPage.OVERVIEW },
            )

            BlotterFilterPage.TAGS -> MultiChoiceSearchPickerPage(
                title = stringResource(R.string.blotter_filter_tags),
                items = options.tags,
                selectedKeys = draft.tagIds,
                keyOf = { it.id },
                labelOf = { it.title },
                isActiveOf = { it.isActive },
                colorOf = { it.color },
                onToggle = { id ->
                    val next = if (id in draft.tagIds) draft.tagIds - id else draft.tagIds + id
                    draft = draft.copy(tagIds = next)
                },
                onClear = { draft = draft.copy(tagIds = emptySet()) },
                onDone = { currentPage = BlotterFilterPage.OVERVIEW },
            )

            BlotterFilterPage.NOTE -> NotePickerPage(
                initialNote = draft.noteQuery.orEmpty(),
                onApplyNote = { text ->
                    draft = draft.copy(noteQuery = text.trim().takeIf(String::isNotEmpty))
                    currentPage = BlotterFilterPage.OVERVIEW
                },
                onClear = {
                    draft = draft.copy(noteQuery = null)
                    currentPage = BlotterFilterPage.OVERVIEW
                },
                onBack = { currentPage = BlotterFilterPage.OVERVIEW },
            )

            BlotterFilterPage.STATUS -> StatusPickerPage(
                selectedStatuses = draft.statuses,
                onToggle = { status ->
                    val next = if (status in draft.statuses) draft.statuses - status else draft.statuses + status
                    draft = draft.copy(statuses = next)
                },
                onClear = { draft = draft.copy(statuses = emptySet()) },
                onDone = { currentPage = BlotterFilterPage.OVERVIEW },
            )
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.FilterOverviewPage(
    draft: BlotterFilterCriteria,
    options: BlotterFilterOptions,
    dateFormatter: DateTimeFormatter,
    showPeriodFilter: Boolean,
    showSortOrder: Boolean,
    onOpenPage: (BlotterFilterPage) -> Unit,
    onUpdateDraft: (BlotterFilterCriteria) -> Unit,
    onClearAll: () -> Unit,
    onCancel: () -> Unit,
    onApply: () -> Unit,
) {
    val noFilterLabel = stringResource(R.string.blotter_filter_no_filter)

    val periodSummary = draft.period?.let { formatPeriodLabel(it, dateFormatter) }
    val accountSummary = draft.accountId?.let { id ->
        options.accounts.firstOrNull { it.id == id }?.title
    }
    val currencySummary = draft.currencyId?.let { id ->
        options.currencies.firstOrNull { it.id == id }?.let { "${it.name} — ${it.title}" }
    }
    val categoriesSummary = formatSelectedCategoriesSummary(
        filter = draft,
        categories = options.categories,
    )
    val hasSelectedParentCategory = remember(draft.categoryIds, options.categories) {
        options.categories.any { it.id in draft.categoryIds && it.hasChildren }
    }
    val payeesSummary = formatSelectedPayeesSummary(
        filter = draft,
        payees = options.payees,
    )
    val tagsSummary = formatMultiSelectSummary(
        options.tags.filter { it.id in draft.tagIds }.map { it.title },
    )
    val noteSummary = draft.normalizedNoteQuery?.let {
        stringResource(R.string.blotter_filter_note_summary, it)
    }
    val selectedStatuses = TransactionStatus.entries.filter { it in draft.statuses }
    val statusSummary = formatMultiSelectSummary(
        selectedStatuses.map { stringResource(it.statusLabelRes()) },
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.blotter_filter_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        TextButton(
            onClick = onClearAll,
            enabled = draft.isActive || (showSortOrder && draft.isSortAscending),
        ) {
            Text(text = stringResource(R.string.blotter_filter_clear_all))
        }
    }

    HorizontalDivider(
        thickness = Dp.Hairline,
        color = MaterialTheme.colorScheme.outlineVariant,
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f, fill = false)
            .verticalScroll(rememberScrollState()),
    ) {
        if (showPeriodFilter) {
            FilterOverviewRow(
                icon = Icons.Default.CalendarMonth,
                label = stringResource(R.string.blotter_filter_period),
                value = periodSummary ?: noFilterLabel,
                isActive = periodSummary != null,
                onClick = { onOpenPage(BlotterFilterPage.PERIOD) },
                onClear = { onUpdateDraft(draft.copy(period = null)) },
            )
        }
        FilterOverviewRow(
            icon = Icons.Default.AccountBalance,
            label = stringResource(R.string.blotter_filter_account),
            value = accountSummary ?: noFilterLabel,
            isActive = accountSummary != null,
            onClick = { onOpenPage(BlotterFilterPage.ACCOUNT) },
            onClear = { onUpdateDraft(draft.copy(accountId = null)) },
        )
        FilterOverviewRow(
            icon = Icons.Default.CurrencyExchange,
            label = stringResource(R.string.blotter_filter_currency),
            value = currencySummary ?: noFilterLabel,
            isActive = currencySummary != null,
            onClick = { onOpenPage(BlotterFilterPage.CURRENCY) },
            onClear = { onUpdateDraft(draft.copy(currencyId = null)) },
        )
        FilterOverviewRow(
            icon = Icons.Default.Category,
            label = stringResource(R.string.blotter_filter_categories),
            value = categoriesSummary ?: noFilterLabel,
            isActive = categoriesSummary != null,
            onClick = { onOpenPage(BlotterFilterPage.CATEGORIES) },
            onClear = {
                onUpdateDraft(
                    draft.copy(
                        categoryIds = emptySet(),
                        includeNoCategory = false,
                        includeSubCategories = true,
                    ),
                )
            },
        )
        if (hasSelectedParentCategory) {
            IncludeSubCategoriesToggleRow(
                checked = draft.includeSubCategories,
                onToggle = {
                    onUpdateDraft(draft.copy(includeSubCategories = !draft.includeSubCategories))
                },
                startPadding = 44.dp,
            )
        }
        FilterOverviewRow(
            icon = Icons.Default.Person,
            label = stringResource(R.string.blotter_filter_payees),
            value = payeesSummary ?: noFilterLabel,
            isActive = payeesSummary != null,
            onClick = { onOpenPage(BlotterFilterPage.PAYEES) },
            onClear = {
                onUpdateDraft(
                    draft.copy(
                        payeeIds = emptySet(),
                        includeNoPayee = false,
                    ),
                )
            },
        )
        FilterOverviewRow(
            icon = Icons.AutoMirrored.Filled.Label,
            label = stringResource(R.string.blotter_filter_tags),
            value = tagsSummary ?: noFilterLabel,
            isActive = tagsSummary != null,
            onClick = { onOpenPage(BlotterFilterPage.TAGS) },
            onClear = { onUpdateDraft(draft.copy(tagIds = emptySet())) },
        )
        FilterOverviewRow(
            icon = Icons.AutoMirrored.Filled.Notes,
            label = stringResource(R.string.blotter_filter_note),
            value = noteSummary ?: noFilterLabel,
            isActive = noteSummary != null,
            onClick = { onOpenPage(BlotterFilterPage.NOTE) },
            onClear = { onUpdateDraft(draft.copy(noteQuery = null)) },
        )
        FilterOverviewRow(
            icon = Icons.Default.Flag,
            label = stringResource(R.string.blotter_filter_status),
            value = statusSummary ?: noFilterLabel,
            isActive = statusSummary != null,
            statusDotColors = selectedStatuses.map { it.indicatorColor() },
            onClick = { onOpenPage(BlotterFilterPage.STATUS) },
            onClear = { onUpdateDraft(draft.copy(statuses = emptySet())) },
        )
        if (showSortOrder) {
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 4.dp),
                thickness = Dp.Hairline,
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            SortOrderRow(
                sortOrder = draft.sortOrder,
                onSelectSortOrder = { order ->
                    onUpdateDraft(draft.copy(sortOrder = order))
                },
            )
        }
    }

    HorizontalDivider(
        thickness = Dp.Hairline,
        color = MaterialTheme.colorScheme.outlineVariant,
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onCancel) {
            Text(text = stringResource(R.string.blotter_filter_cancel))
        }
        Button(onClick = onApply) {
            Text(text = stringResource(R.string.blotter_filter_apply))
        }
    }
}

@Composable
private fun SortOrderRow(
    sortOrder: BlotterSortOrder,
    onSelectSortOrder: (BlotterSortOrder) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(
                imageVector = Icons.Default.SwapVert,
                contentDescription = null,
                tint = if (sortOrder != BlotterSortOrder.NEWER_TO_OLDER) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(22.dp),
            )
            Text(
                text = stringResource(R.string.blotter_filter_sort_order),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            val orders = BlotterSortOrder.entries
            orders.forEachIndexed { index, order ->
                SegmentedButton(
                    selected = sortOrder == order,
                    onClick = { onSelectSortOrder(order) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = orders.size),
                ) {
                    Text(
                        text = stringResource(order.labelRes()),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private fun BlotterSortOrder.labelRes(): Int = when (this) {
    BlotterSortOrder.NEWER_TO_OLDER -> R.string.blotter_sort_newer_to_older
    BlotterSortOrder.OLDER_TO_NEWER -> R.string.blotter_sort_older_to_newer
}

@Composable
private fun FilterOverviewRow(
    icon: ImageVector,
    label: String,
    value: String,
    isActive: Boolean,
    onClick: () -> Unit,
    onClear: () -> Unit,
    statusDotColors: List<Color> = emptyList(),
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isActive) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.size(22.dp),
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 14.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (statusDotColors.isNotEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        statusDotColors.forEach { dotColor ->
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(dotColor),
                            )
                        }
                    }
                }
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontWeight = if (isActive) FontWeight.Medium else FontWeight.Normal,
                    ),
                    color = if (isActive) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (isActive) {
            IconButton(onClick = onClear) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.blotter_filter_remove),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        } else {
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(end = 12.dp)
                    .size(20.dp),
            )
        }
    }
}

@Composable
private fun FilterSubPageHeader(
    title: String,
    onBack: () -> Unit,
    showClear: Boolean,
    onClear: () -> Unit,
    doneLabel: String? = null,
    onDone: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 12.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.blotter_filter_back),
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (showClear) {
            TextButton(onClick = onClear) {
                Text(text = stringResource(R.string.blotter_filter_clear))
            }
        }
        if (doneLabel != null && onDone != null) {
            Button(onClick = onDone) {
                Text(text = doneLabel)
            }
        }
    }
    HorizontalDivider(
        thickness = Dp.Hairline,
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

@Composable
private fun PeriodPickerPage(
    selectedPeriod: BlotterPeriod?,
    today: LocalDate,
    firstDayOfWeek: DayOfWeek,
    fiscalYearStart: FiscalYearStart,
    dateFormatter: DateTimeFormatter,
    onSelectPeriod: (BlotterPeriod) -> Unit,
    onClear: () -> Unit,
    onBack: () -> Unit,
) {
    FilterSubPageHeader(
        title = stringResource(R.string.blotter_filter_period),
        onBack = onBack,
        showClear = selectedPeriod != null,
        onClear = onClear,
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        BlotterPeriodSelector(
            selectedPeriod = selectedPeriod,
            dateFormatter = dateFormatter,
            onSelectPeriod = { period ->
                if (period != null) {
                    onSelectPeriod(period)
                } else {
                    onClear()
                }
            },
            today = today,
            firstDayOfWeek = firstDayOfWeek,
            fiscalYearStart = fiscalYearStart,
            applyCustomLabelRes = R.string.blotter_filter_done,
            datePickerDismissLabelRes = R.string.blotter_filter_cancel,
        )
    }
}

@Composable
private fun <T, K> SingleChoiceSearchPickerPage(
    title: String,
    items: List<T>,
    selectedKey: K?,
    keyOf: (T) -> K,
    labelOf: @Composable (T) -> String,
    trailingTextOf: (T) -> String?,
    searchTextOf: (T) -> String,
    onSelect: (K) -> Unit,
    onClear: () -> Unit,
    onBack: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(items, query) {
        FuzzySearchMatcher.filterAndRank(
            items = items,
            query = query,
            primaryText = searchTextOf,
        )
    }

    FilterSubPageHeader(
        title = title,
        onBack = onBack,
        showClear = selectedKey != null,
        onClear = onClear,
    )

    if (items.size >= 6) {
        PickerSearchField(
            query = query,
            onQueryChange = { query = it },
        )
    }

    if (filtered.isEmpty()) {
        EmptyPickerMessage()
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp),
        ) {
            items(filtered, key = { keyOf(it).toString() }) { item ->
                val itemKey = keyOf(item)
                val isSelected = itemKey == selectedKey
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(itemKey) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = labelOf(item),
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    trailingTextOf(item)?.let { trailing ->
                        Text(
                            text = trailing,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp),
                        )
                    }
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun IncludeSubCategoriesToggleRow(
    checked: Boolean,
    onToggle: () -> Unit,
    startPadding: Dp = 12.dp,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .toggleable(
                value = checked,
                role = Role.Checkbox,
                onValueChange = { onToggle() },
            )
            .padding(start = startPadding, end = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = null,
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.blotter_filter_include_subcategories),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun CategoryMultiPickerPage(
    categories: List<CategoryFilterOption>,
    recentCategoryIds: List<CategoryId>,
    selectedIds: Set<CategoryId>,
    includeNoCategory: Boolean,
    includeSubCategories: Boolean,
    onToggle: (CategoryId) -> Unit,
    onToggleNoCategory: () -> Unit,
    onToggleIncludeSubCategories: () -> Unit,
    onClear: () -> Unit,
    onDone: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val noCategoryLabel = stringResource(R.string.blotter_no_category)
    val filtered = remember(categories, query) {
        FuzzySearchMatcher.filterAndRank(
            items = categories,
            query = query,
            primaryText = { it.title },
            secondaryText = { option -> option.displayTitle.takeIf { it != option.title } },
        )
    }
    val showNoCategoryRow = remember(noCategoryLabel, query) {
        query.isBlank() || FuzzySearchMatcher.filterAndRank(
            items = listOf(noCategoryLabel),
            query = query,
            primaryText = { it },
        ).isNotEmpty()
    }
    val hasSelectedParentCategory = remember(selectedIds, categories) {
        categories.any { it.id in selectedIds && it.hasChildren }
    }
    val recentChips = remember(recentCategoryIds, categories) {
        buildRecentCategoryChips(
            recentCategoryIds = recentCategoryIds,
            items = categories,
            idOf = { it.id },
            titleOf = { it.title },
            displayTitleOf = { it.displayTitle },
            typeOf = { it.type },
        )
    }

    FilterSubPageHeader(
        title = stringResource(R.string.blotter_filter_categories),
        onBack = onDone,
        showClear = selectedIds.isNotEmpty() || includeNoCategory,
        onClear = onClear,
        doneLabel = stringResource(R.string.blotter_filter_done),
        onDone = onDone,
    )

    if (categories.size >= 6) {
        PickerSearchField(
            query = query,
            onQueryChange = { query = it },
        )
    }

    if (hasSelectedParentCategory) {
        IncludeSubCategoriesToggleRow(
            checked = includeSubCategories,
            onToggle = onToggleIncludeSubCategories,
        )
        HorizontalDivider(
            thickness = Dp.Hairline,
            color = MaterialTheme.colorScheme.outlineVariant,
        )
    } else {
        Text(
            text = stringResource(R.string.blotter_filter_categories_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )
    }

    if (filtered.isEmpty() && !showNoCategoryRow) {
        EmptyPickerMessage()
    } else {
        val isSearching = query.isNotBlank()
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp),
        ) {
            if (!isSearching && recentChips.isNotEmpty()) {
                item(key = "recent_categories") {
                    RecentCategoryChipsSection(
                        chips = recentChips,
                        selectedCategoryIds = selectedIds,
                        onSelectCategory = onToggle,
                    )
                }
            }
            if (showNoCategoryRow) {
                item(key = "no_category") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .toggleable(
                                value = includeNoCategory,
                                role = Role.Checkbox,
                                onValueChange = { onToggleNoCategory() },
                            )
                            .padding(start = 12.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = includeNoCategory,
                            onCheckedChange = null,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.outlineVariant),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = noCategoryLabel,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (filtered.isNotEmpty()) {
                        HorizontalDivider(
                            thickness = Dp.Hairline,
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                }
            }
            items(filtered, key = { it.id.value }) { option ->
                val checked = option.id in selectedIds
                val indent = if (isSearching) 0.dp else (option.depth.coerceAtMost(4) * 20).dp
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .toggleable(
                            value = checked,
                            role = Role.Checkbox,
                            onValueChange = { onToggle(option.id) },
                        )
                        .padding(start = 12.dp + indent, end = 16.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = checked,
                        onCheckedChange = null,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(
                                when (option.type) {
                                    CategoryType.INCOME -> LocalFintozziColors.current.positiveAmount
                                    CategoryType.EXPENSE -> LocalFintozziColors.current.negativeAmount
                                },
                            ),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = if (isSearching) option.displayTitle else option.title,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun <T, K> MultiChoiceSearchPickerPage(
    title: String,
    items: List<T>,
    selectedKeys: Set<K>,
    keyOf: (T) -> K,
    labelOf: (T) -> String,
    isActiveOf: (T) -> Boolean,
    secondarySearchTextOf: (T) -> String? = { null },
    colorOf: (T) -> Int? = { null },
    noneOptionLabel: String? = null,
    includeNoneOption: Boolean = false,
    onToggleNoneOption: (() -> Unit)? = null,
    onToggle: (K) -> Unit,
    onClear: () -> Unit,
    onDone: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(items, query) {
        FuzzySearchMatcher.filterAndRank(
            items = items,
            query = query,
            primaryText = labelOf,
            secondaryText = secondarySearchTextOf,
        )
    }
    val showNoneRow = remember(noneOptionLabel, query) {
        noneOptionLabel != null && (
            query.isBlank() || FuzzySearchMatcher.filterAndRank(
                items = listOf(noneOptionLabel),
                query = query,
                primaryText = { it },
            ).isNotEmpty()
            )
    }

    FilterSubPageHeader(
        title = title,
        onBack = onDone,
        showClear = selectedKeys.isNotEmpty() || (noneOptionLabel != null && includeNoneOption),
        onClear = onClear,
        doneLabel = stringResource(R.string.blotter_filter_done),
        onDone = onDone,
    )

    if (items.size >= 6) {
        PickerSearchField(
            query = query,
            onQueryChange = { query = it },
        )
    }

    if (filtered.isEmpty() && !showNoneRow) {
        EmptyPickerMessage()
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp),
        ) {
            if (showNoneRow && noneOptionLabel != null && onToggleNoneOption != null) {
                item(key = "none_option") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .toggleable(
                                value = includeNoneOption,
                                role = Role.Checkbox,
                                onValueChange = { onToggleNoneOption() },
                            )
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = includeNoneOption,
                            onCheckedChange = null,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = noneOptionLabel,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (filtered.isNotEmpty()) {
                        HorizontalDivider(
                            thickness = Dp.Hairline,
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                }
            }
            items(filtered, key = { keyOf(it).toString() }) { item ->
                val itemKey = keyOf(item)
                val checked = itemKey in selectedKeys
                val itemColor = colorOf(item)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .toggleable(
                            value = checked,
                            role = Role.Checkbox,
                            onValueChange = { onToggle(itemKey) },
                        )
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = checked,
                        onCheckedChange = null,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    if (itemColor != null) {
                        TagColorDot(colorArgb = itemColor, size = 10.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = labelOf(item),
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (isActiveOf(item)) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun NotePickerPage(
    initialNote: String,
    onApplyNote: (String) -> Unit,
    onClear: () -> Unit,
    onBack: () -> Unit,
) {
    var noteText by remember(initialNote) { mutableStateOf(initialNote) }

    FilterSubPageHeader(
        title = stringResource(R.string.blotter_filter_note),
        onBack = onBack,
        showClear = noteText.isNotBlank() || initialNote.isNotBlank(),
        onClear = onClear,
        doneLabel = stringResource(R.string.blotter_filter_done),
        onDone = { onApplyNote(noteText) },
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = noteText,
            onValueChange = { noteText = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text(text = stringResource(R.string.blotter_filter_note_placeholder)) },
            trailingIcon = {
                if (noteText.isNotEmpty()) {
                    IconButton(onClick = { noteText = "" }) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.blotter_filter_clear),
                        )
                    }
                }
            },
        )
        Text(
            text = stringResource(R.string.blotter_filter_note_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun StatusPickerPage(
    selectedStatuses: Set<TransactionStatus>,
    onToggle: (TransactionStatus) -> Unit,
    onClear: () -> Unit,
    onDone: () -> Unit,
) {
    FilterSubPageHeader(
        title = stringResource(R.string.blotter_filter_status),
        onBack = onDone,
        showClear = selectedStatuses.isNotEmpty(),
        onClear = onClear,
        doneLabel = stringResource(R.string.blotter_filter_done),
        onDone = onDone,
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp),
    ) {
        TransactionStatus.entries.forEach { status ->
            val checked = status in selectedStatuses
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .toggleable(
                        value = checked,
                        role = Role.Checkbox,
                        onValueChange = { onToggle(status) },
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = checked,
                    onCheckedChange = null,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(status.indicatorColor()),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(status.statusLabelRes()),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun EmptyPickerMessage() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 32.dp, horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.blotter_filter_empty_options),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun formatMultiSelectSummary(selectedNames: List<String>): String? = when (selectedNames.size) {
    0 -> null
    1 -> selectedNames.first()
    else -> stringResource(
        R.string.blotter_filter_multi_summary,
        selectedNames.first(),
        selectedNames.size - 1,
    )
}

@Composable
internal fun formatSelectedCategoriesSummary(
    filter: BlotterFilterCriteria,
    categories: List<CategoryFilterOption>,
): String? {
    val selectedNames = buildList {
        if (filter.includeNoCategory) {
            add(stringResource(R.string.blotter_no_category))
        }
        categories
            .filter { it.id in filter.categoryIds }
            .forEach { add(it.displayTitle) }
    }
    return formatMultiSelectSummary(selectedNames)
}

@Composable
internal fun formatSelectedPayeesSummary(
    filter: BlotterFilterCriteria,
    payees: List<PayeeFilterOption>,
): String? {
    val selectedNames = buildList {
        if (filter.includeNoPayee) {
            add(stringResource(R.string.blotter_no_payee))
        }
        payees
            .filter { it.id in filter.payeeIds }
            .forEach { add(it.title) }
    }
    return formatMultiSelectSummary(selectedNames)
}

private val previewFilterOptions = BlotterFilterOptions(
    accounts = listOf(
        AccountFilterOption(AccountId(1), "Main Checking", "€", true),
        AccountFilterOption(AccountId(2), "Wallet", "€", true),
    ),
    currencies = listOf(
        CurrencyFilterOption(CurrencyId(1), "EUR", "Euro", "€"),
        CurrencyFilterOption(CurrencyId(2), "USD", "US Dollar", "$"),
    ),
    categories = listOf(
        CategoryFilterOption(CategoryId(1), "Food", 0, CategoryType.EXPENSE, hasChildren = true),
        CategoryFilterOption(CategoryId(2), "Groceries", 1, CategoryType.EXPENSE),
        CategoryFilterOption(CategoryId(3), "Dining", 1, CategoryType.EXPENSE),
        CategoryFilterOption(CategoryId(4), "Salary", 0, CategoryType.INCOME),
    ),
    recentCategoryIds = listOf(CategoryId(2), CategoryId(3), CategoryId(4)),
    payees = listOf(
        PayeeFilterOption(PayeeId(1), "Fresh Market", true),
        PayeeFilterOption(PayeeId(2), "Acme Corp", true),
    ),
    tags = listOf(
        TagFilterOption(TagId(1), "Home Renovation", null, true),
    ),
)

private val previewActiveFilter = BlotterFilterCriteria(
    period = BlotterPeriod.Preset(PeriodPreset.THIS_MONTH),
    accountId = AccountId(1),
    categoryIds = setOf(CategoryId(1), CategoryId(3)),
    includeNoCategory = true,
    statuses = setOf(TransactionStatus.UNRECONCILED, TransactionStatus.CLEARED),
)

@Preview(name = "Blotter Filter Sheet Light", showBackground = true)
@Composable
private fun BlotterFilterSheetLightPreview() {
    FintozziTheme(darkTheme = false, dynamicColor = false) {
        Surface {
            BlotterFilterSheetContent(
                initialFilter = previewActiveFilter,
                options = previewFilterOptions,
                onApply = {},
                onDismiss = {},
            )
        }
    }
}

@Preview(name = "Blotter Filter Categories Dark", showBackground = true)
@Composable
private fun BlotterFilterCategoriesDarkPreview() {
    FintozziTheme(darkTheme = true, dynamicColor = false) {
        Surface {
            BlotterFilterSheetContent(
                initialFilter = previewActiveFilter,
                options = previewFilterOptions,
                initialPage = BlotterFilterPage.CATEGORIES,
                onApply = {},
                onDismiss = {},
            )
        }
    }
}

@Preview(name = "Blotter Filter Payees Light", showBackground = true)
@Composable
private fun BlotterFilterPayeesLightPreview() {
    FintozziTheme(darkTheme = false, dynamicColor = false) {
        Surface {
            BlotterFilterSheetContent(
                initialFilter = previewActiveFilter.copy(includeNoPayee = true),
                options = previewFilterOptions,
                initialPage = BlotterFilterPage.PAYEES,
                onApply = {},
                onDismiss = {},
            )
        }
    }
}

@Preview(name = "Blotter Filter Period Light", showBackground = true)
@Composable
private fun BlotterFilterPeriodLightPreview() {
    FintozziTheme(darkTheme = false, dynamicColor = false) {
        Surface {
            BlotterFilterSheetContent(
                initialFilter = previewActiveFilter,
                options = previewFilterOptions,
                initialPage = BlotterFilterPage.PERIOD,
                onApply = {},
                onDismiss = {},
            )
        }
    }
}

@Preview(name = "Blotter Filter Status Light", showBackground = true)
@Composable
private fun BlotterFilterStatusLightPreview() {
    FintozziTheme(darkTheme = false, dynamicColor = false) {
        Surface {
            BlotterFilterSheetContent(
                initialFilter = previewActiveFilter,
                options = previewFilterOptions,
                initialPage = BlotterFilterPage.STATUS,
                onApply = {},
                onDismiss = {},
            )
        }
    }
}
