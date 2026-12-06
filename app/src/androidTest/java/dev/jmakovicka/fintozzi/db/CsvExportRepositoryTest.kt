package dev.jmakovicka.fintozzi.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dev.jmakovicka.fintozzi.data.blotter.BlotterPeriod
import dev.jmakovicka.fintozzi.data.blotter.PeriodPreset
import dev.jmakovicka.fintozzi.data.csv.CsvParser
import dev.jmakovicka.fintozzi.data.repository.CsvExportRepository
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.PayeeDao
import dev.jmakovicka.fintozzi.db.dao.TagDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.dao.TransactionTagDao
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.Tag
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.db.entities.TransactionTag
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import dev.jmakovicka.fintozzi.di.AppModule
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.StringWriter
import javax.inject.Inject

@RunWith(AndroidJUnit4::class)
@HiltAndroidTest
@UninstallModules(AppModule::class)
class CsvExportRepositoryTest {

    @get:Rule
    var hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var db: MainDatabase

    @Inject
    lateinit var csvExportRepository: CsvExportRepository

    @Inject
    lateinit var accountDao: AccountDao

    @Inject
    lateinit var currencyDao: CurrencyDao

    @Inject
    lateinit var categoryDao: CategoryDao

    @Inject
    lateinit var payeeDao: PayeeDao

    @Inject
    lateinit var tagDao: TagDao

    @Inject
    lateinit var transactionTagDao: TransactionTagDao

    @Inject
    lateinit var transactionDao: TransactionDao

    private val utc = TimeZone.UTC

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun instant(month: Int, day: Int, hour: Int, minute: Int, second: Int = 0) =
        LocalDateTime(LocalDate(2026, month, day), LocalTime(hour, minute, second)).toInstant(utc)

    @Test
    fun `exports regular transactions filtered by period and excludes templates and scheduled`() = runBlocking {
        val epoch = kotlin.time.Instant.fromEpochMilliseconds(0)
        val usdId = CurrencyId(
            currencyDao.insert(Currency(name = "USD", title = "US Dollar", symbol = "$", isDefault = true)),
        )
        val checkingId = AccountId(
            accountDao.insert(Account(title = "Checking", creationDatetime = epoch, currencyId = usdId)),
        )
        val savingsId = AccountId(
            accountDao.insert(Account(title = "Savings", creationDatetime = epoch, currencyId = usdId)),
        )
        val foodId = CategoryId(
            categoryDao.insert(Category(title = "Food", type = CategoryType.EXPENSE)),
        )
        val groceriesId = CategoryId(
            categoryDao.insert(Category(title = "Groceries", parentId = foodId, type = CategoryType.EXPENSE)),
        )
        val payeeId = PayeeId(payeeDao.insert(Payee(title = "Corner Shop")))
        val tagId = TagId(tagDao.insert(Tag(title = "Home")))

        // October regular transaction (outside THIS_MONTH for Nov 2026)
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = checkingId,
                categoryId = groceriesId,
                payeeId = payeeId,
                fromAmount = Amount(-10_00L),
                datetime = instant(10, 31, 23, 59, 59),
                note = "October expense",
                status = TransactionStatus.CLEARED,
            ),
        )

        // November regular transfer
        val transfer = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = checkingId,
                toAccountId = savingsId,
                fromAmount = Amount(-200_00L),
                toAmount = Amount(200_00L),
                datetime = instant(11, 10, 8, 0, 0),
                note = "Monthly save",
                status = TransactionStatus.RECONCILED,
            ),
        )
        transactionTagDao.insertAll(TransactionTag(transfer.id, tagId))

        // November split transaction
        val splitDt = instant(11, 20, 12, 30, 0)
        transactionDao.insertTransaction(
            transaction = Transaction(
                fromAccountId = checkingId,
                fromAmount = Amount(-35_00L),
                datetime = splitDt,
                payeeId = payeeId,
                note = "Receipt",
                status = TransactionStatus.UNRECONCILED,
            ),
            splits = listOf(
                Transaction(
                    fromAccountId = checkingId,
                    categoryId = groceriesId,
                    fromAmount = Amount(-20_00L),
                    datetime = splitDt,
                    note = "Fruit",
                ),
                Transaction(
                    fromAccountId = checkingId,
                    categoryId = foodId,
                    fromAmount = Amount(-15_00L),
                    datetime = splitDt,
                    note = null,
                ),
            ),
        )

        // Template and scheduled transactions in November must never be exported
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = checkingId,
                fromAmount = Amount(-99_00L),
                datetime = instant(11, 15, 10, 0, 0),
                type = TransactionType.TEMPLATE,
                templateName = "Rent",
            ),
        )
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = checkingId,
                fromAmount = Amount(-50_00L),
                datetime = instant(11, 16, 10, 0, 0),
                type = TransactionType.SCHEDULED,
                templateName = "Gym",
            ),
        )

        // 1. Export THIS_MONTH (Nov 2026)
        val novWriter = StringWriter()
        val novSummary = csvExportRepository.exportToWriter(
            writer = novWriter,
            period = BlotterPeriod.Preset(PeriodPreset.THIS_MONTH),
            timeZone = utc,
            today = LocalDate(2026, 11, 25),
        )
        assertEquals(2, novSummary.exportedTransactionsCount)
        assertEquals(4, novSummary.exportedRowsCount)

        val novTable = CsvParser.parseWithHeader(novWriter.toString())
        assertEquals(4, novTable.rows.size)
        // Newest first: split transaction (2026-11-20) -> 2 rows, then transfer (2026-11-10) -> 2 rows
        assertEquals("2026-11-20", novTable.rows[0]["date"])
        assertEquals("-20.00", novTable.rows[0]["amount"])
        assertEquals("Groceries", novTable.rows[0]["category"])
        assertEquals("Food", novTable.rows[0]["parent"])
        assertEquals("Fruit", novTable.rows[0]["note"])

        assertEquals("2026-11-20", novTable.rows[1]["date"])
        assertEquals("-15.00", novTable.rows[1]["amount"])
        assertEquals("Food", novTable.rows[1]["category"])
        assertEquals("Receipt", novTable.rows[1]["note"])

        assertEquals("2026-11-10", novTable.rows[2]["date"])
        assertEquals("Checking", novTable.rows[2]["account"])
        assertEquals("-200.00", novTable.rows[2]["amount"])
        assertEquals("Home", novTable.rows[2]["tags"])

        assertEquals("2026-11-10", novTable.rows[3]["date"])
        assertEquals("Savings", novTable.rows[3]["account"])
        assertEquals("200.00", novTable.rows[3]["amount"])
        assertEquals("Home", novTable.rows[3]["tags"])

        // 2. Export All time (period = null) includes October transaction too
        val allWriter = StringWriter()
        val allSummary = csvExportRepository.exportToWriter(
            writer = allWriter,
            period = null,
            timeZone = utc,
            today = LocalDate(2026, 11, 25),
        )
        assertEquals(3, allSummary.exportedTransactionsCount)
        assertEquals(5, allSummary.exportedRowsCount)

        val allTable = CsvParser.parseWithHeader(allWriter.toString())
        assertEquals("2026-10-31", allTable.rows.last()["date"])
        assertEquals("October expense", allTable.rows.last()["note"])

        // 3. Export Custom range with no matching transactions produces header-only CSV
        val emptyWriter = StringWriter()
        val emptySummary = csvExportRepository.exportToWriter(
            writer = emptyWriter,
            period = BlotterPeriod.Custom(LocalDate(2025, 1, 1), LocalDate(2025, 1, 31)),
            timeZone = utc,
            today = LocalDate(2026, 11, 25),
        )
        assertEquals(0, emptySummary.exportedTransactionsCount)
        assertEquals(0, emptySummary.exportedRowsCount)
        assertEquals(0, CsvParser.parseWithHeader(emptyWriter.toString()).rows.size)
    }
}
