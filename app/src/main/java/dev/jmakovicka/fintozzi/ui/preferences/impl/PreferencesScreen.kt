package dev.jmakovicka.fintozzi.ui.preferences.impl

import android.content.Intent
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.notification.FintozziNotificationListenerService
import dev.jmakovicka.fintozzi.data.preferences.AutoBackupRunOutcome
import dev.jmakovicka.fintozzi.data.preferences.AutoBackupSettings
import dev.jmakovicka.fintozzi.data.preferences.AutoBackupTime
import dev.jmakovicka.fintozzi.data.preferences.ExchangeRateProvider
import dev.jmakovicka.fintozzi.data.preferences.ExchangeRateSource
import dev.jmakovicka.fintozzi.data.preferences.FirstDayOfWeek
import dev.jmakovicka.fintozzi.data.preferences.FiscalYearStart
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.ui.common.ExpandedModalBottomSheet
import dev.jmakovicka.fintozzi.ui.common.SectionHeader
import dev.jmakovicka.fintozzi.ui.common.displayNameRes
import dev.jmakovicka.fintozzi.ui.common.statusLabelRes
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import kotlinx.datetime.isoDayNumber
import java.time.DayOfWeek as JavaDayOfWeek
import java.time.Instant as JavaInstant
import java.time.LocalDate as JavaLocalDate
import java.time.LocalTime as JavaLocalTime
import java.time.Month as JavaMonth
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

private fun formatFiscalYearStart(
    fiscalYearStart: FiscalYearStart,
    locale: Locale,
): String {
    val pattern = runCatching {
        DateFormat.getBestDateTimePattern(locale, "MMMMd")
    }.getOrDefault("MMMM d")
    val formatter = DateTimeFormatter.ofPattern(pattern, locale)
    return formatter.format(JavaLocalDate.of(2024, fiscalYearStart.month, fiscalYearStart.day))
}

@Composable
internal fun PreferencesScreen(
    onNavigateBack: () -> Unit,
    onOpenNotificationTemplates: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PreferencesViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val context = LocalContext.current
    var pendingEnableAfterFolderPick by remember { mutableStateOf(false) }
    var isNotificationAccessGranted by remember {
        mutableStateOf(FintozziNotificationListenerService.isAccessGranted(context))
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val granted = FintozziNotificationListenerService.isAccessGranted(context)
        isNotificationAccessGranted = granted
        if (granted) {
            FintozziNotificationListenerService.requestRebindIfGranted(context)
        }
    }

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
        isNotificationAccessGranted = isNotificationAccessGranted,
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
        onFiscalYearStartSelected = viewModel::onFiscalYearStartSelected,
        onOpenNotificationSettings = {
            try {
                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            } catch (_: Exception) {
            }
        },
        onOpenNotificationTemplates = onOpenNotificationTemplates,
        onNotificationDefaultStatusSelected = viewModel::onNotificationDefaultStatusSelected,
        onNotificationSaveBodyToNoteToggled = viewModel::onNotificationSaveBodyToNoteToggled,
        onNotificationSpecializationEnabledToggled = viewModel::onNotificationSpecializationEnabledToggled,
        onNotificationSpecializationDefaultStatusSelected =
            viewModel::onNotificationSpecializationDefaultStatusSelected,
        modifier = modifier,
    )
}

@Composable
internal fun PreferencesScreenContent(
    uiState: PreferencesUiState,
    isNotificationAccessGranted: Boolean,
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
    onFiscalYearStartSelected: (FiscalYearStart) -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenNotificationTemplates: () -> Unit,
    onNotificationDefaultStatusSelected: (TransactionStatus) -> Unit,
    onNotificationSaveBodyToNoteToggled: (Boolean) -> Unit,
    onNotificationSpecializationEnabledToggled: (String, Boolean) -> Unit,
    onNotificationSpecializationDefaultStatusSelected: (String, TransactionStatus) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showProviderPicker by remember { mutableStateOf(false) }
    var showRateSourcePicker by remember { mutableStateOf(false) }
    var showFirstDayOfWeekPicker by remember { mutableStateOf(false) }
    var showFiscalYearStartPicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var showNotificationStatusPicker by remember { mutableStateOf(false) }
    var activeSpecializationStatusPicker by remember {
        mutableStateOf<NotificationSpecializationUiItem?>(null)
    }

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
                    PreferenceItemDivider()
                }

                item(key = "fiscal_year_start") {
                    val formattedStart = remember(uiState.fiscalYearStart, locale) {
                        formatFiscalYearStart(uiState.fiscalYearStart, locale)
                    }
                    PreferenceActionRow(
                        icon = Icons.Default.Event,
                        title = stringResource(R.string.preferences_fiscal_year_start_title),
                        summary = formattedStart,
                        onClick = { showFiscalYearStartPicker = true },
                    )
                }

                item(key = "section_divider_notification_templates") {
                    HorizontalDivider(
                        modifier = Modifier.padding(top = 8.dp),
                        thickness = Dp.Hairline,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                }

                // Notification Templates section
                item(key = "section_notification_templates") {
                    SectionHeader(
                        title = stringResource(R.string.preferences_section_notification_templates),
                    )
                }

                item(key = "notification_access") {
                    PreferenceActionRow(
                        icon = if (isNotificationAccessGranted) {
                            Icons.Default.NotificationsActive
                        } else {
                            Icons.Default.NotificationsOff
                        },
                        title = stringResource(R.string.preferences_notification_access_title),
                        summary = stringResource(
                            if (isNotificationAccessGranted) {
                                R.string.preferences_notification_access_granted
                            } else {
                                R.string.preferences_notification_access_denied
                            },
                        ),
                        summaryColor = if (isNotificationAccessGranted) {
                            Color.Unspecified
                        } else {
                            MaterialTheme.colorScheme.error
                        },
                        onClick = onOpenNotificationSettings,
                    )
                    PreferenceItemDivider()
                }

                item(key = "notification_manage_templates") {
                    PreferenceActionRow(
                        icon = Icons.Default.Tune,
                        title = stringResource(R.string.preferences_notification_manage_templates_title),
                        summary = stringResource(R.string.preferences_notification_manage_templates_summary),
                        onClick = onOpenNotificationTemplates,
                    )
                    PreferenceItemDivider()
                }

                item(key = "notification_default_status") {
                    PreferenceActionRow(
                        icon = Icons.Default.Flag,
                        title = stringResource(R.string.preferences_notification_default_status_title),
                        summary = stringResource(uiState.notificationTemplates.defaultStatus.statusLabelRes()),
                        onClick = { showNotificationStatusPicker = true },
                    )
                    PreferenceItemDivider()
                }

                item(key = "notification_save_body") {
                    PreferenceSwitchRow(
                        icon = Icons.AutoMirrored.Filled.Notes,
                        title = stringResource(R.string.preferences_notification_save_body_title),
                        summary = stringResource(R.string.preferences_notification_save_body_summary),
                        checked = uiState.notificationTemplates.saveBodyToNote,
                        onCheckedChange = onNotificationSaveBodyToNoteToggled,
                    )
                }

                if (uiState.notificationSpecializations.isNotEmpty()) {
                    item(key = "section_divider_notification_specializations") {
                        HorizontalDivider(
                            modifier = Modifier.padding(top = 8.dp),
                            thickness = Dp.Hairline,
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }

                    item(key = "section_notification_specializations") {
                        SectionHeader(
                            title = stringResource(R.string.preferences_section_notification_specializations),
                        )
                    }

                    uiState.notificationSpecializations.forEachIndexed { index, spec ->
                        item(key = "notification_spec_enabled_${spec.id}") {
                            PreferenceSwitchRow(
                                icon = Icons.Default.AutoAwesome,
                                title = stringResource(spec.titleRes),
                                summary = stringResource(spec.summaryRes),
                                checked = spec.enabled,
                                onCheckedChange = { enabled ->
                                    onNotificationSpecializationEnabledToggled(spec.id, enabled)
                                },
                            )
                            PreferenceItemDivider()
                        }

                        item(key = "notification_spec_status_${spec.id}") {
                            val specTitle = stringResource(spec.titleRes)
                            PreferenceActionRow(
                                icon = Icons.Default.Flag,
                                title = stringResource(
                                    R.string.preferences_notification_specialization_status_title,
                                    specTitle,
                                ),
                                summary = stringResource(spec.defaultStatus.statusLabelRes()),
                                enabled = spec.enabled,
                                onClick = { activeSpecializationStatusPicker = spec },
                            )
                            if (index < uiState.notificationSpecializations.lastIndex) {
                                PreferenceItemDivider()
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
        SingleChoicePreferencePickerBottomSheet(
            titleRes = R.string.preferences_exchange_rate_provider_picker_title,
            options = ExchangeRateProvider.entries,
            selectedOption = uiState.exchangeRateProvider,
            optionLabel = { stringResource(it.displayNameRes()) },
            optionSupportingText = { stringResource(it.descriptionRes()) },
            onSelect = { provider ->
                showProviderPicker = false
                onExchangeRateProviderSelected(provider)
            },
            onDismiss = { showProviderPicker = false },
        )
    }

    if (showRateSourcePicker) {
        SingleChoicePreferencePickerBottomSheet(
            titleRes = R.string.preferences_exchange_rate_source_picker_title,
            options = ExchangeRateSource.entries,
            selectedOption = uiState.exchangeRateSource,
            optionLabel = { stringResource(it.displayNameRes()) },
            optionSupportingText = { stringResource(it.descriptionRes()) },
            onSelect = { source ->
                showRateSourcePicker = false
                onExchangeRateSourceSelected(source)
            },
            onDismiss = { showRateSourcePicker = false },
        )
    }

    if (showFirstDayOfWeekPicker) {
        val systemDefaultWeekday = remember(locale) { formatSystemDefaultWeekday(locale) }
        SingleChoicePreferencePickerBottomSheet(
            titleRes = R.string.preferences_first_day_of_week_picker_title,
            options = FirstDayOfWeek.entries,
            selectedOption = uiState.firstDayOfWeek,
            optionLabel = { stringResource(it.displayNameRes()) },
            optionSupportingText = { option ->
                if (option == FirstDayOfWeek.SYSTEM_DEFAULT) {
                    stringResource(
                        R.string.preferences_first_day_of_week_system_default_description,
                        systemDefaultWeekday,
                    )
                } else {
                    null
                }
            },
            onSelect = { selected ->
                showFirstDayOfWeekPicker = false
                onFirstDayOfWeekSelected(selected)
            },
            onDismiss = { showFirstDayOfWeekPicker = false },
        )
    }

    if (showFiscalYearStartPicker) {
        FiscalYearStartPickerBottomSheet(
            currentStart = uiState.fiscalYearStart,
            locale = locale,
            onConfirm = { selected ->
                showFiscalYearStartPicker = false
                onFiscalYearStartSelected(selected)
            },
            onDismiss = { showFiscalYearStartPicker = false },
        )
    }

    if (showNotificationStatusPicker) {
        SingleChoicePreferencePickerBottomSheet(
            titleRes = R.string.preferences_notification_default_status_picker_title,
            options = TransactionStatus.entries,
            selectedOption = uiState.notificationTemplates.defaultStatus,
            optionLabel = { stringResource(it.statusLabelRes()) },
            onSelect = { status ->
                showNotificationStatusPicker = false
                onNotificationDefaultStatusSelected(status)
            },
            onDismiss = { showNotificationStatusPicker = false },
        )
    }

    activeSpecializationStatusPicker?.let { spec ->
        val pickerTitle = stringResource(
            R.string.preferences_notification_specialization_status_picker_title,
            stringResource(spec.titleRes),
        )
        SingleChoicePreferencePickerBottomSheet(
            title = pickerTitle,
            options = TransactionStatus.entries,
            selectedOption = spec.defaultStatus,
            optionLabel = { stringResource(it.statusLabelRes()) },
            onSelect = { status ->
                activeSpecializationStatusPicker = null
                onNotificationSpecializationDefaultStatusSelected(spec.id, status)
            },
            onDismiss = { activeSpecializationStatusPicker = null },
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
private fun <T> SingleChoicePreferencePickerBottomSheet(
    @StringRes titleRes: Int,
    options: List<T>,
    selectedOption: T,
    optionLabel: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
    optionSupportingText: (@Composable (T) -> String?)? = null,
) {
    SingleChoicePreferencePickerBottomSheet(
        title = stringResource(titleRes),
        options = options,
        selectedOption = selectedOption,
        optionLabel = optionLabel,
        onSelect = onSelect,
        onDismiss = onDismiss,
        optionSupportingText = optionSupportingText,
    )
}

@Composable
private fun <T> SingleChoicePreferencePickerBottomSheet(
    title: String,
    options: List<T>,
    selectedOption: T,
    optionLabel: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
    optionSupportingText: (@Composable (T) -> String?)? = null,
) {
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
                    val isSelected = option == selectedOption
                    val supportingText = optionSupportingText?.invoke(option)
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
                            text = optionLabel(option),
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

@Composable
private fun FiscalYearStartPickerBottomSheet(
    currentStart: FiscalYearStart,
    locale: Locale,
    onConfirm: (FiscalYearStart) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedMonth by remember(currentStart) { mutableIntStateOf(currentStart.month) }
    var selectedDay by remember(currentStart) { mutableIntStateOf(currentStart.day) }

    val maxDays = remember(selectedMonth) { FiscalYearStart.maxDayForMonth(selectedMonth) }
    val clampedDay = selectedDay.coerceAtMost(maxDays)
    val previewLabel = remember(selectedMonth, clampedDay, locale) {
        formatFiscalYearStart(FiscalYearStart(month = selectedMonth, day = clampedDay), locale)
    }
    val monthLabels = remember(locale) {
        (1..12).map { monthNumber ->
            monthNumber to JavaMonth.of(monthNumber).getDisplayName(TextStyle.SHORT, locale)
        }
    }

    ExpandedModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.preferences_fiscal_year_start_picker_title),
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    text = previewLabel,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            HorizontalDivider(
                thickness = Dp.Hairline,
                color = MaterialTheme.colorScheme.outlineVariant,
            )

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.preferences_fiscal_year_start_month_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectableGroup(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    monthLabels.chunked(4).forEach { rowMonths ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            rowMonths.forEach { (monthNumber, label) ->
                                val isSelected = monthNumber == selectedMonth
                                Surface(
                                    onClick = {
                                        selectedMonth = monthNumber
                                        selectedDay = selectedDay.coerceAtMost(
                                            FiscalYearStart.maxDayForMonth(monthNumber),
                                        )
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    },
                                    border = BorderStroke(
                                        width = if (isSelected) 1.dp else Dp.Hairline,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.outlineVariant
                                        },
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .semantics {
                                            role = Role.RadioButton
                                            selected = isSelected
                                        },
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .padding(vertical = 10.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (isSelected) {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = stringResource(R.string.preferences_fiscal_year_start_day_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                val dayRows = (1..maxDays).chunked(7)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectableGroup(),
                ) {
                    dayRows.forEach { rowDays ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            rowDays.forEach { dayNumber ->
                                val isSelected = dayNumber == clampedDay
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .clip(CircleShape)
                                        .selectable(
                                            selected = isSelected,
                                            role = Role.RadioButton,
                                            onClick = { selectedDay = dayNumber },
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            Color.Transparent
                                        },
                                        modifier = Modifier.size(38.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = dayNumber.toString(),
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                                color = if (isSelected) {
                                                    MaterialTheme.colorScheme.onPrimary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurface
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                            repeat(7 - rowDays.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            HorizontalDivider(
                thickness = Dp.Hairline,
                color = MaterialTheme.colorScheme.outlineVariant,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
                Button(
                    onClick = {
                        onConfirm(FiscalYearStart(month = selectedMonth, day = clampedDay))
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.action_ok))
                }
            }
        }
    }
}

@Preview(showBackground = true, heightDp = 960)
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
                    fiscalYearStart = FiscalYearStart.DEFAULT,
                    notificationSpecializations = listOf(
                        NotificationSpecializationUiItem(
                            id = "google_wallet",
                            titleRes = R.string.notification_specialization_google_wallet_title,
                            summaryRes = R.string.notification_specialization_google_wallet_summary,
                            enabled = true,
                            defaultStatus = TransactionStatus.PENDING,
                        ),
                    ),
                ),
                isNotificationAccessGranted = false,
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
                onFiscalYearStartSelected = {},
                onOpenNotificationSettings = {},
                onOpenNotificationTemplates = {},
                onNotificationDefaultStatusSelected = {},
                onNotificationSaveBodyToNoteToggled = {},
                onNotificationSpecializationEnabledToggled = { _, _ -> },
                onNotificationSpecializationDefaultStatusSelected = { _, _ -> },
            )
        }
    }
}
