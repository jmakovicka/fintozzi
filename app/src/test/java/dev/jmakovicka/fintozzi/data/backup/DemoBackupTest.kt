package dev.jmakovicka.fintozzi.data.backup

import dev.jmakovicka.fintozzi.data.budget.BudgetRecurrence
import dev.jmakovicka.fintozzi.data.notification.NotificationTemplateMatcher
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledRecurrence
import dev.jmakovicka.fintozzi.db.MainDatabase
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import kotlinx.datetime.TimeZone
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.GZIPInputStream

class DemoBackupTest {

    private val utc = TimeZone.UTC
    private val parser = BackupParser(timeZone = utc)
    private val serializer = BackupSerializer()

    @Test
    fun `doc demo backup is gzipped, populates every table, and round-trips losslessly`() {
        val demoFile = File("../doc/demo.backup").canonicalFile
        assertTrue(demoFile.isFile, "Expected demo backup at ${demoFile.path}")

        val bytes = demoFile.readBytes()
        assertTrue(bytes.size >= 2, "Demo backup file should not be empty")
        val magic = (bytes[0].toInt() and 0xff) or ((bytes[1].toInt() shl 8) and 0xff00)
        assertEquals(GZIPInputStream.GZIP_MAGIC, magic, "doc/demo.backup should be gzip-compressed")

        val (header, format, s) = parser.parse(ByteArrayInputStream(bytes))
        assertEquals(BackupFormat.FINTOZZI, format)
        assertEquals(MainDatabase.SCHEMA_VERSION, header.databaseVersion)
        assertTrue(s.currencies.isNotEmpty(), "currencies must be non-empty")
        assertTrue(s.tags.isNotEmpty(), "tags must be non-empty")
        assertTrue(s.categories.isNotEmpty(), "categories must be non-empty")
        assertTrue(s.payees.isNotEmpty(), "payees must be non-empty")
        assertTrue(s.accounts.isNotEmpty(), "accounts must be non-empty")
        assertTrue(s.attributes.isNotEmpty(), "attributes must be non-empty")
        assertTrue(s.categoryAttributes.isNotEmpty(), "categoryAttributes must be non-empty")
        assertTrue(s.transactions.isNotEmpty(), "transactions must be non-empty")
        assertTrue(s.transactionTags.isNotEmpty(), "transactionTags must be non-empty")
        assertTrue(s.transactionAttributes.isNotEmpty(), "transactionAttributes must be non-empty")
        assertTrue(s.exchangeRates.isNotEmpty(), "exchangeRates must be non-empty")
        assertTrue(s.budgets.isNotEmpty(), "budgets must be non-empty")
        assertTrue(s.budgetCategories.isNotEmpty(), "budgetCategories must be non-empty")
        assertTrue(s.budgetTags.isNotEmpty(), "budgetTags must be non-empty")
        assertTrue(s.notificationTemplates.isNotEmpty(), "notificationTemplates must be non-empty")

        // Enough top-level regular transactions to fill the unfiltered blotter screen
        val topLevelRegular = s.transactions.filter {
            (it.type == TransactionType.REGULAR) && (it.parentId == null)
        }
        assertTrue(topLevelRegular.size >= 25, "Expected >= 25 top-level blotter rows, got ${topLevelRegular.size}")
        assertTrue(s.transactions.any { it.isSplitParent })
        assertTrue(s.transactions.any { it.parentId != null })
        assertTrue(s.transactions.any { it.type == TransactionType.TEMPLATE })
        assertTrue(s.transactions.any { it.type == TransactionType.SCHEDULED })

        // Verify stored balances & running balance rebuild
        val rebuilt = AccountBalanceRebuilder.rebuild(s.accounts, s.transactions)
        assertTrue(rebuilt.runningBalances.isNotEmpty(), "runningBalances must be non-empty")
        assertEquals(s.accounts, rebuilt.accounts, "Stored account totals should match rebuilt balances")

        // Verify recurrence strings parse cleanly
        s.budgets.forEach { budget ->
            val recur = BudgetRecurrence.parse(budget.recur, budget.startDate, budget.endDate, utc)
            assertTrue(recur.generatePeriods(utc).isNotEmpty())
        }
        s.transactions.filter { it.type == TransactionType.SCHEDULED }.forEach { tx ->
            assertNotNull(ScheduledRecurrence.parse(tx.recurrence), "Invalid recurrence on tx ${tx.id}")
        }

        // Verify demo notification templates match sample notifications
        val cardTemplate = s.notificationTemplates.first { it.id.value == 1L }
        val cardMatch = NotificationTemplateMatcher.match(
            cardTemplate.template,
            "Card *4821 paid 42.50 EUR at FRESHMART #42",
        )
        assertNotNull(cardMatch)
        assertEquals("4821", cardMatch!!.accountDigits)
        assertEquals("FRESHMART #42", cardMatch.payeeText)

        // Lossless round-trip check
        val roundTripOut = ByteArrayOutputStream()
        serializer.write(roundTripOut, s, header, useGzip = true)
        val reparsed = parser.parse(ByteArrayInputStream(roundTripOut.toByteArray()))
        assertEquals(s, reparsed.snapshot)
    }
}
