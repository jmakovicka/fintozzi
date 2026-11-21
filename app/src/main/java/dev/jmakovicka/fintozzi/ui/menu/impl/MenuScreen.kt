package dev.jmakovicka.fintozzi.ui.menu.impl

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
import androidx.compose.ui.tooling.preview.Preview
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme

private enum class MenuItem(
    val title: String,
    val description: String,
    val icon: ImageVector
) {
    PREFERENCES("Preferences", "Application settings", Icons.Default.Settings),
    ENTITIES("Entities", "Accounts, categories, payees, etc.", Icons.Default.Category),
    BACKUP("Backup database", "Save database to external storage", Icons.Default.Backup),
    RESTORE("Restore database", "Restore database from external storage", Icons.Default.Restore),
    IMPORT_EXPORT("Import/Export", "Import or export data in various formats", Icons.Default.ImportExport),
    MASS_OPERATIONS("Mass operations", "Perform operations on multiple transactions", Icons.Default.DoneAll),
    SCHEDULED("Scheduled", "Manage scheduled transactions", Icons.Default.Schedule),
    PLANNER("Planner", "Plan your future finances", Icons.Default.DateRange),
    ABOUT("About", "Application version and license", Icons.Default.Info),
}

@Composable
internal fun MenuScreen(modifier: Modifier = Modifier) {
    LazyColumn(modifier = modifier.fillMaxSize()) {
        items(MenuItem.entries) { item ->
            ListItem(
                headlineContent = { Text(item.title) },
                supportingContent = { Text(item.description) },
                leadingContent = {
                    Icon(
                        item.icon,
                        contentDescription = item.title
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