package dev.jmakovicka.fintozzi.ui.preferences.impl

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.preferences.ExchangeRateProvider
import dev.jmakovicka.fintozzi.ui.common.ExpandedModalBottomSheet
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import kotlinx.coroutines.launch

@StringRes
private fun ExchangeRateProvider.nameRes(): Int = when (this) {
    ExchangeRateProvider.FREE_CURRENCY -> R.string.preferences_provider_free_currency_name
    ExchangeRateProvider.FRANKFURTER -> R.string.preferences_provider_frankfurter_name
}

@StringRes
private fun ExchangeRateProvider.descriptionRes(): Int = when (this) {
    ExchangeRateProvider.FREE_CURRENCY -> R.string.preferences_provider_free_currency_description
    ExchangeRateProvider.FRANKFURTER -> R.string.preferences_provider_frankfurter_description
}

@Composable
internal fun PreferencesScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PreferencesViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current

    PreferencesScreenContent(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onNavigateBack = onNavigateBack,
        onBackupSettingClick = {
            scope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(
                    message = resources.getString(R.string.preferences_backup_placeholder),
                )
            }
        },
        onExchangeRateProviderSelected = viewModel::onExchangeRateProviderSelected,
        modifier = modifier,
    )
}

@Composable
internal fun PreferencesScreenContent(
    uiState: PreferencesUiState,
    snackbarHostState: SnackbarHostState,
    onNavigateBack: () -> Unit,
    onBackupSettingClick: () -> Unit,
    onExchangeRateProviderSelected: (ExchangeRateProvider) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showProviderPicker by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            navigationIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.preferences_navigate_back),
                    )
                }
            },
            title = {
                Text(
                    text = stringResource(R.string.preferences_title),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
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
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                // Database Backup section (dummy entries ported from Financisto)
                item(key = "section_database_backup") {
                    PreferenceSectionHeader(
                        title = stringResource(R.string.preferences_section_database_backup),
                    )
                }

                item(key = "backup_folder") {
                    PreferenceActionRow(
                        icon = Icons.Default.FolderOpen,
                        title = stringResource(R.string.preferences_backup_folder_title),
                        summary = stringResource(R.string.preferences_backup_folder_summary),
                        onClick = onBackupSettingClick,
                    )
                    PreferenceItemDivider()
                }

                item(key = "auto_backup_reminder") {
                    DummyPreferenceSwitchRow(
                        icon = Icons.Default.Notifications,
                        title = stringResource(R.string.preferences_auto_backup_reminder_title),
                        summary = stringResource(R.string.preferences_auto_backup_reminder_summary),
                        onClick = onBackupSettingClick,
                    )
                    PreferenceItemDivider()
                }

                item(key = "auto_backup_enabled") {
                    DummyPreferenceSwitchRow(
                        icon = Icons.Default.Backup,
                        title = stringResource(R.string.preferences_auto_backup_enabled_title),
                        summary = stringResource(R.string.preferences_auto_backup_enabled_summary),
                        onClick = onBackupSettingClick,
                    )
                    PreferenceItemDivider()
                }

                item(key = "auto_backup_time") {
                    PreferenceActionRow(
                        icon = Icons.Default.Schedule,
                        title = stringResource(R.string.preferences_auto_backup_time_title),
                        summary = stringResource(R.string.preferences_auto_backup_time_summary),
                        onClick = onBackupSettingClick,
                    )
                    PreferenceItemDivider()
                }

                item(key = "auto_backup_warning") {
                    DummyPreferenceSwitchRow(
                        icon = Icons.Default.WarningAmber,
                        title = stringResource(R.string.preferences_auto_backup_warning_title),
                        summary = stringResource(R.string.preferences_auto_backup_warning_summary),
                        onClick = onBackupSettingClick,
                    )
                }

                item(key = "section_divider_exchange_rates") {
                    HorizontalDivider(
                        modifier = Modifier.padding(top = 8.dp),
                        thickness = Dp.Hairline,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                }

                // Exchange Rates section
                item(key = "section_exchange_rates") {
                    PreferenceSectionHeader(
                        title = stringResource(R.string.preferences_section_exchange_rates),
                    )
                }

                item(key = "exchange_rate_provider") {
                    val provider = uiState.exchangeRateProvider
                    val providerSummary = stringResource(
                        R.string.preferences_exchange_rate_provider_summary,
                        stringResource(provider.nameRes()),
                        stringResource(provider.descriptionRes()),
                    )
                    PreferenceActionRow(
                        icon = Icons.Default.CurrencyExchange,
                        title = stringResource(R.string.preferences_exchange_rate_provider_title),
                        summary = providerSummary,
                        onClick = { showProviderPicker = true },
                    )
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

    if (showProviderPicker) {
        ExchangeRateProviderPickerBottomSheet(
            selectedProvider = uiState.exchangeRateProvider,
            onSelect = { provider ->
                showProviderPicker = false
                onExchangeRateProviderSelected(provider)
            },
            onDismiss = { showProviderPicker = false },
        )
    }
}

@Composable
private fun PreferenceSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp),
    )
}

@Composable
private fun PreferenceItemDivider() {
    HorizontalDivider(
        thickness = Dp.Hairline,
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

@Composable
private fun PreferenceActionRow(
    icon: ImageVector,
    title: String,
    summary: String,
    onClick: () -> Unit,
) {
    ListItem(
        onClick = onClick,
        leadingContent = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        supportingContent = {
            Text(text = summary)
        },
        trailingContent = {
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    ) {
        Text(text = title)
    }
}

@Composable
private fun DummyPreferenceSwitchRow(
    icon: ImageVector,
    title: String,
    summary: String,
    onClick: () -> Unit,
) {
    ListItem(
        onClick = onClick,
        leadingContent = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        supportingContent = {
            Text(text = summary)
        },
        trailingContent = {
            Switch(
                checked = false,
                onCheckedChange = null,
                enabled = false,
            )
        },
    ) {
        Text(text = title)
    }
}

@Composable
private fun ExchangeRateProviderPickerBottomSheet(
    selectedProvider: ExchangeRateProvider,
    onSelect: (ExchangeRateProvider) -> Unit,
    onDismiss: () -> Unit,
) {
    val providers = ExchangeRateProvider.entries
    ExpandedModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
        ) {
            Text(
                text = stringResource(R.string.preferences_exchange_rate_provider_picker_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            )

            HorizontalDivider(
                thickness = Dp.Hairline,
                color = MaterialTheme.colorScheme.outlineVariant,
            )

            providers.forEachIndexed { index, provider ->
                val isSelected = provider == selectedProvider
                ListItem(
                    onClick = { onSelect(provider) },
                    leadingContent = {
                        RadioButton(
                            selected = isSelected,
                            onClick = null,
                        )
                    },
                    supportingContent = {
                        Text(text = stringResource(provider.descriptionRes()))
                    },
                ) {
                    Text(
                        text = stringResource(provider.nameRes()),
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
                if (index < providers.lastIndex) {
                    HorizontalDivider(
                        thickness = Dp.Hairline,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun PreferencesScreenPreview() {
    FintozziTheme {
        Surface {
            PreferencesScreenContent(
                uiState = PreferencesUiState(
                    exchangeRateProvider = ExchangeRateProvider.FREE_CURRENCY,
                ),
                snackbarHostState = remember { SnackbarHostState() },
                onNavigateBack = {},
                onBackupSettingClick = {},
                onExchangeRateProviderSelected = {},
            )
        }
    }
}
