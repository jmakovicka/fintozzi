package dev.jmakovicka.fintozzi.data.csv

import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.milliseconds

class CsvTransactionImportParserTest {

    private val utc = TimeZone.UTC

    @Test
    fun `autodetects ISO, dotted European, and American slash dates`() {
        assertEquals(
            ParsedCsvDate(LocalDate(2026, 3, 15)),
            CsvDateTimeParser.parseDate("2026-03-15"),
        )
        assertEquals(
            ParsedCsvDate(LocalDate(2026, 3, 5)),
            CsvDateTimeParser.parseDate("2026-3-5"),
        )
        assertEquals(
            ParsedCsvDate(LocalDate(2026, 3, 15), LocalTime(14, 30, 45)),
            CsvDateTimeParser.parseDate("2026-03-15T14:30:45"),
        )
        assertEquals(
            ParsedCsvDate(LocalDate(2026, 3, 15), LocalTime(9, 5, 0)),
            CsvDateTimeParser.parseDate("2026-03-15 09:05"),
        )
        assertEquals(
            ParsedCsvDate(LocalDate(2026, 3, 15)),
            CsvDateTimeParser.parseDate("15.03.2026"),
        )
        assertEquals(
            ParsedCsvDate(LocalDate(2026, 4, 5)),
            CsvDateTimeParser.parseDate("5.4.2026"),
        )
        // Slash dates are always American MM/dd/yyyy.
        assertEquals(
            ParsedCsvDate(LocalDate(2026, 4, 5)),
            CsvDateTimeParser.parseDate("04/05/2026"),
        )
        assertEquals(
            ParsedCsvDate(LocalDate(2026, 3, 15)),
            CsvDateTimeParser.parseDate("3/15/2026"),
        )
        // Day > 12 in month position must be rejected under American MM/dd/yyyy rules.
        assertNull(CsvDateTimeParser.parseDate("15/03/2026"))
        assertNull(CsvDateTimeParser.parseDate("2026-02-30"))
        assertNull(CsvDateTimeParser.parseDate("not-a-date"))
    }

    @Test
    fun `parses full Financisto CSV export with BOM, quoted fields, hierarchy, and statuses`() {
        val csv = "\uFEFF" +
            "date,time,account,amount,currency,original amount,original currency,category,parent,payee,location,project,note,status\r\n" +
            "2026-03-15,08:45:10,Checking,-42.50,EUR,-46.10,USD,Groceries,Food:Daily,\"Market, \"\"Fresh\"\"\",Downtown,No project,\"Line 1\nLine 2\",3\r\n" +
            "03/16/2026,,Checking,1500,eur,,,Salary,,Employer,,Work,Monthly pay,RC\r\n" +
            "17.03.2026,19:20,Checking,-12.00,EUR,,,Transport:Metro,,City Transit,,Trip,Evening ride,pending\r\n"

        val parsed = CsvTransactionImportParser.parse(
            text = csv,
            accountCurrencyName = "EUR",
            timeZone = utc,
        )

        assertEquals(3, parsed.size)

        val first = parsed[0]
        assertEquals(
            LocalDateTime(LocalDate(2026, 3, 15), LocalTime(8, 45, 10)).toInstant(utc),
            first.datetime,
        )
        assertEquals(Amount(-4250L), first.fromAmount)
        assertEquals(Amount(-4610L), first.originalFromAmount)
        assertEquals("USD", first.originalCurrencyName)
        assertEquals(listOf("Food", "Daily", "Groceries"), first.categoryPath)
        assertEquals("Market, \"Fresh\"", first.payeeTitle)
        assertEquals(emptyList<String>(), first.tagTitles)
        assertEquals("Line 1\nLine 2", first.note)
        assertEquals(TransactionStatus.CLEARED, first.status)

        val second = parsed[1]
        assertEquals(
            LocalDateTime(LocalDate(2026, 3, 16), LocalTime(0, 0, 0)).toInstant(utc),
            second.datetime,
        )
        assertEquals(Amount(150000L), second.fromAmount)
        assertEquals(Amount.ZERO, second.originalFromAmount)
        assertNull(second.originalCurrencyName)
        assertEquals(listOf("Salary"), second.categoryPath)
        assertEquals("Employer", second.payeeTitle)
        assertEquals(listOf("Work"), second.tagTitles)
        assertEquals("Monthly pay", second.note)
        assertEquals(TransactionStatus.RECONCILED, second.status)

        val third = parsed[2]
        assertEquals(
            LocalDateTime(LocalDate(2026, 3, 17), LocalTime(19, 20, 0)).toInstant(utc),
            third.datetime,
        )
        assertEquals(Amount(-1200L), third.fromAmount)
        assertEquals(listOf("Transport", "Metro"), third.categoryPath)
        assertEquals(listOf("Trip"), third.tagTitles)
        assertEquals(TransactionStatus.PENDING, third.status)
    }

    @Test
    fun `parses multi-value tags column and merges with legacy project column`() {
        val csv = """
            date,amount,tags,project
            2026-04-01,-10.00,"Work; Travel, urgent; No tag; work",Work
            2026-04-02,-20.00,"Family;No project",Vacation
        """.trimIndent()

        val parsed = CsvTransactionImportParser.parse(
            text = csv,
            accountCurrencyName = "EUR",
            timeZone = utc,
        )

        assertEquals(2, parsed.size)
        assertEquals(listOf("Work", "Travel", "urgent"), parsed[0].tagTitles)
        assertEquals(listOf("Family", "Vacation"), parsed[1].tagTitles)
    }

    @Test
    fun `supports minimal case-insensitive reordered columns and preserves row order via delta`() {
        val csv = """
            AMOUNT , DATE , Note , UnknownColumn
            -10.25,2026-05-01,First,ignored
            -20.00,2026-05-01,Second,ignored
            ,2026-05-01,Zero amount,ignored
        """.trimIndent()

        val parsed = CsvTransactionImportParser.parse(
            text = csv,
            accountCurrencyName = "USD",
            timeZone = utc,
        )

        assertEquals(3, parsed.size)
        val baseInstant = LocalDateTime(LocalDate(2026, 5, 1), LocalTime(0, 0, 0)).toInstant(utc)
        assertEquals(baseInstant, parsed[0].datetime)
        assertEquals(baseInstant + 1.milliseconds, parsed[1].datetime)
        assertEquals(baseInstant + 2.milliseconds, parsed[2].datetime)
        assertEquals(Amount(-1025L), parsed[0].fromAmount)
        assertEquals(Amount(-2000L), parsed[1].fromAmount)
        assertEquals(Amount.ZERO, parsed[2].fromAmount)
        assertEquals(TransactionStatus.UNRECONCILED, parsed[0].status)
    }

    @Test
    fun `explicit time column overrides time embedded in date column`() {
        val csv = """
            date,time,amount
            2026-06-01T10:00:00,15:45,-5.00
            2026-06-01 11:30,,-6.00
        """.trimIndent()

        val parsed = CsvTransactionImportParser.parse(
            text = csv,
            accountCurrencyName = "USD",
            timeZone = utc,
        )

        assertEquals(
            LocalDateTime(LocalDate(2026, 6, 1), LocalTime(15, 45, 0)).toInstant(utc),
            parsed[0].datetime,
        )
        assertEquals(
            LocalDateTime(LocalDate(2026, 6, 1), LocalTime(11, 30, 0)).toInstant(utc),
            parsed[1].datetime,
        )
    }

    @Test
    fun `header only CSV returns empty list`() {
        val parsed = CsvTransactionImportParser.parse(
            text = "date,amount,note\n",
            accountCurrencyName = "EUR",
            timeZone = utc,
        )
        assertTrue(parsed.isEmpty())
    }

    @Test
    fun `throws EmptyFile when CSV has no rows`() {
        val ex = assertThrows(CsvImportException::class.java) {
            CsvTransactionImportParser.parse("", accountCurrencyName = "EUR", timeZone = utc)
        }
        assertEquals(CsvImportError.EmptyFile, ex.error)
    }

    @Test
    fun `throws MissingRequiredColumns when date or amount header is absent`() {
        val ex = assertThrows(CsvImportException::class.java) {
            CsvTransactionImportParser.parse(
                text = "date,note\n2026-03-01,Coffee\n",
                accountCurrencyName = "EUR",
                timeZone = utc,
            )
        }
        assertEquals(
            CsvImportError.MissingRequiredColumns(listOf("amount")),
            ex.error,
        )
    }

    @Test
    fun `throws CurrencyMismatch when row currency differs from target account currency`() {
        val csv = """
            date,amount,currency
            2026-03-01,-10.00,EUR
            2026-03-02,-20.00,USD
        """.trimIndent()

        val ex = assertThrows(CsvImportException::class.java) {
            CsvTransactionImportParser.parse(csv, accountCurrencyName = "EUR", timeZone = utc)
        }
        assertEquals(
            CsvImportError.CurrencyMismatch(rowNumber = 3, expectedCurrency = "EUR", actualCurrency = "USD"),
            ex.error,
        )
    }

    @Test
    fun `throws MissingOriginalCurrency when original amount is non-zero without currency`() {
        val csv = """
            date,amount,original amount,original currency
            2026-03-01,-10.00,-11.00,
        """.trimIndent()

        val ex = assertThrows(CsvImportException::class.java) {
            CsvTransactionImportParser.parse(csv, accountCurrencyName = "EUR", timeZone = utc)
        }
        assertEquals(CsvImportError.MissingOriginalCurrency(rowNumber = 2), ex.error)
    }

    @Test
    fun `throws InvalidDate for non-American slash date like 25 slash 12 slash 2026`() {
        val csv = """
            date,amount
            25/12/2026,-50.00
        """.trimIndent()

        val ex = assertThrows(CsvImportException::class.java) {
            CsvTransactionImportParser.parse(csv, accountCurrencyName = "USD", timeZone = utc)
        }
        assertEquals(
            CsvImportError.InvalidDate(rowNumber = 2, rawValue = "25/12/2026"),
            ex.error,
        )
    }

    @Test
    fun `throws InvalidAmount on non-numeric amount`() {
        val ex = assertThrows(CsvImportException::class.java) {
            CsvTransactionImportParser.parse(
                text = "date,amount\n2026-03-01,abc\n",
                accountCurrencyName = "USD",
                timeZone = utc,
            )
        }
        assertEquals(
            CsvImportError.InvalidAmount(rowNumber = 2, columnName = "amount", rawValue = "abc"),
            ex.error,
        )
    }

    @Test
    fun `throws InvalidStatus on unrecognized status value`() {
        val ex = assertThrows(CsvImportException::class.java) {
            CsvTransactionImportParser.parse(
                text = "date,amount,status\n2026-03-01,-10.00,99\n",
                accountCurrencyName = "USD",
                timeZone = utc,
            )
        }
        assertEquals(
            CsvImportError.InvalidStatus(rowNumber = 2, rawValue = "99"),
            ex.error,
        )
    }

    @Test
    fun `parses uppercase headers and lowercase status names under Turkish locale`() {
        val originalLocale = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale.forLanguageTag("tr-TR"))
            val csv = """
                DATE,TIME,AMOUNT,ORIGINAL AMOUNT,ORIGINAL CURRENCY,STATUS
                2026-03-01,14:30:00,-10.00,-12.00,USD,reconciled
            """.trimIndent()

            val rows = CsvTransactionImportParser.parse(csv, accountCurrencyName = "EUR", timeZone = utc)
            assertEquals(1, rows.size)
            assertEquals(Amount(-1200L), rows[0].originalFromAmount)
            assertEquals("USD", rows[0].originalCurrencyName)
            assertEquals(TransactionStatus.RECONCILED, rows[0].status)
        } finally {
            java.util.Locale.setDefault(originalLocale)
        }
    }

    @Test
    fun `parses account and original amounts using explicit storage decimals`() {
        val csv = """
            date,time,amount,currency,original amount,original currency
            2026-03-01,09:00:00,-3.075,KWD,-0.00123456,BTC
            2026-03-02,10:00:00,15.500,KWD,7500,JPY
        """.trimIndent()

        val rows = CsvTransactionImportParser.parse(
            text = csv,
            accountCurrencyName = "KWD",
            timeZone = utc,
            accountStorageDecimals = 3,
            originalStorageDecimalsProvider = { code ->
                when (code.uppercase()) {
                    "BTC" -> 8
                    "JPY" -> 0
                    else -> 2
                }
            },
        )

        assertEquals(2, rows.size)
        assertEquals(Amount(-3_075L), rows[0].fromAmount)
        assertEquals(Amount(-123_456L), rows[0].originalFromAmount)
        assertEquals("BTC", rows[0].originalCurrencyName)

        assertEquals(Amount(15_500L), rows[1].fromAmount)
        assertEquals(Amount(7_500L), rows[1].originalFromAmount)
        assertEquals("JPY", rows[1].originalCurrencyName)
    }
}
