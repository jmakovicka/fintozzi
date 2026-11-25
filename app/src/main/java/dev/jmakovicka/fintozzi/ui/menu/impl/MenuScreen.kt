package dev.jmakovicka.fintozzi.ui.menu.impl

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.ui.common.NavigationMenuRow
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme

internal enum class MenuItem(
    @StringRes val titleRes: Int,
    @StringRes val descriptionRes: Int,
    val icon: ImageVector,
) {
    PREFERENCES(
        R.string.menu_preferences_title,
        R.string.menu_preferences_description,
        Icons.Default.Settings,
    ),
    ENTITIES(
        R.string.menu_entities_title,
        R.string.menu_entities_description,
        Icons.Default.Category,
    ),
    BACKUP(
        R.string.menu_backup_title,
        R.string.menu_backup_description,
        Icons.Default.Backup,
    ),
    RESTORE(
        R.string.menu_restore_title,
        R.string.menu_restore_description,
        Icons.Default.Restore,
    ),
    CSV_EXPORT(
        R.string.menu_csv_export_title,
        R.string.menu_csv_export_description,
        Icons.Default.FileUpload,
    ),
    CSV_IMPORT(
        R.string.menu_csv_import_title,
        R.string.menu_csv_import_description,
        Icons.Default.FileDownload,
    ),
    MASS_OPERATIONS(
        R.string.menu_mass_operations_title,
        R.string.menu_mass_operations_description,
        Icons.Default.DoneAll,
    ),
    SCHEDULED(
        R.string.menu_scheduled_title,
        R.string.menu_scheduled_description,
        Icons.Default.Schedule,
    ),
    PLANNER(
        R.string.menu_planner_title,
        R.string.menu_planner_description,
        Icons.Default.DateRange,
    ),
    ABOUT(
        R.string.menu_about_title,
        R.string.menu_about_description,
        Icons.Default.Info,
    ),
}

private enum class MenuSection(
    @StringRes val titleRes: Int,
    val items: List<MenuItem>,
) {
    SETTINGS(
        titleRes = R.string.menu_section_settings,
        items = listOf(MenuItem.PREFERENCES, MenuItem.ENTITIES),
    ),
    STORAGE(
        titleRes = R.string.menu_section_storage,
        items = listOf(
            MenuItem.BACKUP,
            MenuItem.RESTORE,
            MenuItem.CSV_EXPORT,
            MenuItem.CSV_IMPORT,
        ),
    ),
    TRANSACTIONS(
        titleRes = R.string.menu_section_transactions,
        items = listOf(
            MenuItem.MASS_OPERATIONS,
            MenuItem.SCHEDULED,
            MenuItem.PLANNER,
        ),
    ),
    INFO(
        titleRes = R.string.menu_section_info,
        items = listOf(MenuItem.ABOUT),
    ),
}

@Composable
internal fun MenuScreen(
    onOpenPreferences: () -> Unit,
    onOpenEntities: () -> Unit,
    onOpenCsvExport: () -> Unit,
    onOpenCsvImport: () -> Unit,
    onOpenMassOperations: () -> Unit,
    onOpenScheduled: () -> Unit,
    onOpenPlanner: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MenuViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val restoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.restoreDatabase(uri)
        }
    }

    val backupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/gzip"),
    ) { uri ->
        if (uri != null) {
            viewModel.backupDatabase(uri)
        }
    }

    MenuScreenContent(
        uiState = uiState,
        onMenuItemClick = { item ->
            when (item) {
                MenuItem.PREFERENCES -> onOpenPreferences()
                MenuItem.ENTITIES -> onOpenEntities()
                MenuItem.CSV_EXPORT -> onOpenCsvExport()
                MenuItem.CSV_IMPORT -> onOpenCsvImport()
                MenuItem.MASS_OPERATIONS -> onOpenMassOperations()
                MenuItem.SCHEDULED -> onOpenScheduled()
                MenuItem.PLANNER -> onOpenPlanner()
                MenuItem.RESTORE -> restoreLauncher.launch(arrayOf("*/*"))
                MenuItem.BACKUP -> backupLauncher.launch(MenuViewModel.generateBackupFileName())
                MenuItem.ABOUT -> {
                    // TODO: Handle About screen when implemented
                }
            }
        },
        onDismissResult = viewModel::dismissResult,
        modifier = modifier,
    )
}

@Composable
internal fun MenuScreenContent(
    uiState: MenuUiState,
    onMenuItemClick: (MenuItem) -> Unit,
    onDismissResult: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sections = MenuSection.entries
    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    text = stringResource(R.string.nav_menu),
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

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            sections.forEachIndexed { sectionIndex, section ->
                if (sectionIndex > 0) {
                    item(key = "section_divider_${section.name}") {
                        HorizontalDivider(
                            modifier = Modifier.padding(top = 8.dp),
                            thickness = Dp.Hairline,
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                }
                item(key = "section_${section.name}") {
                    MenuSectionHeader(
                        title = stringResource(section.titleRes),
                    )
                }
                itemsIndexed(
                    items = section.items,
                    key = { _, item -> item.name },
                ) { itemIndex, item ->
                    NavigationMenuRow(
                        title = stringResource(item.titleRes),
                        description = stringResource(item.descriptionRes),
                        icon = item.icon,
                        onClick = { onMenuItemClick(item) },
                        enabled = !uiState.isBusy,
                        showDivider = itemIndex < section.items.lastIndex,
                    )
                }
            }
        }
    }

    if (uiState.isBusy) {
        val messageRes = uiState.busyMessageRes ?: R.string.restore_database_in_progress
        AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    CircularProgressIndicator()
                    Text(stringResource(messageRes))
                }
            },
        )
    }

    when (val result = uiState.result) {
        is MenuOperationResult.RestoreSuccess -> {
            AlertDialog(
                onDismissRequest = onDismissResult,
                title = { Text(stringResource(R.string.restore_success_title)) },
                text = {
                    Text(
                        stringResource(
                            R.string.restore_success_message,
                            result.summary.accountsCount,
                            result.summary.categoriesCount,
                            result.summary.transactionsCount,
                            result.summary.budgetsCount,
                        )
                    )
                },
                confirmButton = {
                    TextButton(onClick = onDismissResult) {
                        Text(stringResource(R.string.action_ok))
                    }
                },
            )
        }
        MenuOperationResult.BackupSuccess -> {
            AlertDialog(
                onDismissRequest = onDismissResult,
                title = { Text(stringResource(R.string.backup_success_title)) },
                text = { Text(stringResource(R.string.backup_success_message)) },
                confirmButton = {
                    TextButton(onClick = onDismissResult) {
                        Text(stringResource(R.string.action_ok))
                    }
                },
            )
        }
        is MenuOperationResult.Error -> {
            val titleRes = if (result.isRestore) {
                R.string.restore_error_title
            } else {
                R.string.backup_error_title
            }
            AlertDialog(
                onDismissRequest = onDismissResult,
                title = { Text(stringResource(titleRes)) },
                text = {
                    Text(result.detail ?: stringResource(R.string.backup_restore_unknown_error))
                },
                confirmButton = {
                    TextButton(onClick = onDismissResult) {
                        Text(stringResource(R.string.action_ok))
                    }
                },
            )
        }
        null -> Unit
    }
}

@Composable
private fun MenuSectionHeader(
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

@Preview(showBackground = true)
@Composable
private fun MenuScreenPreview() {
    FintozziTheme {
        Surface {
            MenuScreenContent(
                uiState = MenuUiState(),
                onMenuItemClick = {},
                onDismissResult = {},
            )
        }
    }
}
