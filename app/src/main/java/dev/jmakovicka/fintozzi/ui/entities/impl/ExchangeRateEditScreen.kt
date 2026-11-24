package dev.jmakovicka.fintozzi.ui.entities.impl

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
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.transaction.ExchangeRateMath
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.SymbolFormat
import dev.jmakovicka.fintozzi.ui.common.CalculatorBottomSheet
import dev.jmakovicka.fintozzi.ui.common.EntitySelectorField
import dev.jmakovicka.fintozzi.ui.common.LocalDatePickerDialog
import dev.jmakovicka.fintozzi.ui.common.formatLocalDate
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.time.Instant

private val EDIT_PREVIEW_EPOCH: Instant = Instant.fromEpochMilliseconds(0)

@Composable
internal fun ExchangeRateEditScreen(
    viewModel: ExchangeRateEditViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current

    LaunchedEffect(uiState.isSaved, uiState.isInvalid) {
        if (uiState.isSaved || uiState.isInvalid) {
            onNavigateBack()
        }
    }

    LaunchedEffect(uiState.downloadError) {
        val error = uiState.downloadError
        if (error != null) {
            val detail = error.ifBlank {
                resources.getString(R.string.exchange_rate_download_unknown_error)
            }
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(
                message = resources.getString(R.string.exchange_rate_download_single_error, detail),
            )
            viewModel.clearDownloadError()
        }
    }

    ExchangeRateEditScreenContent(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onNavigateBack = onNavigateBack,
        onSaveClick = viewModel::save,
        onDateSelected = viewModel::onDateSelected,
        onRateChanged = viewModel::onRateChanged,
        onFlipDirection = viewModel::onFlipDirection,
        onDownloadRateClick = viewModel::downloadRate,
        modifier = modifier,
    )
}

@Composable
internal fun ExchangeRateEditScreenContent(
    uiState: ExchangeRateEditUiState,
    snackbarHostState: SnackbarHostState,
    onNavigateBack: () -> Unit,
    onSaveClick: () -> Unit,
    onDateSelected: (LocalDate) -> Unit,
    onRateChanged: (String) -> Unit,
    onFlipDirection: () -> Unit,
    onDownloadRateClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current
    val locale = LocalLocale.current.platformLocale
    val dateFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    }

    var showDatePicker by remember { mutableStateOf(false) }
    var showCalculator by remember { mutableStateOf(false) }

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
                            R.string.exchange_rate_edit_title
                        } else {
                            R.string.exchange_rate_edit_new_title
                        },
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            actions = {
                TextButton(
                    onClick = onSaveClick,
                    enabled = !uiState.isLoading && !uiState.isSaving && !uiState.isDownloadingRate &&
                        uiState.fromCurrency != null && uiState.toCurrency != null,
                ) {
                    Text(text = stringResource(R.string.exchange_rate_edit_save))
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
                .fillMaxWidth(),
        ) {
            if (uiState.isLoading || uiState.fromCurrency == null || uiState.toCurrency == null) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            } else {
                val fromCurrency = uiState.fromCurrency
                val toCurrency = uiState.toCurrency
                val parsedRate = uiState.parsedRate
                val formattedDate = remember(uiState.rateDate, dateFormatter) {
                    formatLocalDate(uiState.rateDate, dateFormatter)
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .imePadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // Live pair & conversion preview card
                    OutlinedCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.exchange_rate_edit_preview_label),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = "${fromCurrency.name} → ${toCurrency.name}",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                FilledTonalIconButton(
                                    onClick = {
                                        focusManager.clearFocus()
                                        onFlipDirection()
                                    },
                                    enabled = !uiState.isDownloadingRate,
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.SwapHoriz,
                                        contentDescription = stringResource(R.string.exchange_rate_flip),
                                    )
                                }
                            }

                            HorizontalDivider(
                                thickness = Dp.Hairline,
                                color = MaterialTheme.colorScheme.outlineVariant,
                            )

                            if (parsedRate != null) {
                                Text(
                                    text = stringResource(
                                        R.string.exchange_rate_equivalence,
                                        fromCurrency.name,
                                        ExchangeRateMath.formatRateFixed(parsedRate),
                                        toCurrency.name,
                                    ),
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontFeatureSettings = "tnum",
                                    ),
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = stringResource(
                                        R.string.exchange_rate_equivalence,
                                        toCurrency.name,
                                        ExchangeRateMath.formatRateFixed(1.0 / parsedRate),
                                        fromCurrency.name,
                                    ),
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            } else {
                                Text(
                                    text = "—",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    // Date selector
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        EntitySelectorField(
                            label = stringResource(R.string.exchange_rate_edit_date_label),
                            value = formattedDate,
                            leadingIcon = Icons.Default.CalendarToday,
                            onClick = {
                                focusManager.clearFocus()
                                showDatePicker = true
                            },
                        )
                        if (uiState.willOverwriteExisting) {
                            Text(
                                text = stringResource(R.string.exchange_rate_edit_overwrite_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.padding(start = 12.dp),
                            )
                        }
                    }

                    // Rate input + calculator + online download action
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = uiState.rateText,
                            onValueChange = onRateChanged,
                            enabled = !uiState.isDownloadingRate,
                            modifier = Modifier.weight(1f),
                            label = {
                                Text(text = stringResource(R.string.exchange_rate_edit_rate_label))
                            },
                            placeholder = { Text(text = "1.00000") },
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                fontFeatureSettings = "tnum",
                            ),
                            isError = uiState.showRateError,
                            supportingText = if (uiState.showRateError) {
                                {
                                    Text(text = stringResource(R.string.exchange_rate_edit_rate_error))
                                }
                            } else {
                                null
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Decimal,
                                imeAction = ImeAction.Done,
                            ),
                        )

                        FilledTonalIconButton(
                            onClick = {
                                focusManager.clearFocus()
                                showCalculator = true
                            },
                            enabled = !uiState.isDownloadingRate,
                            modifier = Modifier
                                .padding(top = 8.dp)
                                .size(48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Calculate,
                                contentDescription = stringResource(R.string.exchange_rate_edit_calculator),
                            )
                        }

                        FilledTonalIconButton(
                            onClick = {
                                focusManager.clearFocus()
                                onDownloadRateClick()
                            },
                            enabled = !uiState.isDownloadingRate,
                            modifier = Modifier
                                .padding(top = 8.dp)
                                .size(48.dp),
                        ) {
                            if (uiState.isDownloadingRate) {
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
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp),
            )
        }
    }

    if (showDatePicker) {
        LocalDatePickerDialog(
            initialDate = uiState.rateDate,
            onDateSelected = { selected ->
                showDatePicker = false
                onDateSelected(selected)
            },
            onDismiss = { showDatePicker = false },
        )
    }

    if (showCalculator) {
        CalculatorBottomSheet(
            initialValue = uiState.rateText,
            title = stringResource(R.string.exchange_rate_edit_rate_label),
            maxDecimals = ExchangeRateMath.RATE_SCALE,
            onConfirm = { result ->
                onRateChanged(ExchangeRateMath.formatRateForInput(result.abs().toDouble()))
            },
            onDismiss = { showCalculator = false },
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ExchangeRateEditScreenPreview() {
    val eur = Currency(
        id = CurrencyId(1L),
        name = "EUR",
        title = "Euro",
        symbol = "€",
        isDefault = false,
        decimals = 2,
        symbolFormat = SymbolFormat.RIGHT_SPACE,
        updateDatetime = EDIT_PREVIEW_EPOCH,
    )
    val czk = Currency(
        id = CurrencyId(2L),
        name = "CZK",
        title = "Czech koruna",
        symbol = "Kč",
        isDefault = true,
        decimals = 2,
        symbolFormat = SymbolFormat.RIGHT_SPACE,
        updateDatetime = EDIT_PREVIEW_EPOCH,
    )
    FintozziTheme {
        Surface {
            ExchangeRateEditScreenContent(
                uiState = ExchangeRateEditUiState(
                    isLoading = false,
                    isEditing = true,
                    fromCurrency = eur,
                    toCurrency = czk,
                    rateDate = LocalDate(2026, 11, 24),
                    originalDate = LocalDate(2026, 11, 24),
                    rateText = "25.25",
                ),
                snackbarHostState = remember { SnackbarHostState() },
                onNavigateBack = {},
                onSaveClick = {},
                onDateSelected = {},
                onRateChanged = {},
                onFlipDirection = {},
                onDownloadRateClick = {},
            )
        }
    }
}
