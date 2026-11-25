package dev.jmakovicka.fintozzi.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp

/**
 * Non-dismissible modal dialog showing an indeterminate progress spinner alongside [message]
 * for long-running foreground operations (e.g., database backup/restore, CSV import/export).
 */
@Composable
fun BlockingProgressDialog(
    message: String,
) {
    AlertDialog(
        onDismissRequest = {},
        confirmButton = {},
        text = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                CircularProgressIndicator()
                Text(text = message)
            }
        },
    )
}
