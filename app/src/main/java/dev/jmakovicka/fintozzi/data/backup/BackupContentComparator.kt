package dev.jmakovicka.fintozzi.data.backup

import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.util.Locale

data class BackupFolderEntry(
    val uriString: String,
    val name: String,
    val lastModifiedMillis: Long,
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
     * Returns `true` iff [expectedBackupBytes] and [existingBackupStream] (each either
     * GZIP-compressed or plain UTF-8 text) decompress to the exact same byte sequence.
     */
    @Throws(IOException::class)
    fun isIdenticalContent(
        expectedBackupBytes: ByteArray,
        existingBackupStream: InputStream,
    ): Boolean = isIdenticalContent(
        expectedBackupStream = ByteArrayInputStream(expectedBackupBytes),
        existingBackupStream = existingBackupStream,
    )

    /**
     * Returns `true` iff [expectedBackupStream] and [existingBackupStream] (each either
     * GZIP-compressed or plain UTF-8 text) decompress to the exact same byte sequence.
     */
    @Throws(IOException::class)
    fun isIdenticalContent(
        expectedBackupStream: InputStream,
        existingBackupStream: InputStream,
    ): Boolean {
        BackupStreamCodec.decompressIfGzip(expectedBackupStream).use { expected ->
            BackupStreamCodec.decompressIfGzip(existingBackupStream).use { existing ->
                val expectedBuf = ByteArray(BUFFER_SIZE)
                val existingBuf = ByteArray(BUFFER_SIZE)
                var expectedPos = 0
                var expectedLen = 0
                var existingPos = 0
                var existingLen = 0

                while (true) {
                    if (expectedPos == expectedLen) {
                        expectedLen = expected.read(expectedBuf)
                        expectedPos = 0
                    }
                    if (existingPos == existingLen) {
                        existingLen = existing.read(existingBuf)
                        existingPos = 0
                    }

                    if (expectedLen == -1 && existingLen == -1) {
                        return true
                    }
                    if (expectedLen == -1 || existingLen == -1) {
                        return false
                    }

                    val compareLen = minOf(expectedLen - expectedPos, existingLen - existingPos)
                    for (i in 0 until compareLen) {
                        if (expectedBuf[expectedPos + i] != existingBuf[existingPos + i]) {
                            return false
                        }
                    }
                    expectedPos += compareLen
                    existingPos += compareLen
                }
            }
        }
    }
}
