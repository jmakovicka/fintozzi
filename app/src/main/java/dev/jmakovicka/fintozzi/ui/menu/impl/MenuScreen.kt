package dev.jmakovicka.fintozzi.ui.menu.impl

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.ImportExport
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme

private enum class MenuItem(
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
internal fun MenuScreen(modifier: Modifier = Modifier) {
    LazyColumn(modifier = modifier.fillMaxSize()) {
        items(MenuItem.entries) { item ->
            ListItem(
                headlineContent = { Text(stringResource(item.titleRes)) },
                supportingContent = { Text(stringResource(item.descriptionRes)) },
                leadingContent = {
                    Icon(
                        item.icon,
                        contentDescription = null,
                    )
                },
                modifier = Modifier.clickable { /* TODO: Handle click */ }
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun MenuScreenPreview() {
    FintozziTheme {
        Surface {
            MenuScreen()
        }
    }
}