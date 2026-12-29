package dev.jmakovicka.fintozzi.data.preferences

/**
 * Pure-Kotlin helper for deriving stable initial-directory identifiers for SAF document pickers.
 */
object DocumentInitialUriHelper {
    const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"

    /**
     * Derives the parent directory document ID for a file hosted by [EXTERNAL_STORAGE_AUTHORITY]
     * (whose document IDs use the `<rootId>:<relative/path/to/file>` format).
     *
     * Storing the parent directory instead of the specific file keeps `EXTRA_INITIAL_URI` working
     * even if the user deletes or moves that file before opening the picker again.
     *
     * Returns `null` if [documentId] does not follow the `<rootId>:<path>` structure.
     */
    fun deriveExternalStorageParentDocumentId(documentId: String): String? {
        val colonIndex = documentId.indexOf(':')
        if (colonIndex <= 0) return null
        val rootPrefix = documentId.substring(0, colonIndex + 1)
        val relativePath = documentId.substring(colonIndex + 1).trimEnd('/')
        if (relativePath.isEmpty()) return rootPrefix
        val lastSlash = relativePath.lastIndexOf('/')
        return if (lastSlash <= 0) {
            rootPrefix
        } else {
            rootPrefix + relativePath.substring(0, lastSlash)
        }
    }
}
