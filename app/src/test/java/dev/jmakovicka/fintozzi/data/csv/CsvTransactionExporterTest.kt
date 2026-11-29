package dev.jmakovicka.fintozzi.data.csv

import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.Tag
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.ui.csvexport.impl.CsvExportViewModel
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.StringWriter
import java.time.LocalDateTime as JavaLocalDateTime
import kotlin.time.Instant

class CsvTransactionExporterTest {

    private val utc = TimeZone.UTC
    private val epoch = Instant.fromEpochMilliseconds(0)

    private val usd = Currency(id = CurrencyId(1), name = "USD", title = "US Dollar", symbol = "$")
    private val eur = Currency(id = CurrencyId(2), name = "EUR", title = "Euro", symbol = "€")

    private val checking = Account(
        id = AccountId(10),
        title = "Checking",
        creationDatetime = epoch,
        currencyId = usd.id,
    )
    private val euroWallet = Account(
        id = AccountId(11),
        title = "Euro Wallet",
        creationDatetime = epoch,
        currencyId = eur.id,
    )

    private val food = Category(id = CategoryId(100), title = "Food", parentId = null)
    private val groceries = Category(id = CategoryId(101), title = "Groceries", parentId = food.id)
    private val organic = Category(id = CategoryId(102), title = "Organic", parentId = groceries.id)

    private val payee = Payee(id = PayeeId(200), title = "Acme, \"Market\"")
    private val tagTrip = Tag(id = TagId(300), title = "Summer Trip")
    private val tagFamily = Tag(id = TagId(301), title = "Family")

    private fun instant(month: Int, day: Int, hour: Int, minute: Int, second: Int = 0) =
        LocalDateTime(LocalDate(2026, month, day), LocalTime(hour, minute, second)).toInstant(utc)

    private fun baseDataset(
        transactions: List<Transaction>,
        splitsByParentId: Map<TransactionId, List<Transaction>> = emptyMap(),
        tagIdsByTransactionId: Map<TransactionId, List<TagId>> = emptyMap(),
    ) = CsvExportDataset(
        topLevelTransactions = transactions,
        splitsByParentId = splitsByParentId,
        accountsById = mapOf(checking.id to checking, euroWallet.id to euroWallet),
        currenciesById = mapOf(usd.id to usd, eur.id to eur),
        categoriesById = mapOf(food.id to food, groceries.id to groceries, organic.id to organic),
        payeesById = mapOf(payee.id to payee),
        tagsById = mapOf(tagTrip.id to tagTrip, tagFamily.id to tagFamily),
        tagIdsByTransactionId = tagIdsByTransactionId,
    )

    @Test
    fun `empty dataset emits only RFC 4180 header row`() {
        val writer = StringWriter()
        val summary = CsvTransactionExporter.export(
            writer = writer,
            dataset = baseDataset(emptyList()),
            timeZone = utc,
        )

        assertEquals(CsvExportSummary(exportedTransactionsCount = 0, exportedRowsCount = 0), summary)
        assertEquals(
            "date,time,account,amount,currency,original amount,original currency,category,parent,payee,tags,note,status\r\n",
            writer.toString(),
        )
    }

    @Test
    fun `exports regular transaction with nested category, foreign currency, and RFC 4180 escaping`() {
        val tx = Transaction(
            id = TransactionId(1),
            fromAccountId = checking.id,
            categoryId = organic.id,
            payeeId = payee.id,
            fromAmount = Amount(-1250L),
            originalCurrencyId = eur.id,
            originalFromAmount = Amount(-1105L),
            datetime = instant(11, 25, 9, 5, 3),
            note = "Apples,\n\"fresh\" batch",
            status = TransactionStatus.CLEARED,
        )

        val csv = CsvTransactionExporter.exportToString(
            dataset = baseDataset(
                transactions = listOf(tx),
                tagIdsByTransactionId = mapOf(tx.id to listOf(tagTrip.id, tagFamily.id)),
            ),
            timeZone = utc,
        )

        assertTrue(csv.contains("\r\n"))
        val table = CsvParser.parseWithHeader(csv)
        assertEquals(CsvTransactionSchema.EXPORT_HEADER, table.headers)
        assertEquals(1, table.rows.size)

        val row = table.rows.single()
        assertEquals("2026-11-25", row["date"])
        assertEquals("09:05:03", row["time"])
        assertEquals("Checking", row["account"])
        assertEquals("-12.50", row["amount"])
        assertEquals("USD", row["currency"])
        assertEquals("-11.05", row["original amount"])
        assertEquals("EUR", row["original currency"])
        assertEquals("Organic", row["category"])
        assertEquals("Food:Groceries", row["parent"])
        assertEquals("Acme, \"Market\"", row["payee"])
        assertEquals("Family;Summer Trip", row["tags"])
        assertEquals("Apples,\n\"fresh\" batch", row["note"])
        assertEquals("CL", row["status"])
    }

    @Test
    fun `exports transfer as two rows with empty payee and original currency`() {
        val transfer = Transaction(
            id = TransactionId(2),
            fromAccountId = checking.id,
            toAccountId = euroWallet.id,
            fromAmount = Amount(-100_00L),
            toAmount = Amount(92_50L),
            datetime = instant(11, 24, 14, 30, 0),
            payeeId = payee.id,
            note = "ATM withdrawal",
            status = TransactionStatus.RECONCILED,
        )

        val writer = StringWriter()
        val summary = CsvTransactionExporter.export(
            writer = writer,
            dataset = baseDataset(
                transactions = listOf(transfer),
                tagIdsByTransactionId = mapOf(transfer.id to listOf(tagTrip.id)),
            ),
            timeZone = utc,
        )

        assertEquals(CsvExportSummary(exportedTransactionsCount = 1, exportedRowsCount = 2), summary)

        val table = CsvParser.parseWithHeader(writer.toString())
        assertEquals(2, table.rows.size)

        val outRow = table.rows[0]
        assertEquals("2026-11-24", outRow["date"])
        assertEquals("14:30:00", outRow["time"])
        assertEquals("Checking", outRow["account"])
        assertEquals("-100.00", outRow["amount"])
        assertEquals("USD", outRow["currency"])
        assertEquals("", outRow["original amount"])
        assertEquals("", outRow["original currency"])
        assertEquals("", outRow["payee"])
        assertEquals("Summer Trip", outRow["tags"])
        assertEquals("ATM withdrawal", outRow["note"])
        assertEquals("RC", outRow["status"])

        val inRow = table.rows[1]
        assertEquals("2026-11-24", inRow["date"])
        assertEquals("14:30:00", inRow["time"])
        assertEquals("Euro Wallet", inRow["account"])
        assertEquals("92.50", inRow["amount"])
        assertEquals("EUR", inRow["currency"])
        assertEquals("", inRow["original amount"])
        assertEquals("", inRow["original currency"])
        assertEquals("", inRow["payee"])
        assertEquals("Summer Trip", inRow["tags"])
        assertEquals("ATM withdrawal", inRow["note"])
        assertEquals("RC", inRow["status"])
    }

    @Test
    fun `expands split transaction into leaf split children without double-counting parent`() {
        val parentDt = instant(11, 20, 18, 15, 0)
        val parent = Transaction(
            id = TransactionId(3),
            fromAccountId = checking.id,
            fromAmount = Amount(-75_00L),
            datetime = parentDt,
            isSplitParent = true,
            payeeId = payee.id,
            note = "Supermarket receipt",
            status = TransactionStatus.CLEARED,
        )
        val split1 = Transaction(
            id = TransactionId(4),
            parentId = parent.id,
            fromAccountId = checking.id,
            categoryId = groceries.id,
            fromAmount = Amount(-50_00L),
            datetime = parentDt,
            note = "Produce",
            status = TransactionStatus.UNRECONCILED,
        )
        val split2 = Transaction(
            id = TransactionId(5),
            parentId = parent.id,
            fromAccountId = checking.id,
            toAccountId = euroWallet.id,
            fromAmount = Amount(-25_00L),
            toAmount = Amount(23_00L),
            datetime = parentDt,
            note = null,
            status = TransactionStatus.UNRECONCILED,
        )

        val writer = StringWriter()
        val summary = CsvTransactionExporter.export(
            writer = writer,
            dataset = baseDataset(
                transactions = listOf(parent),
                splitsByParentId = mapOf(parent.id to listOf(split1, split2)),
            ),
            timeZone = utc,
        )

        assertEquals(CsvExportSummary(exportedTransactionsCount = 1, exportedRowsCount = 3), summary)

        val table = CsvParser.parseWithHeader(writer.toString())
        assertEquals(3, table.rows.size)

        // Split 1: regular expense inheriting parent payee & status, keeping own note
        assertEquals("Checking", table.rows[0]["account"])
        assertEquals("-50.00", table.rows[0]["amount"])
        assertEquals("Groceries", table.rows[0]["category"])
        assertEquals("Food", table.rows[0]["parent"])
        assertEquals("Acme, \"Market\"", table.rows[0]["payee"])
        assertEquals("Produce", table.rows[0]["note"])
        assertEquals("CL", table.rows[0]["status"])

        // Split 2: transfer split emits both legs, inherits parent fallback note & status, empty payee
        assertEquals("Checking", table.rows[1]["account"])
        assertEquals("-25.00", table.rows[1]["amount"])
        assertEquals("", table.rows[1]["payee"])
        assertEquals("Supermarket receipt", table.rows[1]["note"])
        assertEquals("CL", table.rows[1]["status"])

        assertEquals("Euro Wallet", table.rows[2]["account"])
        assertEquals("23.00", table.rows[2]["amount"])
        assertEquals("EUR", table.rows[2]["currency"])
        assertEquals("", table.rows[2]["payee"])
        assertEquals("Supermarket receipt", table.rows[2]["note"])
        assertEquals("CL", table.rows[2]["status"])
    }

    @Test
    fun `exported single-account CSV round-trips cleanly through CsvTransactionImportParser`() {
        val tx = Transaction(
            id = TransactionId(10),
            fromAccountId = checking.id,
            categoryId = organic.id,
            payeeId = payee.id,
            fromAmount = Amount(-42_75L),
            originalCurrencyId = eur.id,
            originalFromAmount = Amount(-39_10L),
            datetime = instant(10, 15, 11, 22, 33),
            note = "Weekly order",
            status = TransactionStatus.RECONCILED,
        )

        val csv = CsvTransactionExporter.exportToString(
            dataset = baseDataset(
                transactions = listOf(tx),
                tagIdsByTransactionId = mapOf(tx.id to listOf(tagTrip.id, tagFamily.id)),
            ),
            timeZone = utc,
        )

        val parsed = CsvTransactionImportParser.parse(
            text = csv,
            accountCurrencyName = "USD",
            timeZone = utc,
        )

        assertEquals(1, parsed.size)
        val row = parsed.single()
        assertEquals(tx.datetime, row.datetime)
        assertEquals(Amount(-42_75L), row.fromAmount)
        assertEquals(Amount(-39_10L), row.originalFromAmount)
        assertEquals("EUR", row.originalCurrencyName)
        assertEquals(listOf("Food", "Groceries", "Organic"), row.categoryPath)
        assertEquals("Acme, \"Market\"", row.payeeTitle)
        assertEquals(listOf("Family", "Summer Trip"), row.tagTitles)
        assertEquals("Weekly order", row.note)
        assertEquals(TransactionStatus.RECONCILED, row.status)
    }

    @Test
    fun `generateExportFileName formats timestamp with csv extension`() {
        val name = CsvExportViewModel.generateExportFileName(
            JavaLocalDateTime.of(2026, 11, 25, 18, 5, 9, 123_000_000),
        )
        assertEquals("20261125_180509_123.csv", name)
    }

    @Test
    fun `formatMinorUnits respects explicit storage decimals`() {
        assertEquals("1500", CsvTransactionExporter.formatMinorUnits(Amount(1_500L), storageDecimals = 0))
        assertEquals("-3.075", CsvTransactionExporter.formatMinorUnits(Amount(-3_075L), storageDecimals = 3))
        assertEquals("0.00123456", CsvTransactionExporter.formatMinorUnits(Amount(123_456L), storageDecimals = 8))
    }
}
