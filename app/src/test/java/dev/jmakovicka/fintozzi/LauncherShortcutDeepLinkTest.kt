package dev.jmakovicka.fintozzi

import dev.jmakovicka.fintozzi.ui.blotter.api.TransactionEditNavKey
import dev.jmakovicka.fintozzi.ui.blotter.api.TransactionEditorMode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class LauncherShortcutDeepLinkTest {

    @Test
    fun `resolveAction maps new transaction shortcut to transaction editor`() {
        assertEquals(
            TransactionEditNavKey(initialMode = TransactionEditorMode.TRANSACTION),
            LauncherShortcutDeepLink.resolveAction(LauncherShortcutDeepLink.ACTION_NEW_TRANSACTION),
        )
    }

    @Test
    fun `resolveAction maps new transfer shortcut to transfer editor`() {
        assertEquals(
            TransactionEditNavKey(initialMode = TransactionEditorMode.TRANSFER),
            LauncherShortcutDeepLink.resolveAction(LauncherShortcutDeepLink.ACTION_NEW_TRANSFER),
        )
    }

    @Test
    fun `resolveAction ignores null and unrelated actions`() {
        assertNull(LauncherShortcutDeepLink.resolveAction(null))
        assertNull(LauncherShortcutDeepLink.resolveAction("android.intent.action.MAIN"))
        assertNull(LauncherShortcutDeepLink.resolveAction("dev.jmakovicka.fintozzi.action.UNKNOWN"))
    }
}
