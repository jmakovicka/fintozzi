package dev.jmakovicka.fintozzi.data.repository

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import androidx.room3.withReadTransaction
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.jmakovicka.fintozzi.data.backup.AutoBackupFileSelector
import dev.jmakovicka.fintozzi.data.backup.BackupContentComparator
import dev.jmakovicka.fintozzi.data.backup.BackupFolderEntry
import dev.jmakovicka.fintozzi.data.backup.BackupHeader
import dev.jmakovicka.fintozzi.data.backup.BackupParser
import dev.jmakovicka.fintozzi.data.backup.BackupRestoreSummary
import dev.jmakovicka.fintozzi.data.backup.BackupSerializer
import dev.jmakovicka.fintozzi.data.common.ExportFileNameUtils
import dev.jmakovicka.fintozzi.db.MainDatabase
import dev.jmakovicka.fintozzi.db.dao.BackupDao
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.LocalDateTime
import javax.inject.Inject
import javax.inject.Singleton

class AutoBackupFolderUnavailableException(message: String) : IOException(message)

sealed interface AutoBackupExecutionResult {
    data class Saved(
        val fileName: String,
        val fileUri: String,
    ) : AutoBackupExecutionResult

    data class SkippedUnchanged(
        val existingFileName: String,
        val existingFileUri: String,
    ) : AutoBackupExecutionResult
}

@Singleton
class BackupRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val database: MainDatabase,
    private val backupDao: BackupDao,
) {
    private val parser = BackupParser()
    private val serializer = BackupSerializer()

    suspend fun restoreFromUri(uri: Uri): BackupRestoreSummary = withContext(Dispatchers.IO) {
        val inputStream = context.contentResolver.openInputStream(uri)
            ?: throw IOException("Unable to open selected backup file.")
        inputStream.use { stream ->
            restoreFromStream(stream)
        }
    }

    suspend fun restoreFromStream(inputStream: InputStream): BackupRestoreSummary =
        withContext(Dispatchers.IO) {
            val parsed = parser.parse(inputStream)
            backupDao.replaceAllData(parsed.snapshot)
            BackupRestoreSummary(
                format = parsed.format,
                currenciesCount = parsed.snapshot.currencies.size,
                accountsCount = parsed.snapshot.accounts.size,
                categoriesCount = parsed.snapshot.categories.size,
                transactionsCount = parsed.snapshot.transactions.size,
                budgetsCount = parsed.snapshot.budgets.size,
            )
        }

    suspend fun backupToUri(uri: Uri, useGzip: Boolean = true) = withContext(Dispatchers.IO) {
        val outputStream = context.contentResolver.openOutputStream(uri)
            ?: throw IOException("Unable to open destination file for backup.")
        outputStream.use { stream ->
            backupToStream(stream, useGzip = useGzip)
        }
    }

    suspend fun backupToStream(outputStream: OutputStream, useGzip: Boolean = true) =
        withContext(Dispatchers.IO) {
            val snapshot = database.withReadTransaction { backupDao.readAllData() }
            serializer.write(
                outputStream = outputStream,
                snapshot = snapshot,
                header = createBackupHeader(),
                useGzip = useGzip,
            )
        }

    /**
     * Takes a persistable read+write SAF permission on [treeUri] and returns a human-readable
     * folder name for display in Preferences.
     */
    suspend fun persistBackupFolderAccess(treeUri: Uri): String = withContext(Dispatchers.IO) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        context.contentResolver.takePersistableUriPermission(treeUri, flags)
        resolveFolderDisplayName(treeUri)
    }

    fun hasPersistedFolderAccess(treeUriString: String?): Boolean {
        if (treeUriString.isNullOrBlank()) return false
        val targetUri = runCatching { treeUriString.toUri() }.getOrNull() ?: return false
        return context.contentResolver.persistedUriPermissions.any { perm ->
            perm.uri == targetUri && perm.isReadPermission && perm.isWritePermission
        }
    }

    /**
     * Runs an automatic database backup into the SAF folder at [folderUri].
     *
     * If the latest existing `.backup` file in [folderUri] still exists and its uncompressed
     * content is 100% identical to the current database snapshot, no new file is written and
     * [AutoBackupExecutionResult.SkippedUnchanged] is returned.
     */
    suspend fun runAutoBackup(
        folderUri: Uri,
        recordedLastBackupUri: String? = null,
        now: LocalDateTime = LocalDateTime.now(),
    ): AutoBackupExecutionResult = withContext(Dispatchers.IO) {
        val folder = DocumentFile.fromTreeUri(context, folderUri)
            ?.takeIf { it.exists() && it.isDirectory && it.canWrite() }
            ?: throw AutoBackupFolderUnavailableException(
                "Backup folder is no longer accessible. Please select it again in Preferences.",
            )

        val compressedBytes = serializeCurrentDatabaseCompressed()

        val existingEntries = listBackupEntriesInFolder(folderUri)

        val latestEntry = AutoBackupFileSelector.selectLatestBackup(
            entries = existingEntries,
            recordedLastBackupUri = recordedLastBackupUri,
        )

        if (latestEntry != null) {
            val isIdentical = try {
                context.contentResolver.openInputStream(latestEntry.uriString.toUri())?.use { input ->
                    BackupContentComparator.isIdenticalContent(
                        expectedBackupBytes = compressedBytes,
                        existingBackupStream = input,
                    )
                } ?: false
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                false
            }

            if (isIdentical) {
                return@withContext AutoBackupExecutionResult.SkippedUnchanged(
                    existingFileName = latestEntry.name,
                    existingFileUri = latestEntry.uriString,
                )
            }
        }

        val fileName = ExportFileNameUtils.generateTimestampedFileName(
            extension = "backup",
            now = now,
        )
        // Use application/octet-stream so DocumentsProvider preserves the `.backup` extension
        // instead of appending `.gz`.
        val newDocument = folder.createFile(BACKUP_MIME_TYPE, fileName)
            ?: throw IOException("Unable to create backup file in selected folder.")

        try {
            val outputStream = context.contentResolver.openOutputStream(newDocument.uri)
                ?: throw IOException("Unable to open destination backup file for writing.")
            outputStream.use { rawOut ->
                rawOut.write(compressedBytes)
            }
        } catch (e: Exception) {
            try {
                newDocument.delete()
            } catch (_: Exception) {
            }
            throw e
        }

        AutoBackupExecutionResult.Saved(
            fileName = newDocument.name ?: fileName,
            fileUri = newDocument.uri.toString(),
        )
    }

    private suspend fun serializeCurrentDatabaseCompressed(): ByteArray {
        val snapshot = database.withReadTransaction { backupDao.readAllData() }
        val buffer = ByteArrayOutputStream(16 * 1024)
        serializer.write(
            outputStream = buffer,
            snapshot = snapshot,
            header = createBackupHeader(),
            useGzip = true,
        )
        return buffer.toByteArray()
    }

    private fun listBackupEntriesInFolder(folderUri: Uri): List<BackupFolderEntry> {
        val parentDocId = if (DocumentsContract.isDocumentUri(context, folderUri)) {
            DocumentsContract.getDocumentId(folderUri)
        } else {
            DocumentsContract.getTreeDocumentId(folderUri)
        }
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(folderUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        return buildList {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val modifiedIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                if (idIdx < 0 || nameIdx < 0) return@use
                while (cursor.moveToNext()) {
                    val docId = cursor.getString(idIdx) ?: continue
                    val name = cursor.getString(nameIdx) ?: continue
                    val mimeType = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
                    if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) continue
                    if (!AutoBackupFileSelector.isBackupFileName(name)) continue
                    val lastModified = if (modifiedIdx >= 0 && !cursor.isNull(modifiedIdx)) {
                        cursor.getLong(modifiedIdx)
                    } else {
                        0L
                    }
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(folderUri, docId)
                    add(
                        BackupFolderEntry(
                            uriString = docUri.toString(),
                            name = name,
                            lastModifiedMillis = lastModified,
                        ),
                    )
                }
            }
        }
    }

    private fun resolveFolderDisplayName(treeUri: Uri): String {
        val docName = runCatching {
            DocumentFile.fromTreeUri(context, treeUri)?.name
        }.getOrNull()?.takeIf { it.isNotBlank() }

        val lastSegment = treeUri.lastPathSegment
            ?.substringAfter(':', missingDelimiterValue = "")
            ?.takeIf { it.isNotBlank() }

        return lastSegment ?: docName ?: treeUri.toString()
    }

    private fun createBackupHeader(): BackupHeader {
        val packageInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
        }.getOrNull()
        return BackupHeader(
            packageName = context.packageName,
            versionCode = packageInfo?.longVersionCode,
            versionName = packageInfo?.versionName,
            databaseVersion = MainDatabase.SCHEMA_VERSION,
        )
    }

    companion object {
        const val BACKUP_MIME_TYPE = "application/octet-stream"
    }
}
