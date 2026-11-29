package dev.jmakovicka.fintozzi.ui.preferences.impl

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.preferences.AutoBackupRunOutcome
import dev.jmakovicka.fintozzi.data.preferences.AutoBackupSettings
import dev.jmakovicka.fintozzi.data.preferences.AutoBackupTime
import dev.jmakovicka.fintozzi.data.preferences.ExchangeRateProvider
import dev.jmakovicka.fintozzi.data.preferences.ExchangeRateSource
import dev.jmakovicka.fintozzi.data.preferences.FirstDayOfWeek
import dev.jmakovicka.fintozzi.ui.common.ExpandedModalBottomSheet
import dev.jmakovicka.fintozzi.ui.common.SectionHeader
import dev.jmakovicka.fintozzi.ui.common.displayNameRes
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import kotlinx.datetime.isoDayNumber
import java.time.DayOfWeek as JavaDayOfWeek
import java.time.Instant as JavaInstant
import java.time.LocalTime as JavaLocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

@StringRes
private fun ExchangeRateProvider.descriptionRes(): Int = when (this) {
    ExchangeRateProvider.FREE_CURRENCY -> R.string.preferences_provider_free_currency_description
    ExchangeRateProvider.FRANKFURTER -> R.string.preferences_provider_frankfurter_description
    ExchangeRateProvider.FLOAT_RATES -> R.string.preferences_provider_float_rates_description
}

@StringRes
private fun ExchangeRateSource.displayNameRes(): Int = when (this) {
    ExchangeRateSource.EXCHANGE_RATES -> R.string.preferences_rate_source_exchange_rates_name
    ExchangeRateSource.HISTORICAL_TRANSACTIONS -> R.string.preferences_rate_source_historical_transactions_name
}

@StringRes
private fun ExchangeRateSource.descriptionRes(): Int = when (this) {
    ExchangeRateSource.EXCHANGE_RATES -> R.string.preferences_rate_source_exchange_rates_description
    ExchangeRateSource.HISTORICAL_TRANSACTIONS -> R.string.preferences_rate_source_historical_transactions_description
}

@StringRes
private fun FirstDayOfWeek.displayNameRes(): Int = when (this) {
    FirstDayOfWeek.SYSTEM_DEFAULT -> R.string.preferences_first_day_of_week_system_default_name
    FirstDayOfWeek.SUNDAY -> R.string.preferences_first_day_of_week_sunday_name
    FirstDayOfWeek.MONDAY -> R.string.preferences_first_day_of_week_monday_name
}

private fun formatSystemDefaultWeekday(locale: Locale): String {
    val resolvedDay = FirstDayOfWeek.SYSTEM_DEFAULT.resolveDayOfWeek(locale)
    return JavaDayOfWeek.of(resolvedDay.isoDayNumber).getDisplayName(TextStyle.FULL, locale)
}

@Composable
internal fun PreferencesScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PreferencesViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    var pendingEnableAfterFolderPick by remember { mutableStateOf(false) }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        val shouldEnable = pendingEnableAfterFolderPick
        pendingEnableAfterFolderPick = false
        if (treeUri != null) {
            viewModel.onBackupFolderSelected(
                treeUri = treeUri,
                enableAutoBackupAfterPick = shouldEnable,
            )
        } else if (shouldEnable) {
            viewModel.onFolderPickCancelledForEnable()
        }
    }

    LaunchedEffect(viewModel, resources) {
        viewModel.messages.collect { message ->
            val text = when (message) {
                is PreferencesMessage.FolderSelected -> resources.getString(
                    R.string.preferences_backup_folder_selected,
                    message.displayName,
                )
                PreferencesMessage.FolderRequiredForAutoBackup -> resources.getString(
                    R.string.preferences_backup_folder_required,
                )
                PreferencesMessage.FolderAccessError -> resources.getString(
                    R.string.preferences_backup_folder_error,
                )
            }
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message = text)
        }
    }

    PreferencesScreenContent(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onNavigateBack = onNavigateBack,
        onPickBackupFolder = {
            pendingEnableAfterFolderPick = false
            val initialUri = uiState.autoBackup.folderUri?.let { runCatching { it.toUri() }.getOrNull() }
            folderPickerLauncher.launch(initialUri)
        },
        onAutoBackupReminderToggled = viewModel::onAutoBackupReminderToggled,
        onAutoBackupEnabledToggled = { enabled ->
            if (enabled && (!uiState.autoBackup.hasFolder || uiState.isBackupFolderAccessLost)) {
                pendingEnableAfterFolderPick = true
                val initialUri = uiState.autoBackup.folderUri?.let {
                    runCatching { it.toUri() }.getOrNull()
                }
                folderPickerLauncher.launch(initialUri)
            } else {
                viewModel.onAutoBackupEnabledToggled(enabled)
            }
        },
        onAutoBackupTimeSelected = viewModel::onAutoBackupTimeSelected,
        onAutoBackupWarningToggled = viewModel::onAutoBackupWarningToggled,
        onExchangeRateProviderSelected = viewModel::onExchangeRateProviderSelected,
        onExchangeRateSourceSelected = viewModel::onExchangeRateSourceSelected,
        onFirstDayOfWeekSelected = viewModel::onFirstDayOfWeekSelected,
        modifier = modifier,
    )
}

@Composable
internal fun PreferencesScreenContent(
    uiState: PreferencesUiState,
    snackbarHostState: SnackbarHostState,
    onNavigateBack: () -> Unit,
    onPickBackupFolder: () -> Unit,
    onAutoBackupReminderToggled: (Boolean) -> Unit,
    onAutoBackupEnabledToggled: (Boolean) -> Unit,
    onAutoBackupTimeSelected: (AutoBackupTime) -> Unit,
    onAutoBackupWarningToggled: (Boolean) -> Unit,
    onExchangeRateProviderSelected: (ExchangeRateProvider) -> Unit,
    onExchangeRateSourceSelected: (ExchangeRateSource) -> Unit,
    onFirstDayOfWeekSelected: (FirstDayOfWeek) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showProviderPicker by remember { mutableStateOf(false) }
    var showRateSourcePicker by remember { mutableStateOf(false) }
    var showFirstDayOfWeekPicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }

    val locale = LocalLocale.current.platformLocale
    val timeFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)
    }
    val dateTimeFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withLocale(locale)
    }

    val autoBackup = uiState.autoBackup
    val formattedScheduledTime = remember(autoBackup.time, timeFormatter) {
        timeFormatter.format(JavaLocalTime.of(autoBackup.time.hour, autoBackup.time.minute))
    }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            navigationIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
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
                // Database Backup section
                item(key = "section_database_backup") {
                    SectionHeader(
                        title = stringResource(R.string.preferences_section_database_backup),
                    )
                }

                item(key = "backup_folder") {
                    val folderLabel = autoBackup.folderDisplayName
                        ?.takeIf { it.isNotBlank() }
                        ?: autoBackup.folderUri
                    val folderSummary = when {
                        folderLabel == null -> stringResource(R.string.preferences_backup_folder_summary)
                        uiState.isBackupFolderAccessLost -> stringResource(
                            R.string.preferences_backup_folder_access_lost,
                            folderLabel,
                        )
                        else -> folderLabel
                    }
                    PreferenceActionRow(
                        icon = Icons.Default.FolderOpen,
                        title = stringResource(R.string.preferences_backup_folder_title),
                        summary = folderSummary,
                        summaryColor = if (uiState.isBackupFolderAccessLost) {
                            MaterialTheme.colorScheme.error
                        } else {
                            Color.Unspecified
                        },
                        onClick = onPickBackupFolder,
                    )
                    PreferenceItemDivider()
                }

                item(key = "auto_backup_reminder") {
                    PreferenceSwitchRow(
                        icon = Icons.Default.Notifications,
                        title = stringResource(R.string.preferences_auto_backup_reminder_title),
                        summary = stringResource(R.string.preferences_auto_backup_reminder_summary),
                        checked = autoBackup.reminderEnabled,
                        onCheckedChange = onAutoBackupReminderToggled,
                    )
                    PreferenceItemDivider()
                }

                item(key = "auto_backup_enabled") {
                    val enabledSummary = formatAutoBackupStatusSummary(
                        settings = autoBackup,
                        dateTimeFormatter = dateTimeFormatter,
                    )
                    PreferenceSwitchRow(
                        icon = Icons.Default.Backup,
                        title = stringResource(R.string.preferences_auto_backup_enabled_title),
                        summary = enabledSummary,
                        checked = autoBackup.enabled,
                        onCheckedChange = onAutoBackupEnabledToggled,
                    )
                    PreferenceItemDivider()
                }

                item(key = "auto_backup_time") {
                    PreferenceActionRow(
                        icon = Icons.Default.Schedule,
                        title = stringResource(R.string.preferences_auto_backup_time_title),
                        summary = stringResource(
                            R.string.preferences_auto_backup_time_summary,
                            formattedScheduledTime,
                        ),
                        enabled = autoBackup.enabled,
                        onClick = { showTimePicker = true },
                    )
                    PreferenceItemDivider()
                }

                item(key = "auto_backup_warning") {
                    PreferenceSwitchRow(
                        icon = Icons.Default.WarningAmber,
                        title = stringResource(R.string.preferences_auto_backup_warning_title),
                        summary = stringResource(R.string.preferences_auto_backup_warning_summary),
                        checked = autoBackup.warningEnabled,
                        enabled = autoBackup.enabled,
                        onCheckedChange = onAutoBackupWarningToggled,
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
                    SectionHeader(
                        title = stringResource(R.string.preferences_section_exchange_rates),
                    )
                }

                item(key = "exchange_rate_provider") {
                    val provider = uiState.exchangeRateProvider
                    val providerSummary = stringResource(
                        R.string.preferences_exchange_rate_provider_summary,
                        stringResource(provider.displayNameRes()),
                        stringResource(provider.descriptionRes()),
                    )
                    PreferenceActionRow(
                        icon = Icons.Default.CurrencyExchange,
                        title = stringResource(R.string.preferences_exchange_rate_provider_title),
                        summary = providerSummary,
                        onClick = { showProviderPicker = true },
                    )
                    PreferenceItemDivider()
                }

                item(key = "exchange_rate_source") {
                    val source = uiState.exchangeRateSource
                    val sourceSummary = stringResource(
                        R.string.preferences_exchange_rate_provider_summary,
                        stringResource(source.displayNameRes()),
                        stringResource(source.descriptionRes()),
                    )
                    PreferenceActionRow(
                        icon = Icons.Default.History,
                        title = stringResource(R.string.preferences_exchange_rate_source_title),
                        summary = sourceSummary,
                        onClick = { showRateSourcePicker = true },
                    )
                }

                item(key = "section_divider_calendar_periods") {
                    HorizontalDivider(
                        modifier = Modifier.padding(top = 8.dp),
                        thickness = Dp.Hairline,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                }

                // Calendar & Periods section
                item(key = "section_calendar_periods") {
                    SectionHeader(
                        title = stringResource(R.string.preferences_section_calendar_periods),
                    )
                }

                item(key = "first_day_of_week") {
                    val firstDay = uiState.firstDayOfWeek
                    val summary = if (firstDay == FirstDayOfWeek.SYSTEM_DEFAULT) {
                        val resolvedName = remember(locale) { formatSystemDefaultWeekday(locale) }
                        stringResource(
                            R.string.preferences_exchange_rate_provider_summary,
                            stringResource(firstDay.displayNameRes()),
                            resolvedName,
                        )
                    } else {
                        stringResource(firstDay.displayNameRes())
                    }
                    PreferenceActionRow(
                        icon = Icons.Default.CalendarMonth,
                        title = stringResource(R.string.preferences_first_day_of_week_title),
                        summary = summary,
                        onClick = { showFirstDayOfWeekPicker = true },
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

    if (showTimePicker) {
        AutoBackupTimePickerDialog(
            currentTime = autoBackup.time,
            onTimeSelected = { picked ->
                showTimePicker = false
                onAutoBackupTimeSelected(picked)
            },
            onDismiss = { showTimePicker = false },
        )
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

    if (showRateSourcePicker) {
        ExchangeRateSourcePickerBottomSheet(
            selectedSource = uiState.exchangeRateSource,
            onSelect = { source ->
                showRateSourcePicker = false
                onExchangeRateSourceSelected(source)
            },
            onDismiss = { showRateSourcePicker = false },
        )
    }

    if (showFirstDayOfWeekPicker) {
        FirstDayOfWeekPickerBottomSheet(
            selectedFirstDay = uiState.firstDayOfWeek,
            locale = locale,
            onSelect = { selected ->
                showFirstDayOfWeekPicker = false
                onFirstDayOfWeekSelected(selected)
            },
            onDismiss = { showFirstDayOfWeekPicker = false },
        )
    }
}

@Composable
private fun formatAutoBackupStatusSummary(
    settings: AutoBackupSettings,
    dateTimeFormatter: DateTimeFormatter,
): String {
    val lastTimestamp = settings.lastRunTimestampMillis
    val lastOutcome = settings.lastRunOutcome
    if (!settings.enabled || lastTimestamp == null || lastOutcome == null) {
        return stringResource(R.string.preferences_auto_backup_enabled_summary)
    }
    val formatted = remember(lastTimestamp, dateTimeFormatter) {
        dateTimeFormatter.format(
            JavaInstant.ofEpochMilli(lastTimestamp).atZone(ZoneId.systemDefault()),
        )
    }
    return when (lastOutcome) {
        AutoBackupRunOutcome.SAVED -> stringResource(
            R.string.preferences_auto_backup_last_saved,
            formatted,
        )
        AutoBackupRunOutcome.SKIPPED_UNCHANGED -> stringResource(
            R.string.preferences_auto_backup_last_unchanged,
            formatted,
        )
        AutoBackupRunOutcome.FAILED -> stringResource(
            R.string.preferences_auto_backup_last_failed,
            formatted,
        )
    }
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
    enabled: Boolean = true,
    summaryColor: Color = Color.Unspecified,
) {
    ListItem(
        onClick = onClick,
        enabled = enabled,
        verticalAlignment = Alignment.CenterVertically,
        leadingContent = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) MaterialTheme.colorScheme.primary else LocalContentColor.current,
            )
        },
        supportingContent = {
            Text(
                text = summary,
                color = summaryColor,
            )
        },
        trailingContent = {
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else LocalContentColor.current,
            )
        },
    ) {
        Text(text = title)
    }
}

@Composable
private fun PreferenceSwitchRow(
    icon: ImageVector,
    title: String,
    summary: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    ListItem(
        onClick = { onCheckedChange(!checked) },
        enabled = enabled,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.semantics {
            role = Role.Switch
            toggleableState = ToggleableState(checked)
        },
        leadingContent = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) MaterialTheme.colorScheme.primary else LocalContentColor.current,
            )
        },
        supportingContent = {
            Text(text = summary)
        },
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
            )
        },
    ) {
        Text(text = title)
    }
}

@Composable
private fun AutoBackupTimePickerDialog(
    currentTime: AutoBackupTime,
    onTimeSelected: (AutoBackupTime) -> Unit,
    onDismiss: () -> Unit,
) {
    val timePickerState = rememberTimePickerState(
        initialHour = currentTime.hour,
        initialMinute = currentTime.minute,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.preferences_auto_backup_time_picker_title)) },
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
                    onTimeSelected(
                        AutoBackupTime(
                            hour = timePickerState.hour,
                            minute = timePickerState.minute,
                        ),
                    )
                },
            ) {
                Text(stringResource(R.string.action_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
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

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup(),
            ) {
                providers.forEachIndexed { index, provider ->
                    val isSelected = provider == selectedProvider
                    ListItem(
                        onClick = { onSelect(provider) },
                        modifier = Modifier.semantics {
                            role = Role.RadioButton
                            selected = isSelected
                        },
                        leadingContent = {
                            RadioButton(
                                selected = isSelected,
                                onClick = null,
                            )
                        },
                        supportingContent = {
                            Text(text = stringResource(provider.descriptionRes()))
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    ) {
                        Text(
                            text = stringResource(provider.displayNameRes()),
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
}

@Composable
private fun ExchangeRateSourcePickerBottomSheet(
    selectedSource: ExchangeRateSource,
    onSelect: (ExchangeRateSource) -> Unit,
    onDismiss: () -> Unit,
) {
    val sources = ExchangeRateSource.entries
    ExpandedModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
        ) {
            Text(
                text = stringResource(R.string.preferences_exchange_rate_source_picker_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            )

            HorizontalDivider(
                thickness = Dp.Hairline,
                color = MaterialTheme.colorScheme.outlineVariant,
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup(),
            ) {
                sources.forEachIndexed { index, source ->
                    val isSelected = source == selectedSource
                    ListItem(
                        onClick = { onSelect(source) },
                        modifier = Modifier.semantics {
                            role = Role.RadioButton
                            selected = isSelected
                        },
                        leadingContent = {
                            RadioButton(
                                selected = isSelected,
                                onClick = null,
                            )
                        },
                        supportingContent = {
                            Text(text = stringResource(source.descriptionRes()))
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    ) {
                        Text(
                            text = stringResource(source.displayNameRes()),
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                    if (index < sources.lastIndex) {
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

@Composable
private fun FirstDayOfWeekPickerBottomSheet(
    selectedFirstDay: FirstDayOfWeek,
    locale: Locale,
    onSelect: (FirstDayOfWeek) -> Unit,
    onDismiss: () -> Unit,
) {
    val options = FirstDayOfWeek.entries
    val systemDefaultWeekday = remember(locale) { formatSystemDefaultWeekday(locale) }

    ExpandedModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
        ) {
            Text(
                text = stringResource(R.string.preferences_first_day_of_week_picker_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            )

            HorizontalDivider(
                thickness = Dp.Hairline,
                color = MaterialTheme.colorScheme.outlineVariant,
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup(),
            ) {
                options.forEachIndexed { index, option ->
                    val isSelected = option == selectedFirstDay
                    val supportingText = if (option == FirstDayOfWeek.SYSTEM_DEFAULT) {
                        stringResource(
                            R.string.preferences_first_day_of_week_system_default_description,
                            systemDefaultWeekday,
                        )
                    } else {
                        null
                    }
                    ListItem(
                        onClick = { onSelect(option) },
                        modifier = Modifier.semantics {
                            role = Role.RadioButton
                            selected = isSelected
                        },
                        leadingContent = {
                            RadioButton(
                                selected = isSelected,
                                onClick = null,
                            )
                        },
                        supportingContent = supportingText?.let { text ->
                            { Text(text = text) }
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    ) {
                        Text(
                            text = stringResource(option.displayNameRes()),
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                    if (index < options.lastIndex) {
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

@Preview(showBackground = true)
@Composable
private fun PreferencesScreenPreview() {
    FintozziTheme {
        Surface {
            PreferencesScreenContent(
                uiState = PreferencesUiState(
                    autoBackup = AutoBackupSettings(
                        folderUri = "content://com.android.externalstorage.documents/tree/primary%3ABackups",
                        folderDisplayName = "Backups",
                        enabled = true,
                        time = AutoBackupTime(6, 0),
                    ),
                    exchangeRateProvider = ExchangeRateProvider.FREE_CURRENCY,
                    exchangeRateSource = ExchangeRateSource.HISTORICAL_TRANSACTIONS,
                    firstDayOfWeek = FirstDayOfWeek.SYSTEM_DEFAULT,
                ),
                snackbarHostState = remember { SnackbarHostState() },
                onNavigateBack = {},
                onPickBackupFolder = {},
                onAutoBackupReminderToggled = {},
                onAutoBackupEnabledToggled = {},
                onAutoBackupTimeSelected = {},
                onAutoBackupWarningToggled = {},
                onExchangeRateProviderSelected = {},
                onExchangeRateSourceSelected = {},
                onFirstDayOfWeekSelected = {},
            )
        }
    }
}
