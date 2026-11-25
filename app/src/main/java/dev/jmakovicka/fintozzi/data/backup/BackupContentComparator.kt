package dev.jmakovicka.fintozzi.data.backup

import java.io.IOException
import java.io.InputStream
import java.util.Locale

data class BackupFolderEntry(
    val uriString: String,
    val name: String,
    val lastModifiedMillis: Long,
    val sizeBytes: Long = 0L,
)

object AutoBackupFileSelector {

    fun isBackupFileName(name: String?): Boolean {
        if (name.isNullOrBlank()) return false
        return name.endsWith(".backup", ignoreCase = true) ||
            name.endsWith(".backup.gz", ignoreCase = true)
    }

    /**
     * Selects the most recent existing backup file in a folder, or `null` if none match.
     *
     * Ordering prefers the newest [BackupFolderEntry.lastModifiedMillis], then the highest
     * lexicographical [BackupFolderEntry.name] (matching `yyyyMMdd_HHmmss_SSS.backup`), then
     * [recordedLastBackupUri] on exact ties.
     */
    fun selectLatestBackup(
        entries: List<BackupFolderEntry>,
        recordedLastBackupUri: String? = null,
    ): BackupFolderEntry? {
        return entries
            .asSequence()
            .filter { isBackupFileName(it.name) }
            .maxWithOrNull(
                compareBy<BackupFolderEntry> { it.lastModifiedMillis }
                    .thenBy { it.name.lowercase(Locale.ROOT) }
                    .thenBy { if (it.uriString == recordedLastBackupUri) 1 else 0 },
            )
    }
}

object BackupContentComparator {

    private const val BUFFER_SIZE = 8192

    /**
     * Returns `true` iff [existingBackupStream] (either GZIP-compressed or plain UTF-8 text)
     * decompresses to the exact byte sequence in [expectedUncompressedBytes].
     */
    @Throws(IOException::class)
    fun isIdenticalContent(
        expectedUncompressedBytes: ByteArray,
        existingBackupStream: InputStream,
    ): Boolean {
        BackupStreamCodec.decompressIfGzip(existingBackupStream).use { decompressed ->
            val buffer = ByteArray(BUFFER_SIZE)
            var offset = 0

            while (true) {
                val bytesRead = decompressed.read(buffer)
                if (bytesRead == -1) break
                if (offset + bytesRead > expectedUncompressedBytes.size) {
                    return false
                }
                for (i in 0 until bytesRead) {
                    if (buffer[i] != expectedUncompressedBytes[offset + i]) {
                        return false
                    }
                }
                offset += bytesRead
            }

            return offset == expectedUncompressedBytes.size
        }
    }
}
