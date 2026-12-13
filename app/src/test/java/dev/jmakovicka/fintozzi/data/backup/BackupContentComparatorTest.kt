package dev.jmakovicka.fintozzi.data.backup

import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream
import kotlin.time.Instant

class BackupContentComparatorTest {

    private val serializer = BackupSerializer()
    private val header = BackupHeader(
        packageName = "dev.jmakovicka.fintozzi",
        versionCode = 1L,
        versionName = "1.0",
        databaseVersion = 1,
    )

    private fun sampleSnapshot(note: String = "Coffee"): BackupSnapshot {
        val epoch = Instant.fromEpochMilliseconds(1_700_000_000_000L)
        val currency = Currency(
            id = CurrencyId(1),
            name = "USD",
            title = "US Dollar",
            symbol = "$",
            isDefault = true,
        )
        val account = Account(
            id = AccountId(1),
            title = "Checking",
            creationDatetime = epoch,
            currencyId = currency.id,
        )
        val tx = Transaction(
            id = TransactionId(1),
            fromAccountId = account.id,
            fromAmount = Amount(-450L),
            datetime = epoch,
            note = note,
        )
        return BackupSnapshot(
            currencies = listOf(currency),
            accounts = listOf(account),
            transactions = listOf(tx),
        )
    }

    private fun serializeUncompressed(snapshot: BackupSnapshot): ByteArray {
        val out = ByteArrayOutputStream()
        serializer.write(outputStream = out, snapshot = snapshot, header = header, useGzip = false)
        return out.toByteArray()
    }

    private fun serializeGzipped(snapshot: BackupSnapshot): ByteArray {
        val out = ByteArrayOutputStream()
        serializer.write(outputStream = out, snapshot = snapshot, header = header, useGzip = true)
        return out.toByteArray()
    }

    @Test
    fun `matches identical gzipped and plain backup streams`() {
        val snapshot = sampleSnapshot()
        val expectedPlain = serializeUncompressed(snapshot)
        val expectedGzipped = serializeGzipped(snapshot)

        assertTrue(
            BackupContentComparator.isIdenticalContent(
                expectedBackupBytes = expectedGzipped,
                existingBackupStream = ByteArrayInputStream(expectedGzipped),
            ),
        )
        assertTrue(
            BackupContentComparator.isIdenticalContent(
                expectedBackupBytes = expectedGzipped,
                existingBackupStream = ByteArrayInputStream(expectedPlain),
            ),
        )
        assertTrue(
            BackupContentComparator.isIdenticalContent(
                expectedBackupBytes = expectedPlain,
                existingBackupStream = ByteArrayInputStream(expectedGzipped),
            ),
        )
        assertTrue(
            BackupContentComparator.isIdenticalContent(
                expectedBackupBytes = expectedPlain,
                existingBackupStream = ByteArrayInputStream(expectedPlain),
            ),
        )
    }

    @Test
    fun `detects single-field difference in serialized backup`() {
        val expectedGzipped = serializeGzipped(sampleSnapshot(note = "Coffee"))
        val modifiedGzipped = serializeGzipped(sampleSnapshot(note = "Espresso"))
        val modifiedPlain = serializeUncompressed(sampleSnapshot(note = "Espresso"))

        assertFalse(
            BackupContentComparator.isIdenticalContent(
                expectedBackupBytes = expectedGzipped,
                existingBackupStream = ByteArrayInputStream(modifiedGzipped),
            ),
        )
        assertFalse(
            BackupContentComparator.isIdenticalContent(
                expectedBackupBytes = expectedGzipped,
                existingBackupStream = ByteArrayInputStream(modifiedPlain),
            ),
        )
    }

    @Test
    fun `detects length mismatches and empty streams`() {
        val expected = "hello world".encodeToByteArray()
        val expectedGzipped = ByteArrayOutputStream().apply {
            GZIPOutputStream(this).use { it.write(expected) }
        }.toByteArray()

        assertFalse(
            BackupContentComparator.isIdenticalContent(
                expectedBackupBytes = expectedGzipped,
                existingBackupStream = ByteArrayInputStream(ByteArray(0)),
            ),
        )
        assertFalse(
            BackupContentComparator.isIdenticalContent(
                expectedBackupBytes = expectedGzipped,
                existingBackupStream = ByteArrayInputStream("hello".encodeToByteArray()),
            ),
        )
        assertFalse(
            BackupContentComparator.isIdenticalContent(
                expectedBackupBytes = expectedGzipped,
                existingBackupStream = ByteArrayInputStream("hello world!".encodeToByteArray()),
            ),
        )

        val longerGzipped = ByteArrayOutputStream().apply {
            GZIPOutputStream(this).use { it.write("hello world!".encodeToByteArray()) }
        }.toByteArray()
        assertFalse(
            BackupContentComparator.isIdenticalContent(
                expectedBackupBytes = expectedGzipped,
                existingBackupStream = ByteArrayInputStream(longerGzipped),
            ),
        )
    }

    @Test
    fun `compares multi-buffer payloads with unequal chunk reads`() {
        val payload = ByteArray(25_000) { i -> ((i * 31) and 0xFF).toByte() }
        val gzipped = ByteArrayOutputStream().apply {
            GZIPOutputStream(this).use { it.write(payload) }
        }.toByteArray()

        // Force tiny, misaligned reads on existingBackupStream to verify cursor handling.
        val chunkedPlainStream = object : java.io.FilterInputStream(ByteArrayInputStream(payload)) {
            override fun read(b: ByteArray, off: Int, len: Int): Int =
                super.read(b, off, minOf(len, 13))
        }
        assertTrue(
            BackupContentComparator.isIdenticalContent(
                expectedBackupBytes = gzipped,
                existingBackupStream = chunkedPlainStream,
            ),
        )

        val modifiedPayload = payload.copyOf().also { it[24_999] = (it[24_999].toInt() xor 1).toByte() }
        val chunkedModifiedStream = object : java.io.FilterInputStream(ByteArrayInputStream(modifiedPayload)) {
            override fun read(b: ByteArray, off: Int, len: Int): Int =
                super.read(b, off, minOf(len, 17))
        }
        assertFalse(
            BackupContentComparator.isIdenticalContent(
                expectedBackupBytes = gzipped,
                existingBackupStream = chunkedModifiedStream,
            ),
        )
    }

    @Test
    fun `selectLatestBackup ignores non-backup files and picks newest backup`() {
        val entries = listOf(
            BackupFolderEntry("uri://notes", "notes.txt", lastModifiedMillis = 9_999L),
            BackupFolderEntry("uri://csv", "20261125_060000_000.csv", lastModifiedMillis = 9_999L),
            BackupFolderEntry("uri://old", "20261123_060000_000.backup", lastModifiedMillis = 1_000L),
            BackupFolderEntry("uri://newest", "20261125_060000_000.backup", lastModifiedMillis = 3_000L),
            BackupFolderEntry("uri://mid", "20261124_060000_000.backup.gz", lastModifiedMillis = 2_000L),
        )

        val selected = AutoBackupFileSelector.selectLatestBackup(entries)
        assertEquals("uri://newest", selected?.uriString)
    }

    @Test
    fun `selectLatestBackup breaks timestamp ties by filename and recorded URI`() {
        val entries = listOf(
            BackupFolderEntry("uri://a", "20261124_060000_000.backup", lastModifiedMillis = 0L),
            BackupFolderEntry("uri://b", "20261125_060000_000.backup", lastModifiedMillis = 0L),
        )
        assertEquals("uri://b", AutoBackupFileSelector.selectLatestBackup(entries)?.uriString)

        val sameName = listOf(
            BackupFolderEntry("uri://first", "20261125_060000_000.backup", lastModifiedMillis = 1_000L),
            BackupFolderEntry("uri://recorded", "20261125_060000_000.backup", lastModifiedMillis = 1_000L),
        )
        assertEquals(
            "uri://recorded",
            AutoBackupFileSelector.selectLatestBackup(sameName, recordedLastBackupUri = "uri://recorded")?.uriString,
        )
    }

    @Test
    fun `selectLatestBackup returns null when folder has no backups`() {
        val entries = listOf(
            BackupFolderEntry("uri://readme", "readme.txt", lastModifiedMillis = 1_000L),
        )
        assertNull(AutoBackupFileSelector.selectLatestBackup(entries))
        assertNull(AutoBackupFileSelector.selectLatestBackup(emptyList()))
    }
}
