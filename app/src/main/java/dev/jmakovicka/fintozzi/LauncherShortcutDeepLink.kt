package dev.jmakovicka.fintozzi

import android.content.Intent
import androidx.navigation3.runtime.NavKey
import dev.jmakovicka.fintozzi.ui.blotter.api.TransactionEditNavKey
import dev.jmakovicka.fintozzi.ui.blotter.api.TransactionEditorMode

/**
 * Intent contract for static home-screen launcher shortcuts declared in `res/xml/shortcuts.xml`.
 */
object LauncherShortcutDeepLink {

    const val ACTION_NEW_TRANSACTION = "dev.jmakovicka.fintozzi.action.NEW_TRANSACTION"
    const val ACTION_NEW_TRANSFER = "dev.jmakovicka.fintozzi.action.NEW_TRANSFER"

    fun resolveNavKey(intent: Intent?): NavKey? = resolveAction(intent?.action)

    internal fun resolveAction(action: String?): NavKey? = when (action) {
        ACTION_NEW_TRANSACTION -> TransactionEditNavKey(
            initialMode = TransactionEditorMode.TRANSACTION,
        )
        ACTION_NEW_TRANSFER -> TransactionEditNavKey(
            initialMode = TransactionEditorMode.TRANSFER,
        )
        else -> null
    }
}
