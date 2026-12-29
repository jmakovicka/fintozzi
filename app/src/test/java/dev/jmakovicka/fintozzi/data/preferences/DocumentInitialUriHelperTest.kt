package dev.jmakovicka.fintozzi.data.preferences

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class DocumentInitialUriHelperTest {

    @Test
    fun `deriveExternalStorageParentDocumentId extracts parent folder for nested files`() {
        assertEquals(
            "primary:Download",
            DocumentInitialUriHelper.deriveExternalStorageParentDocumentId("primary:Download/export.csv"),
        )
        assertEquals(
            "primary:Backups/2026",
            DocumentInitialUriHelper.deriveExternalStorageParentDocumentId("primary:Backups/2026/fintozzi.backup"),
        )
        assertEquals(
            "1234-5678:Finance/CSV",
            DocumentInitialUriHelper.deriveExternalStorageParentDocumentId("1234-5678:Finance/CSV/bank.csv"),
        )
        assertEquals(
            "home:Imports",
            DocumentInitialUriHelper.deriveExternalStorageParentDocumentId("home:Imports/statement.csv"),
        )
    }

    @Test
    fun `deriveExternalStorageParentDocumentId resolves root-level files and root ids to storage root`() {
        assertEquals(
            "primary:",
            DocumentInitialUriHelper.deriveExternalStorageParentDocumentId("primary:export.csv"),
        )
        assertEquals(
            "primary:",
            DocumentInitialUriHelper.deriveExternalStorageParentDocumentId("primary:"),
        )
        assertEquals(
            "home:",
            DocumentInitialUriHelper.deriveExternalStorageParentDocumentId("home:fintozzi.backup"),
        )
        assertEquals(
            "primary:",
            DocumentInitialUriHelper.deriveExternalStorageParentDocumentId("primary:/leading.csv"),
        )
    }

    @Test
    fun `deriveExternalStorageParentDocumentId handles trailing slashes`() {
        assertEquals(
            "primary:Backups",
            DocumentInitialUriHelper.deriveExternalStorageParentDocumentId("primary:Backups/sub/"),
        )
    }

    @Test
    fun `deriveExternalStorageParentDocumentId returns null for malformed ids`() {
        assertNull(DocumentInitialUriHelper.deriveExternalStorageParentDocumentId(""))
        assertNull(DocumentInitialUriHelper.deriveExternalStorageParentDocumentId("no-colon-id"))
        assertNull(DocumentInitialUriHelper.deriveExternalStorageParentDocumentId(":missing-root/file.csv"))
    }

    @Test
    fun `FilePickerLocation storage keys are unique and non-blank`() {
        val keys = FilePickerLocation.entries.map { it.storageKey }
        assertEquals(FilePickerLocation.entries.size, keys.toSet().size)
        keys.forEach { key ->
            assertEquals(false, key.isBlank())
        }
    }
}
