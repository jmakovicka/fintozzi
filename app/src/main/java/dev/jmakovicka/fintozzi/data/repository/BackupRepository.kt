package dev.jmakovicka.fintozzi.data.repository

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.jmakovicka.fintozzi.data.backup.BackupHeader
import dev.jmakovicka.fintozzi.data.backup.BackupParser
import dev.jmakovicka.fintozzi.data.backup.BackupRestoreSummary
import dev.jmakovicka.fintozzi.data.backup.BackupSerializer
import dev.jmakovicka.fintozzi.db.MainDatabase
import dev.jmakovicka.fintozzi.db.dao.BackupDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BackupRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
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
            val snapshot = backupDao.readAllData()
            serializer.write(
                outputStream = outputStream,
                snapshot = snapshot,
                header = createBackupHeader(),
                useGzip = useGzip,
            )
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
}
