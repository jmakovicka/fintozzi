package dev.jmakovicka.fintozzi.ui.menu.impl

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.ImportExport
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.jmakovicka.fintozzi.R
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
    IMPORT_EXPORT(
        R.string.menu_import_export_title,
        R.string.menu_import_export_description,
        Icons.Default.ImportExport,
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

@Composable
internal fun MenuScreen(
    onOpenPreferences: () -> Unit,
    onOpenEntities: () -> Unit,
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
                MenuItem.RESTORE -> restoreLauncher.launch(arrayOf("*/*"))
                MenuItem.BACKUP -> backupLauncher.launch(MenuViewModel.generateBackupFileName())
                else -> {
                    // TODO: Handle remaining menu items as screens are implemented
                }
            }
        },
        onDismissResult = viewModel::dismissResult,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MenuScreenContent(
    uiState: MenuUiState,
    onMenuItemClick: (MenuItem) -> Unit,
    onDismissResult: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val entries = MenuItem.entries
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

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            itemsIndexed(
                items = entries,
                key = { _, item -> item.name },
            ) { index, item ->
                ListItem(
                    onClick = { onMenuItemClick(item) },
                    enabled = !uiState.isBusy,
                    leadingContent = {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    },
                    supportingContent = {
                        Text(text = stringResource(item.descriptionRes))
                    },
                    trailingContent = {
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                ) {
                    Text(text = stringResource(item.titleRes))
                }
                if (index < entries.lastIndex) {
                    HorizontalDivider(
                        thickness = Dp.Hairline,
                        color = MaterialTheme.colorScheme.outlineVariant,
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
