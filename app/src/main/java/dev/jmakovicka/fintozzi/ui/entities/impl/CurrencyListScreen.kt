package dev.jmakovicka.fintozzi.ui.entities.impl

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
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import dev.jmakovicka.fintozzi.data.currency.CurrencyPreset
import dev.jmakovicka.fintozzi.data.currency.CurrencySeparator
import dev.jmakovicka.fintozzi.data.format.MoneyFormatter
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.SymbolFormat
import dev.jmakovicka.fintozzi.ui.common.ExpandedModalBottomSheet
import dev.jmakovicka.fintozzi.ui.common.FloatingBottomBar
import dev.jmakovicka.fintozzi.ui.common.FuzzySearchMatcher
import dev.jmakovicka.fintozzi.ui.common.PickerSearchField
import dev.jmakovicka.fintozzi.ui.common.SheetActionItem
import dev.jmakovicka.fintozzi.ui.common.rememberScrollAwareVisibilityState
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import kotlinx.coroutines.launch
import kotlin.time.Instant

private const val SAMPLE_PREVIEW_AMOUNT_MINOR_UNITS: Long = 100_000L
private val EPOCH_INSTANT: Instant = Instant.fromEpochMilliseconds(0)

@Composable
internal fun CurrencyListScreen(
    onNavigateBack: () -> Unit,
    onCreateCustomCurrency: () -> Unit,
    onEditCurrency: (CurrencyId) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CurrencyListViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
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

    CurrencyListScreenContent(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onNavigateBack = onNavigateBack,
        onDownloadRatesClick = {
            if (uiState.currencies.size < 2) {
                scope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(
                        message = resources.getString(R.string.currency_download_rates_need_two),
                    )
                }
            } else {
                viewModel.downloadAllRates()
            }
        },
        onDismissDownloadSummary = viewModel::dismissDownloadSummary,
        onAddClick = viewModel::openPresetPicker,
        onDismissPresetPicker = viewModel::dismissPresetPicker,
        onSelectPreset = viewModel::addPreset,
        onCreateCustomCurrency = {
            viewModel.dismissPresetPicker()
            onCreateCustomCurrency()
        },
        onEditCurrency = onEditCurrency,
        onMakeDefault = viewModel::makeDefault,
        onDeleteCurrency = viewModel::deleteCurrency,
        onDismissDeleteInUseDialog = viewModel::dismissDeleteInUseDialog,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CurrencyListScreenContent(
    uiState: CurrencyListUiState,
    snackbarHostState: SnackbarHostState,
    onNavigateBack: () -> Unit,
    onDownloadRatesClick: () -> Unit,
    onDismissDownloadSummary: () -> Unit,
    onAddClick: () -> Unit,
    onDismissPresetPicker: () -> Unit,
    onSelectPreset: (CurrencyPreset) -> Unit,
    onCreateCustomCurrency: () -> Unit,
    onEditCurrency: (CurrencyId) -> Unit,
    onMakeDefault: (CurrencyId) -> Unit,
    onDeleteCurrency: (Currency) -> Unit,
    onDismissDeleteInUseDialog: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val bottomBarVisibility = rememberScrollAwareVisibilityState(listState = listState)
    val locale = LocalLocale.current.platformLocale

    var selectedCurrencyForSheet by remember { mutableStateOf<Currency?>(null) }
    var pendingDeleteCurrency by remember { mutableStateOf<Currency?>(null) }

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
                    text = stringResource(R.string.currencies_title),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            actions = {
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
                            contentDescription = stringResource(R.string.currency_download_rates),
                        )
                    }
                }
            },
            windowInsets = WindowInsets(0),
        )

        HorizontalDivider(
            thickness = Dp.Hairline,
            color = MaterialTheme.colorScheme.outlineVariant,
        )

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
                uiState.currencies.isEmpty() -> {
                    EmptyCurrenciesState(modifier = Modifier.fillMaxSize())
                }
                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 88.dp),
                    ) {
                        itemsIndexed(
                            items = uiState.currencies,
                            key = { _, currency -> currency.id.value },
                        ) { index, currency ->
                            val formattedSample = remember(currency, locale) {
                                MoneyFormatter.formatAmount(
                                    amountMinorUnits = SAMPLE_PREVIEW_AMOUNT_MINOR_UNITS,
                                    currency = currency,
                                    locale = locale,
                                )
                            }
                            CurrencyListRow(
                                currency = currency,
                                formattedSample = formattedSample,
                                onClick = { selectedCurrencyForSheet = currency },
                            )
                            if (index < uiState.currencies.lastIndex) {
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

            FloatingBottomBar(
                visible = bottomBarVisibility.isVisible,
                modifier = Modifier.align(Alignment.BottomCenter),
                trailingContent = {
                    FloatingActionButton(onClick = onAddClick) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = stringResource(R.string.currency_add),
                        )
                    }
                },
            )
        }
    }

    selectedCurrencyForSheet?.let { currency ->
        val sampleText = remember(currency, locale) {
            MoneyFormatter.formatAmount(
                amountMinorUnits = SAMPLE_PREVIEW_AMOUNT_MINOR_UNITS,
                currency = currency,
                locale = locale,
            )
        }
        CurrencyActionsBottomSheet(
            currency = currency,
            formattedSample = sampleText,
            onDismiss = { selectedCurrencyForSheet = null },
            onEdit = {
                selectedCurrencyForSheet = null
                onEditCurrency(currency.id)
            },
            onMakeDefault = {
                selectedCurrencyForSheet = null
                onMakeDefault(currency.id)
            },
            onDelete = {
                selectedCurrencyForSheet = null
                pendingDeleteCurrency = currency
            },
        )
    }

    pendingDeleteCurrency?.let { currency ->
        AlertDialog(
            onDismissRequest = { pendingDeleteCurrency = null },
            title = { Text(stringResource(R.string.currency_delete_confirm_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.currency_delete_confirm_message,
                        currency.title,
                        currency.name,
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteCurrency = null
                        onDeleteCurrency(currency)
                    },
                ) {
                    Text(
                        text = stringResource(R.string.action_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteCurrency = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (uiState.deleteInUseCurrencyTitle != null) {
        AlertDialog(
            onDismissRequest = onDismissDeleteInUseDialog,
            title = { Text(stringResource(R.string.currency_delete_in_use_title)) },
            text = { Text(stringResource(R.string.currency_delete_in_use_message)) },
            confirmButton = {
                TextButton(onClick = onDismissDeleteInUseDialog) {
                    Text(stringResource(R.string.action_ok))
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

    if (uiState.isPresetPickerVisible) {
        val existingCodes = remember(uiState.currencies) {
            uiState.currencies.mapTo(mutableSetOf()) { it.name.uppercase() }
        }
        CurrencyPresetPickerBottomSheet(
            presets = uiState.presets,
            isLoading = uiState.isPresetsLoading,
            existingCodes = existingCodes,
            onDismiss = onDismissPresetPicker,
            onSelectPreset = onSelectPreset,
            onCreateCustomCurrency = onCreateCustomCurrency,
        )
    }
}

@Composable
private fun CurrencyCodeBadge(
    code: String,
    isDefault: Boolean,
    modifier: Modifier = Modifier,
) {
    val containerColor = if (isDefault) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val contentColor = if (isDefault) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Box(
        modifier = modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = code.take(3),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            maxLines = 1,
        )
    }
}

@Composable
private fun CurrencyListRow(
    currency: Currency,
    formattedSample: String,
    onClick: () -> Unit,
) {
    ListItem(
        onClick = onClick,
        leadingContent = {
            CurrencyCodeBadge(
                code = currency.name,
                isDefault = currency.isDefault,
            )
        },
        supportingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "${currency.name} · ${currency.symbol}",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (currency.isDefault) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Home,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                text = stringResource(R.string.currency_default_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                }
            }
        },
        trailingContent = {
            Text(
                text = formattedSample,
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        },
    ) {
        Text(
            text = currency.title,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CurrencyActionsBottomSheet(
    currency: Currency,
    formattedSample: String,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onMakeDefault: () -> Unit,
    onDelete: () -> Unit,
) {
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
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CurrencyCodeBadge(
                    code = currency.name,
                    isDefault = currency.isDefault,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = currency.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${currency.name} · $formattedSample",
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            HorizontalDivider(
                thickness = Dp.Hairline,
                color = MaterialTheme.colorScheme.outlineVariant,
            )

            SheetActionItem(
                icon = Icons.Default.Edit,
                labelRes = R.string.currency_action_edit,
                onClick = onEdit,
            )

            if (!currency.isDefault) {
                SheetActionItem(
                    icon = Icons.Default.Home,
                    labelRes = R.string.currency_action_make_default,
                    onClick = onMakeDefault,
                )
            }

            HorizontalDivider(
                thickness = Dp.Hairline,
                color = MaterialTheme.colorScheme.outlineVariant,
            )

            SheetActionItem(
                icon = Icons.Default.Delete,
                labelRes = R.string.currency_action_delete,
                onClick = onDelete,
                isDestructive = true,
            )
        }
    }
}

@Composable
private fun CurrencyPresetPickerBottomSheet(
    presets: List<CurrencyPreset>,
    isLoading: Boolean,
    existingCodes: Set<String>,
    onDismiss: () -> Unit,
    onSelectPreset: (CurrencyPreset) -> Unit,
    onCreateCustomCurrency: () -> Unit,
) {
    var searchQuery by remember { mutableStateOf("") }
    val locale = LocalLocale.current.platformLocale
    val filteredPresets by remember(presets, searchQuery) {
        derivedStateOf {
            FuzzySearchMatcher.filterAndRank(
                items = presets,
                query = searchQuery,
                primaryText = { it.code },
                secondaryText = { "${it.title} ${it.symbol}" },
            )
        }
    }

    ExpandedModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            Text(
                text = stringResource(R.string.currency_preset_picker_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )

            ListItem(
                onClick = onCreateCustomCurrency,
                leadingContent = {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                },
                supportingContent = {
                    Text(text = stringResource(R.string.currency_preset_custom_subtitle))
                },
            ) {
                Text(
                    text = stringResource(R.string.currency_preset_custom_title),
                    fontWeight = FontWeight.Medium,
                )
            }

            HorizontalDivider(
                thickness = Dp.Hairline,
                color = MaterialTheme.colorScheme.outlineVariant,
            )

            PickerSearchField(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                placeholder = stringResource(R.string.currency_preset_search_placeholder),
            )

            when {
                isLoading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(200.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
                filteredPresets.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.currency_preset_no_matches),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp),
                        contentPadding = PaddingValues(bottom = 16.dp),
                    ) {
                        itemsIndexed(
                            items = filteredPresets,
                            key = { _, preset -> preset.code },
                        ) { index, preset ->
                            val alreadyAdded = preset.code in existingCodes
                            val formattedPreview = remember(preset, locale) {
                                MoneyFormatter.formatAmount(
                                    amountMinorUnits = SAMPLE_PREVIEW_AMOUNT_MINOR_UNITS,
                                    currency = preset.toCurrency(isDefault = false, now = EPOCH_INSTANT),
                                    locale = locale,
                                )
                            }
                            ListItem(
                                onClick = { onSelectPreset(preset) },
                                leadingContent = {
                                    CurrencyCodeBadge(
                                        code = preset.code,
                                        isDefault = false,
                                    )
                                },
                                supportingContent = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = formattedPreview,
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontFeatureSettings = "tnum",
                                            ),
                                            maxLines = 1,
                                        )
                                        if (alreadyAdded) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = MaterialTheme.colorScheme.secondaryContainer,
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.currency_preset_added_badge),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                                )
                                            }
                                        }
                                    }
                                },
                            ) {
                                Text(
                                    text = preset.title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (index < filteredPresets.lastIndex) {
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
}

@Composable
private fun EmptyCurrenciesState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Default.Payments,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(48.dp),
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.currency_empty_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.currency_empty_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun CurrencyListScreenPreview() {
    val czk = Currency(
        id = CurrencyId(1L),
        name = "CZK",
        title = "Czech koruna",
        symbol = "Kč",
        isDefault = true,
        decimals = 2,
        decimalSeparator = CurrencySeparator.COMMA.storedValue,
        groupSeparator = CurrencySeparator.SPACE.storedValue,
        symbolFormat = SymbolFormat.RIGHT_SPACE,
    )
    val eur = Currency(
        id = CurrencyId(2L),
        name = "EUR",
        title = "Euro",
        symbol = "€",
        isDefault = false,
        decimals = 2,
        decimalSeparator = CurrencySeparator.COMMA.storedValue,
        groupSeparator = CurrencySeparator.SPACE.storedValue,
        symbolFormat = SymbolFormat.RIGHT_SPACE,
    )
    val usd = Currency(
        id = CurrencyId(3L),
        name = "USD",
        title = "United States dollar",
        symbol = "$",
        isDefault = false,
        decimals = 2,
        decimalSeparator = CurrencySeparator.PERIOD.storedValue,
        groupSeparator = CurrencySeparator.COMMA.storedValue,
        symbolFormat = SymbolFormat.LEFT,
    )
    FintozziTheme {
        Surface {
            CurrencyListScreenContent(
                uiState = CurrencyListUiState(
                    isLoading = false,
                    currencies = listOf(czk, eur, usd),
                ),
                snackbarHostState = remember { SnackbarHostState() },
                onNavigateBack = {},
                onDownloadRatesClick = {},
                onDismissDownloadSummary = {},
                onAddClick = {},
                onDismissPresetPicker = {},
                onSelectPreset = {},
                onCreateCustomCurrency = {},
                onEditCurrency = {},
                onMakeDefault = {},
                onDeleteCurrency = {},
                onDismissDeleteInUseDialog = {},
            )
        }
    }
}
