package dev.jmakovicka.fintozzi.ui.entities.impl

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.currency.ExchangeRateEntry
import dev.jmakovicka.fintozzi.data.transaction.ExchangeRateMath
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.SymbolFormat
import dev.jmakovicka.fintozzi.ui.common.ExpandedModalBottomSheet
import dev.jmakovicka.fintozzi.ui.common.FloatingBottomBar
import dev.jmakovicka.fintozzi.ui.common.FuzzySearchMatcher
import dev.jmakovicka.fintozzi.ui.common.PickerSearchField
import dev.jmakovicka.fintozzi.ui.common.SheetActionItem
import dev.jmakovicka.fintozzi.ui.common.formatLocalDate
import dev.jmakovicka.fintozzi.ui.common.rememberScrollAwareVisibilityState
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.time.Instant

private enum class CurrencyPickerSlot {
    FROM,
    TO,
}

private val PREVIEW_RATE_EPOCH: Instant = Instant.fromEpochMilliseconds(0)

@Composable
internal fun ExchangeRateListScreen(
    onNavigateBack: () -> Unit,
    onManageCurrencies: () -> Unit,
    onAddRate: (fromCurrencyId: CurrencyId, toCurrencyId: CurrencyId) -> Unit,
    onEditRate: (fromCurrencyId: CurrencyId, toCurrencyId: CurrencyId, rateDate: LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ExchangeRateListViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current

    LaunchedEffect(uiState.downloadError) {
        val error = uiState.downloadError ?: return@LaunchedEffect
        val detail = error.ifBlank { resources.getString(R.string.exchange_rate_download_unknown_error) }
        snackbarHostState.currentSnackbarData?.dismiss()
        snackbarHostState.showSnackbar(
            message = resources.getString(R.string.exchange_rate_download_error, detail),
        )
        viewModel.dismissDownloadError()
    }

    ExchangeRateListScreenContent(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onNavigateBack = onNavigateBack,
        onDownloadRatesClick = viewModel::downloadAllRates,
        onDismissDownloadSummary = viewModel::dismissDownloadSummary,
        onSelectFromCurrency = viewModel::onSelectFromCurrency,
        onSelectToCurrency = viewModel::onSelectToCurrency,
        onFlipCurrencies = viewModel::onFlipCurrencies,
        onManageCurrencies = onManageCurrencies,
        onAddRate = onAddRate,
        onEditRate = onEditRate,
        onDeleteRate = viewModel::deleteRate,
        modifier = modifier,
    )
}

@Composable
internal fun ExchangeRateListScreenContent(
    uiState: ExchangeRateListUiState,
    snackbarHostState: SnackbarHostState,
    onNavigateBack: () -> Unit,
    onDownloadRatesClick: () -> Unit,
    onDismissDownloadSummary: () -> Unit,
    onSelectFromCurrency: (CurrencyId) -> Unit,
    onSelectToCurrency: (CurrencyId) -> Unit,
    onFlipCurrencies: () -> Unit,
    onManageCurrencies: () -> Unit,
    onAddRate: (fromCurrencyId: CurrencyId, toCurrencyId: CurrencyId) -> Unit,
    onEditRate: (fromCurrencyId: CurrencyId, toCurrencyId: CurrencyId, rateDate: LocalDate) -> Unit,
    onDeleteRate: (ExchangeRateEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val bottomBarVisibility = rememberScrollAwareVisibilityState(listState = listState)
    val locale = LocalLocale.current.platformLocale
    val dateFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    }

    var activePickerSlot by remember { mutableStateOf<CurrencyPickerSlot?>(null) }
    var selectedRateForSheet by remember { mutableStateOf<ExchangeRateEntry?>(null) }
    var pendingDeleteRate by remember { mutableStateOf<ExchangeRateEntry?>(null) }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            navigationIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.entities_navigate_back),
                    )
                }
            },
            title = {
                Text(
                    text = stringResource(R.string.exchange_rates_title),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            actions = {
                if (uiState.hasEnoughCurrencies) {
                    IconButton(
                        onClick = onDownloadRatesClick,
                        enabled = !uiState.isDownloadingRates,
                    ) {
                        if (uiState.isDownloadingRates) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.CloudDownload,
                                contentDescription = stringResource(R.string.exchange_rate_download_all),
                            )
                        }
                    }
                }
            },
            windowInsets = WindowInsets(0),
        )

        HorizontalDivider(
            thickness = Dp.Hairline,
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        val fromCurrency = uiState.fromCurrency
        val toCurrency = uiState.toCurrency

        if (!uiState.isLoading && fromCurrency != null && toCurrency != null) {
            CurrencyPairSelectorBar(
                fromCurrency = fromCurrency,
                toCurrency = toCurrency,
                onFromClick = { activePickerSlot = CurrencyPickerSlot.FROM },
                onToClick = { activePickerSlot = CurrencyPickerSlot.TO },
                onFlipClick = onFlipCurrencies,
            )

            HorizontalDivider(
                thickness = Dp.Hairline,
                color = MaterialTheme.colorScheme.outlineVariant,
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .nestedScroll(bottomBarVisibility.nestedScrollConnection),
        ) {
            when {
                uiState.isLoading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
                !uiState.hasEnoughCurrencies || fromCurrency == null || toCurrency == null -> {
                    NotEnoughCurrenciesState(
                        onManageCurrencies = onManageCurrencies,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                uiState.rates.isEmpty() -> {
                    EmptyRatesForPairState(
                        fromCode = fromCurrency.name,
                        toCode = toCurrency.name,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 88.dp),
                    ) {
                        itemsIndexed(
                            items = uiState.rates,
                            key = { _, entry -> entry.rateDate.toString() },
                        ) { index, entry ->
                            ExchangeRateRow(
                                entry = entry,
                                fromCurrency = fromCurrency,
                                toCurrency = toCurrency,
                                dateFormatter = dateFormatter,
                                onClick = { selectedRateForSheet = entry },
                            )
                            if (index < uiState.rates.lastIndex) {
                                HorizontalDivider(
                                    thickness = Dp.Hairline,
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                )
                            }
                        }
                    }
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 80.dp),
            )

            if (fromCurrency != null && toCurrency != null) {
                FloatingBottomBar(
                    visible = bottomBarVisibility.isVisible,
                    modifier = Modifier.align(Alignment.BottomCenter),
                    trailingContent = {
                        FloatingActionButton(
                            onClick = { onAddRate(fromCurrency.id, toCurrency.id) },
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = stringResource(R.string.exchange_rate_add),
                            )
                        }
                    },
                )
            }
        }
    }

    activePickerSlot?.let { slot ->
        val selectedId = when (slot) {
            CurrencyPickerSlot.FROM -> uiState.fromCurrency?.id
            CurrencyPickerSlot.TO -> uiState.toCurrency?.id
        }
        CurrencyPairPickerBottomSheet(
            title = stringResource(
                when (slot) {
                    CurrencyPickerSlot.FROM -> R.string.exchange_rate_picker_from_title
                    CurrencyPickerSlot.TO -> R.string.exchange_rate_picker_to_title
                },
            ),
            currencies = uiState.currencies,
            selectedCurrencyId = selectedId,
            onSelect = { currencyId ->
                activePickerSlot = null
                when (slot) {
                    CurrencyPickerSlot.FROM -> onSelectFromCurrency(currencyId)
                    CurrencyPickerSlot.TO -> onSelectToCurrency(currencyId)
                }
            },
            onDismiss = { activePickerSlot = null },
        )
    }

    val fromForSheet = uiState.fromCurrency
    val toForSheet = uiState.toCurrency
    if (selectedRateForSheet != null && fromForSheet != null && toForSheet != null) {
        val entry = selectedRateForSheet!!
        ExchangeRateActionsBottomSheet(
            entry = entry,
            fromCurrency = fromForSheet,
            toCurrency = toForSheet,
            dateFormatter = dateFormatter,
            onDismiss = { selectedRateForSheet = null },
            onEdit = {
                selectedRateForSheet = null
                onEditRate(entry.fromCurrencyId, entry.toCurrencyId, entry.rateDate)
            },
            onDelete = {
                selectedRateForSheet = null
                pendingDeleteRate = entry
            },
        )
    }

    if (pendingDeleteRate != null && fromForSheet != null && toForSheet != null) {
        val entry = pendingDeleteRate!!
        val formattedDate = remember(entry.rateDate, dateFormatter) {
            formatLocalDate(entry.rateDate, dateFormatter)
        }
        AlertDialog(
            onDismissRequest = { pendingDeleteRate = null },
            title = { Text(text = stringResource(R.string.exchange_rate_delete_confirm_title)) },
            text = {
                Text(
                    text = stringResource(
                        R.string.exchange_rate_delete_confirm_message,
                        fromForSheet.name,
                        toForSheet.name,
                        formattedDate,
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteRate = null
                        onDeleteRate(entry)
                    },
                ) {
                    Text(
                        text = stringResource(R.string.exchange_rate_action_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteRate = null }) {
                    Text(text = stringResource(R.string.action_cancel))
                }
            },
        )
    }

    uiState.downloadSummary?.let { summary ->
        ExchangeRateDownloadResultDialog(
            summary = summary,
            onDismiss = onDismissDownloadSummary,
        )
    }
}

@Composable
private fun CurrencyPairSelectorBar(
    fromCurrency: Currency,
    toCurrency: Currency,
    onFromClick: () -> Unit,
    onToClick: () -> Unit,
    onFlipClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CurrencyPairChip(
            label = stringResource(R.string.exchange_rate_from_label),
            currency = fromCurrency,
            onClick = onFromClick,
            modifier = Modifier.weight(1f),
        )

        FilledTonalIconButton(
            onClick = onFlipClick,
            modifier = Modifier.size(44.dp),
        ) {
            Icon(
                imageVector = Icons.Default.SwapHoriz,
                contentDescription = stringResource(R.string.exchange_rate_flip),
            )
        }

        CurrencyPairChip(
            label = stringResource(R.string.exchange_rate_to_label),
            currency = toCurrency,
            onClick = onToClick,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun CurrencyPairChip(
    label: String,
    currency: Currency,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                Text(
                    text = currency.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (currency.title.isNotBlank()) {
                    Text(
                        text = currency.title,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(
                imageVector = Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun ExchangeRateRow(
    entry: ExchangeRateEntry,
    fromCurrency: Currency,
    toCurrency: Currency,
    dateFormatter: DateTimeFormatter,
    onClick: () -> Unit,
) {
    val formattedDate = remember(entry.rateDate, dateFormatter) {
        formatLocalDate(entry.rateDate, dateFormatter)
    }
    val formattedDirectRate = remember(entry.rate) {
        ExchangeRateMath.formatRateFixed(entry.rate)
    }
    val formattedReciprocalRate = remember(entry.rate) {
        ExchangeRateMath.formatRateFixed(1.0 / entry.rate)
    }

    ListItem(
        onClick = onClick,
        supportingContent = {
            Text(
                text = stringResource(
                    R.string.exchange_rate_equivalence,
                    toCurrency.name,
                    formattedReciprocalRate,
                    fromCurrency.name,
                ),
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFeatureSettings = "tnum",
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            Text(
                text = formattedDirectRate,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFeatureSettings = "tnum",
                ),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        },
    ) {
        Text(
            text = formattedDate,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun NotEnoughCurrenciesState(
    onManageCurrencies: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Default.CurrencyExchange,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(48.dp),
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.exchange_rate_need_currencies_title),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.exchange_rate_need_currencies_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(20.dp))
        FilledTonalButton(onClick = onManageCurrencies) {
            Text(text = stringResource(R.string.exchange_rate_manage_currencies))
        }
    }
}

@Composable
private fun EmptyRatesForPairState(
    fromCode: String,
    toCode: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Default.CurrencyExchange,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(48.dp),
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.exchange_rate_empty_title),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.exchange_rate_empty_subtitle, fromCode, toCode),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ExchangeRateActionsBottomSheet(
    entry: ExchangeRateEntry,
    fromCurrency: Currency,
    toCurrency: Currency,
    dateFormatter: DateTimeFormatter,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val formattedDate = remember(entry.rateDate, dateFormatter) {
        formatLocalDate(entry.rateDate, dateFormatter)
    }
    val directText = stringResource(
        R.string.exchange_rate_equivalence,
        fromCurrency.name,
        ExchangeRateMath.formatRateFixed(entry.rate),
        toCurrency.name,
    )
    val inverseText = stringResource(
        R.string.exchange_rate_equivalence,
        toCurrency.name,
        ExchangeRateMath.formatRateFixed(1.0 / entry.rate),
        fromCurrency.name,
    )

    ExpandedModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = formattedDate,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = directText,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontFeatureSettings = "tnum",
                    ),
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = inverseText,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFeatureSettings = "tnum",
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            HorizontalDivider(
                thickness = Dp.Hairline,
                color = MaterialTheme.colorScheme.outlineVariant,
            )

            SheetActionItem(
                icon = Icons.Default.Edit,
                labelRes = R.string.exchange_rate_action_edit,
                onClick = onEdit,
            )

            HorizontalDivider(
                thickness = Dp.Hairline,
                color = MaterialTheme.colorScheme.outlineVariant,
            )

            SheetActionItem(
                icon = Icons.Default.Delete,
                labelRes = R.string.exchange_rate_action_delete,
                isDestructive = true,
                onClick = onDelete,
            )
        }
    }
}

@Composable
private fun CurrencyPairPickerBottomSheet(
    title: String,
    currencies: List<Currency>,
    selectedCurrencyId: CurrencyId?,
    onSelect: (CurrencyId) -> Unit,
    onDismiss: () -> Unit,
) {
    var searchQuery by remember { mutableStateOf("") }
    val filteredCurrencies by remember(currencies, searchQuery) {
        derivedStateOf {
            FuzzySearchMatcher.filterAndRank(
                items = currencies,
                query = searchQuery,
                primaryText = { it.name },
                secondaryText = { "${it.title} ${it.symbol}" },
            )
        }
    }

    ExpandedModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )

            PickerSearchField(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                placeholder = stringResource(R.string.exchange_rate_picker_search_placeholder),
            )

            HorizontalDivider(
                thickness = Dp.Hairline,
                color = MaterialTheme.colorScheme.outlineVariant,
            )

            if (filteredCurrencies.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.exchange_rate_picker_no_matches),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                ) {
                    itemsIndexed(
                        items = filteredCurrencies,
                        key = { _, currency -> currency.id.value },
                    ) { index, currency ->
                        val isSelected = currency.id == selectedCurrencyId
                        ListItem(
                            onClick = { onSelect(currency.id) },
                            leadingContent = {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isSelected) {
                                                MaterialTheme.colorScheme.primaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.surfaceContainerHighest
                                            },
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = currency.symbol.ifBlank { currency.name },
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        maxLines = 1,
                                    )
                                }
                            },
                            supportingContent = {
                                Text(
                                    text = currency.title.ifBlank { currency.name },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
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
                        ) {
                            Text(
                                text = currency.name,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                            )
                        }
                        if (index < filteredCurrencies.lastIndex) {
                            HorizontalDivider(
                                thickness = Dp.Hairline,
                                color = MaterialTheme.colorScheme.outlineVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ExchangeRateListScreenPreview() {
    val eur = Currency(
        id = CurrencyId(1L),
        name = "EUR",
        title = "Euro",
        symbol = "€",
        isDefault = false,
        decimals = 2,
        symbolFormat = SymbolFormat.RIGHT_SPACE,
        updateDatetime = PREVIEW_RATE_EPOCH,
    )
    val czk = Currency(
        id = CurrencyId(2L),
        name = "CZK",
        title = "Czech koruna",
        symbol = "Kč",
        isDefault = true,
        decimals = 2,
        symbolFormat = SymbolFormat.RIGHT_SPACE,
        updateDatetime = PREVIEW_RATE_EPOCH,
    )
    val usd = Currency(
        id = CurrencyId(3L),
        name = "USD",
        title = "US dollar",
        symbol = "$",
        isDefault = false,
        decimals = 2,
        symbolFormat = SymbolFormat.LEFT,
        updateDatetime = PREVIEW_RATE_EPOCH,
    )
    FintozziTheme {
        Surface {
            ExchangeRateListScreenContent(
                uiState = ExchangeRateListUiState(
                    isLoading = false,
                    currencies = listOf(czk, eur, usd),
                    fromCurrency = eur,
                    toCurrency = czk,
                    rates = listOf(
                        ExchangeRateEntry(eur.id, czk.id, LocalDate(2026, 11, 24), 25.25),
                        ExchangeRateEntry(eur.id, czk.id, LocalDate(2026, 11, 1), 25.10),
                        ExchangeRateEntry(eur.id, czk.id, LocalDate(2026, 10, 15), 24.95),
                    ),
                ),
                snackbarHostState = remember { SnackbarHostState() },
                onNavigateBack = {},
                onDownloadRatesClick = {},
                onDismissDownloadSummary = {},
                onSelectFromCurrency = {},
                onSelectToCurrency = {},
                onFlipCurrencies = {},
                onManageCurrencies = {},
                onAddRate = { _, _ -> },
                onEditRate = { _, _, _ -> },
                onDeleteRate = {},
            )
        }
    }
}
