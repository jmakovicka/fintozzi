package dev.jmakovicka.fintozzi.ui.blotter.impl

import androidx.annotation.StringRes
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberDatePickerState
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterCriteria
import dev.jmakovicka.fintozzi.data.blotter.BlotterPeriod
import dev.jmakovicka.fintozzi.data.blotter.PeriodPreset
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.LocationId
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.ProjectId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.ui.common.FuzzySearchMatcher
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import dev.jmakovicka.fintozzi.ui.theme.LocalFintozziColors
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.time.Clock
import kotlin.time.Instant

internal enum class BlotterFilterPage {
    OVERVIEW,
    PERIOD,
    ACCOUNT,
    CURRENCY,
    CATEGORIES,
    PAYEES,
    PROJECTS,
    LOCATIONS,
    NOTE,
    STATUS,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BlotterFilterBottomSheet(
    currentFilter: BlotterFilterCriteria,
    options: BlotterFilterOptions,
    initialPage: BlotterFilterPage = BlotterFilterPage.OVERVIEW,
    onApply: (BlotterFilterCriteria) -> Unit,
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
        BlotterFilterSheetContent(
            initialFilter = currentFilter,
            options = options,
            initialPage = initialPage,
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
    onApply: (BlotterFilterCriteria) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var draft by remember(initialFilter) { mutableStateOf(initialFilter) }
    var currentPage by remember(initialPage) { mutableStateOf(initialPage) }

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
                onOpenPage = { currentPage = it },
                onUpdateDraft = { draft = it },
                onClearAll = { draft = BlotterFilterCriteria.EMPTY },
                onCancel = onDismiss,
                onApply = { onApply(draft) },
            )

            BlotterFilterPage.PERIOD -> PeriodPickerPage(
                selectedPeriod = draft.period,
                today = today,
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
                selectedIds = draft.categoryIds,
                onToggle = { id ->
                    val next = if (id in draft.categoryIds) draft.categoryIds - id else draft.categoryIds + id
                    draft = draft.copy(categoryIds = next)
                },
                onClear = { draft = draft.copy(categoryIds = emptySet()) },
                onDone = { currentPage = BlotterFilterPage.OVERVIEW },
            )

            BlotterFilterPage.PAYEES -> MultiChoiceSearchPickerPage(
                title = stringResource(R.string.blotter_filter_payees),
                items = options.payees,
                selectedKeys = draft.payeeIds,
                keyOf = { it.id },
                labelOf = { it.title },
                isActiveOf = { it.isActive },
                onToggle = { id ->
                    val next = if (id in draft.payeeIds) draft.payeeIds - id else draft.payeeIds + id
                    draft = draft.copy(payeeIds = next)
                },
                onClear = { draft = draft.copy(payeeIds = emptySet()) },
                onDone = { currentPage = BlotterFilterPage.OVERVIEW },
            )

            BlotterFilterPage.PROJECTS -> MultiChoiceSearchPickerPage(
                title = stringResource(R.string.blotter_filter_projects),
                items = options.projects,
                selectedKeys = draft.projectIds,
                keyOf = { it.id },
                labelOf = { it.title },
                isActiveOf = { it.isActive },
                onToggle = { id ->
                    val next = if (id in draft.projectIds) draft.projectIds - id else draft.projectIds + id
                    draft = draft.copy(projectIds = next)
                },
                onClear = { draft = draft.copy(projectIds = emptySet()) },
                onDone = { currentPage = BlotterFilterPage.OVERVIEW },
            )

            BlotterFilterPage.LOCATIONS -> MultiChoiceSearchPickerPage(
                title = stringResource(R.string.blotter_filter_locations),
                items = options.locations,
                selectedKeys = draft.locationIds,
                keyOf = { it.id },
                labelOf = { it.name },
                isActiveOf = { it.isActive },
                onToggle = { id ->
                    val next = if (id in draft.locationIds) draft.locationIds - id else draft.locationIds + id
                    draft = draft.copy(locationIds = next)
                },
                onClear = { draft = draft.copy(locationIds = emptySet()) },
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
                selectedStatus = draft.status,
                onSelect = { status ->
                    draft = draft.copy(status = status)
                    currentPage = BlotterFilterPage.OVERVIEW
                },
                onClear = {
                    draft = draft.copy(status = null)
                    currentPage = BlotterFilterPage.OVERVIEW
                },
                onBack = { currentPage = BlotterFilterPage.OVERVIEW },
            )
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.FilterOverviewPage(
    draft: BlotterFilterCriteria,
    options: BlotterFilterOptions,
    dateFormatter: DateTimeFormatter,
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
    val categoriesSummary = formatMultiSelectSummary(
        options.categories.filter { it.id in draft.categoryIds }.map { it.title },
    )
    val payeesSummary = formatMultiSelectSummary(
        options.payees.filter { it.id in draft.payeeIds }.map { it.title },
    )
    val projectsSummary = formatMultiSelectSummary(
        options.projects.filter { it.id in draft.projectIds }.map { it.title },
    )
    val locationsSummary = formatMultiSelectSummary(
        options.locations.filter { it.id in draft.locationIds }.map { it.name },
    )
    val noteSummary = draft.normalizedNoteQuery?.let {
        stringResource(R.string.blotter_filter_note_summary, it)
    }
    val statusSummary = draft.status?.let { stringResource(it.labelRes()) }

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
            enabled = draft.isActive,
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
        FilterOverviewRow(
            icon = Icons.Default.CalendarMonth,
            label = stringResource(R.string.blotter_filter_period),
            value = periodSummary ?: noFilterLabel,
            isActive = periodSummary != null,
            onClick = { onOpenPage(BlotterFilterPage.PERIOD) },
            onClear = { onUpdateDraft(draft.copy(period = null)) },
        )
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
            onClear = { onUpdateDraft(draft.copy(categoryIds = emptySet())) },
        )
        FilterOverviewRow(
            icon = Icons.Default.Person,
            label = stringResource(R.string.blotter_filter_payees),
            value = payeesSummary ?: noFilterLabel,
            isActive = payeesSummary != null,
            onClick = { onOpenPage(BlotterFilterPage.PAYEES) },
            onClear = { onUpdateDraft(draft.copy(payeeIds = emptySet())) },
        )
        FilterOverviewRow(
            icon = Icons.Default.Folder,
            label = stringResource(R.string.blotter_filter_projects),
            value = projectsSummary ?: noFilterLabel,
            isActive = projectsSummary != null,
            onClick = { onOpenPage(BlotterFilterPage.PROJECTS) },
            onClear = { onUpdateDraft(draft.copy(projectIds = emptySet())) },
        )
        FilterOverviewRow(
            icon = Icons.Default.LocationOn,
            label = stringResource(R.string.blotter_filter_locations),
            value = locationsSummary ?: noFilterLabel,
            isActive = locationsSummary != null,
            onClick = { onOpenPage(BlotterFilterPage.LOCATIONS) },
            onClear = { onUpdateDraft(draft.copy(locationIds = emptySet())) },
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
            statusDotColor = draft.status?.let { blotterStatusColor(it) },
            onClick = { onOpenPage(BlotterFilterPage.STATUS) },
            onClear = { onUpdateDraft(draft.copy(status = null)) },
        )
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
private fun FilterOverviewRow(
    icon: ImageVector,
    label: String,
    value: String,
    isActive: Boolean,
    onClick: () -> Unit,
    onClear: () -> Unit,
    statusDotColor: Color? = null,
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
                if (statusDotColor != null) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(statusDotColor),
                    )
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PeriodPickerPage(
    selectedPeriod: BlotterPeriod?,
    today: LocalDate,
    dateFormatter: DateTimeFormatter,
    onSelectPeriod: (BlotterPeriod) -> Unit,
    onClear: () -> Unit,
    onBack: () -> Unit,
) {
    val initialRange = selectedPeriod?.toDateRange(today)
    var customStart by remember(selectedPeriod) {
        mutableStateOf(initialRange?.start ?: today)
    }
    var customEnd by remember(selectedPeriod) {
        mutableStateOf(initialRange?.endInclusive ?: today)
    }
    var pickingStartDate by remember { mutableStateOf(false) }
    var pickingEndDate by remember { mutableStateOf(false) }

    val presets = remember {
        listOf(
            PeriodPreset.TODAY,
            PeriodPreset.YESTERDAY,
            PeriodPreset.THIS_WEEK,
            PeriodPreset.THIS_MONTH,
            PeriodPreset.LAST_WEEK,
            PeriodPreset.LAST_MONTH,
            PeriodPreset.THIS_AND_LAST_WEEK,
            PeriodPreset.THIS_AND_LAST_MONTH,
        )
    }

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
            .padding(bottom = 16.dp),
    ) {
        presets.forEach { preset ->
            val isSelected = selectedPeriod is BlotterPeriod.Preset && selectedPeriod.preset == preset
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelectPeriod(BlotterPeriod.Preset(preset)) }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(
                    selected = isSelected,
                    onClick = null,
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(preset.labelRes()),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 8.dp),
            thickness = Dp.Hairline,
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        Text(
            text = stringResource(R.string.blotter_filter_period_custom),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(
                onClick = { pickingStartDate = true },
                modifier = Modifier.weight(1f),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = stringResource(R.string.blotter_filter_period_from),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = formatLocalDate(customStart, dateFormatter),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            OutlinedButton(
                onClick = { pickingEndDate = true },
                modifier = Modifier.weight(1f),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = stringResource(R.string.blotter_filter_period_to),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = formatLocalDate(customEnd, dateFormatter),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            Button(
                onClick = {
                    val range = if (customStart <= customEnd) {
                        BlotterPeriod.Custom(customStart, customEnd)
                    } else {
                        BlotterPeriod.Custom(customEnd, customStart)
                    }
                    onSelectPeriod(range)
                },
            ) {
                Text(text = stringResource(R.string.blotter_filter_done))
            }
        }
    }

    if (pickingStartDate) {
        LocalDatePickerDialog(
            initialDate = customStart,
            onConfirm = { picked ->
                customStart = picked
                if (customEnd < picked) customEnd = picked
                pickingStartDate = false
            },
            onDismiss = { pickingStartDate = false },
        )
    }
    if (pickingEndDate) {
        LocalDatePickerDialog(
            initialDate = customEnd,
            onConfirm = { picked ->
                customEnd = picked
                if (customStart > picked) customStart = picked
                pickingEndDate = false
            },
            onDismiss = { pickingEndDate = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LocalDatePickerDialog(
    initialDate: LocalDate,
    onConfirm: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    val initialMillis = remember(initialDate) {
        initialDate.atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds()
    }
    val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    val millis = pickerState.selectedDateMillis
                    if (millis != null) {
                        val date = Instant.fromEpochMilliseconds(millis)
                            .toLocalDateTime(TimeZone.UTC)
                            .date
                        onConfirm(date)
                    } else {
                        onDismiss()
                    }
                },
            ) {
                Text(text = stringResource(R.string.action_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.blotter_filter_cancel))
            }
        },
    ) {
        DatePicker(state = pickerState)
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

    if (items.size > 8) {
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
private fun CategoryMultiPickerPage(
    categories: List<CategoryFilterOption>,
    selectedIds: Set<CategoryId>,
    onToggle: (CategoryId) -> Unit,
    onClear: () -> Unit,
    onDone: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(categories, query) {
        FuzzySearchMatcher.filterAndRank(
            items = categories,
            query = query,
            primaryText = { it.title },
        )
    }

    FilterSubPageHeader(
        title = stringResource(R.string.blotter_filter_categories),
        onBack = onDone,
        showClear = selectedIds.isNotEmpty(),
        onClear = onClear,
        doneLabel = stringResource(R.string.blotter_filter_done),
        onDone = onDone,
    )

    if (categories.size > 8) {
        PickerSearchField(
            query = query,
            onQueryChange = { query = it },
        )
    }

    Text(
        text = stringResource(R.string.blotter_filter_categories_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
    )

    if (filtered.isEmpty()) {
        EmptyPickerMessage()
    } else {
        val isSearching = query.isNotBlank()
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp),
        ) {
            items(filtered, key = { it.id.value }) { option ->
                val checked = option.id in selectedIds
                val indent = if (isSearching) 0.dp else (option.depth.coerceAtMost(4) * 20).dp
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable { onToggle(option.id) }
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
                        text = option.title,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (option.isActive) {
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
private fun <T, K> MultiChoiceSearchPickerPage(
    title: String,
    items: List<T>,
    selectedKeys: Set<K>,
    keyOf: (T) -> K,
    labelOf: (T) -> String,
    isActiveOf: (T) -> Boolean,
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
        )
    }

    FilterSubPageHeader(
        title = title,
        onBack = onDone,
        showClear = selectedKeys.isNotEmpty(),
        onClear = onClear,
        doneLabel = stringResource(R.string.blotter_filter_done),
        onDone = onDone,
    )

    if (items.size > 8) {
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
                val checked = itemKey in selectedKeys
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable { onToggle(itemKey) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = checked,
                        onCheckedChange = null,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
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
    selectedStatus: TransactionStatus?,
    onSelect: (TransactionStatus) -> Unit,
    onClear: () -> Unit,
    onBack: () -> Unit,
) {
    FilterSubPageHeader(
        title = stringResource(R.string.blotter_filter_status),
        onBack = onBack,
        showClear = selectedStatus != null,
        onClear = onClear,
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp),
    ) {
        TransactionStatus.entries.forEach { status ->
            val isSelected = status == selectedStatus
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelect(status) }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(blotterStatusColor(status)),
                )
                Spacer(modifier = Modifier.width(14.dp))
                Text(
                    text = stringResource(status.labelRes()),
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    ),
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier.weight(1f),
                )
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

@Composable
internal fun PickerSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        singleLine = true,
        placeholder = { Text(text = stringResource(R.string.blotter_filter_search_placeholder)) },
        leadingIcon = {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = null,
            )
        },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.blotter_filter_clear),
                    )
                }
            }
        },
    )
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
internal fun formatPeriodLabel(
    period: BlotterPeriod,
    dateFormatter: DateTimeFormatter,
): String = when (period) {
    is BlotterPeriod.Preset -> stringResource(period.preset.labelRes())
    is BlotterPeriod.Custom -> {
        val from = formatLocalDate(period.startDate, dateFormatter)
        val to = formatLocalDate(period.endDate, dateFormatter)
        "$from – $to"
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

internal fun formatLocalDate(date: LocalDate, formatter: DateTimeFormatter): String {
    val javaDate = java.time.LocalDate.of(date.year, date.month.ordinal + 1, date.day)
    return formatter.format(javaDate)
}

@Composable
internal fun blotterStatusColor(status: TransactionStatus): Color = when (status) {
    TransactionStatus.RESTORED -> LocalFintozziColors.current.statusRestored
    TransactionStatus.PENDING -> LocalFintozziColors.current.statusPending
    TransactionStatus.UNRECONCILED -> LocalFintozziColors.current.statusUnreconciled
    TransactionStatus.CLEARED -> LocalFintozziColors.current.statusCleared
    TransactionStatus.RECONCILED -> LocalFintozziColors.current.statusReconciled
}

@StringRes
internal fun PeriodPreset.labelRes(): Int = when (this) {
    PeriodPreset.TODAY -> R.string.blotter_filter_period_today
    PeriodPreset.YESTERDAY -> R.string.blotter_filter_period_yesterday
    PeriodPreset.THIS_WEEK -> R.string.blotter_filter_period_this_week
    PeriodPreset.THIS_MONTH -> R.string.blotter_filter_period_this_month
    PeriodPreset.LAST_WEEK -> R.string.blotter_filter_period_last_week
    PeriodPreset.LAST_MONTH -> R.string.blotter_filter_period_last_month
    PeriodPreset.THIS_AND_LAST_WEEK -> R.string.blotter_filter_period_this_and_last_week
    PeriodPreset.THIS_AND_LAST_MONTH -> R.string.blotter_filter_period_this_and_last_month
    PeriodPreset.CUSTOM -> R.string.blotter_filter_period_custom
}

@StringRes
internal fun TransactionStatus.labelRes(): Int = when (this) {
    TransactionStatus.RESTORED -> R.string.transaction_status_restored
    TransactionStatus.PENDING -> R.string.transaction_status_pending
    TransactionStatus.UNRECONCILED -> R.string.transaction_status_unreconciled
    TransactionStatus.CLEARED -> R.string.transaction_status_cleared
    TransactionStatus.RECONCILED -> R.string.transaction_status_reconciled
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
        CategoryFilterOption(CategoryId(1), "Food", 0, CategoryType.EXPENSE, true),
        CategoryFilterOption(CategoryId(2), "Groceries", 1, CategoryType.EXPENSE, true),
        CategoryFilterOption(CategoryId(3), "Dining", 1, CategoryType.EXPENSE, true),
        CategoryFilterOption(CategoryId(4), "Salary", 0, CategoryType.INCOME, true),
    ),
    payees = listOf(
        PayeeFilterOption(PayeeId(1), "Fresh Market", true),
        PayeeFilterOption(PayeeId(2), "Acme Corp", true),
    ),
    projects = listOf(
        ProjectFilterOption(ProjectId(1), "Home Renovation", true),
    ),
    locations = listOf(
        LocationFilterOption(LocationId(1), "Downtown", true),
    ),
)

private val previewActiveFilter = BlotterFilterCriteria(
    period = BlotterPeriod.Preset(PeriodPreset.THIS_MONTH),
    accountId = AccountId(1),
    categoryIds = setOf(CategoryId(1), CategoryId(3)),
    status = TransactionStatus.CLEARED,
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
