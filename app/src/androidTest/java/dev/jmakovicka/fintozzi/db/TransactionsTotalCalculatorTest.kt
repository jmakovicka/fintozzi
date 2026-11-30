package dev.jmakovicka.fintozzi.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterCriteria
import dev.jmakovicka.fintozzi.data.blotter.BlotterPeriod
import dev.jmakovicka.fintozzi.data.repository.BlotterRepository
import dev.jmakovicka.fintozzi.data.repository.BlotterTotalResult
import dev.jmakovicka.fintozzi.data.totals.CurrencyTotalsBreakdown
import dev.jmakovicka.fintozzi.data.totals.HomeTotalSummary
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.BlotterDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyExchangeRateDao
import dev.jmakovicka.fintozzi.db.dao.RunningBalanceDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRate
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.di.AppModule
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import javax.inject.Inject
import kotlin.math.roundToLong
import kotlin.time.Instant

@RunWith(AndroidJUnit4::class)
@HiltAndroidTest
@UninstallModules(AppModule::class)
class TransactionsTotalCalculatorTest {

    @get:Rule
    var hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var db: MainDatabase
    @Inject
    lateinit var currencyDao: CurrencyDao
    @Inject
    lateinit var accountDao: AccountDao
    @Inject
    lateinit var categoryDao: CategoryDao
    @Inject
    lateinit var transactionDao: TransactionDao
    @Inject
    lateinit var blotterDao: BlotterDao
    @Inject
    lateinit var blotterRepository: BlotterRepository
    @Inject
    lateinit var currencyExchangeRateDao: CurrencyExchangeRateDao
    @Inject
    lateinit var runningBalanceDao: RunningBalanceDao

    private lateinit var accountIds: Map<String, AccountId>
    private lateinit var currencyIds: Map<String, CurrencyId>
    private lateinit var categoryIds: Map<String, CategoryId>

    private val r_c1c2_17th = 0.78592
    private val r_c1c2_18th = 0.78635
    private val r_c1c3_5th = 0.62510
    private val r_c2c3_5th = 0.12453

    private val r_c2c1_17th = 1.0 / r_c1c2_17th
    private val r_c2c1_18th = 1.0 / r_c1c2_18th

    private lateinit var a1t1_09th: Transaction
    private lateinit var a3t1_10th: Transaction
    private lateinit var a1t2_17th: Transaction
    private lateinit var a2t1_17th: Transaction
    private lateinit var a2t2_18th: Transaction
    private lateinit var a1t3_20th: Transaction
    private lateinit var a1t4_22nd: Transaction
    private lateinit var a1t5_23rd: Transaction
    private lateinit var a1t5_23rd_s1: Transaction
    private lateinit var a1t5_23rd_s2: Transaction

    private suspend fun createExchangeRate(
        fromCurrency: String,
        toCurrency: String,
        rate: Double,
        rateDate: LocalDate
    ) {
        val fromCurrencyId =
            requireNotNull(currencyIds[fromCurrency]) { "Currency $fromCurrency not found" }
        val toCurrencyId =
            requireNotNull(currencyIds[toCurrency]) { "Currency $toCurrency not found" }
        currencyExchangeRateDao.insert(
            CurrencyExchangeRate(
                fromCurrencyId = fromCurrencyId,
                toCurrencyId = toCurrencyId,
                rate = rate,
                rateDate = rateDate
            )
        )
    }

    private suspend fun assertFromAccountBalanceForTransaction(
        transaction: Transaction, expectedBalance: Long
    ) {
        assertEquals(
            Amount(expectedBalance), transactionDao.getAccountRunningBalance(
                transaction.fromAccountId, transaction.datetime, transaction.id
            )
        )
    }

    private suspend fun assertToAccountBalanceForTransaction(
        transaction: Transaction, expectedBalance: Long
    ) {
        assertEquals(
            Amount(expectedBalance), transactionDao.getAccountRunningBalance(
                transaction.toAccountId!!, transaction.datetime, transaction.id
            )
        )
    }

    private suspend fun assertAccountFinalBalance(accountId: AccountId, expectedBalance: Long) {
        assertEquals(Amount(expectedBalance), runningBalanceDao.getLastAccountRunningBalance(accountId))
    }

    private suspend fun assertLastTransactionDatetime(accountId: AccountId, expectedDatetime: Instant) {
        assertEquals(
            expectedDatetime,
            accountDao.getLastTransactionDatetimeForAccount(accountId)
        )
    }

    @Before
    fun createDb() = runBlocking {
        hiltRule.inject()

        currencyIds = createCurrencies(
            currencyDao, listOf(
                Currency(
                    title = "Dollar",
                    name = "USD",
                    symbol = "S$",
                    isDefault = true
                ),
                Currency(
                    title = "Euro",
                    name = "EUR",
                    symbol = "€"
                ),
                Currency(
                    title = "Singapore Dollar",
                    name = "SGD",
                    symbol = "S$"
                ),
                Currency(
                    title = "Russian Ruble",
                    name = "RUB",
                    symbol = "₽"
                ),
            )
        )

        accountIds = createAccounts(
            accountDao,
            mapOf("Cash" to "USD", "Bank" to "EUR"),
            currencyIds
        )

        val accountIds2 = accountIds.toMutableMap()

        accountIds2["Cash2"] = AccountId(
            accountDao.insert(
                Account(
                    title = "Cash2",
                    creationDatetime = Instant.parse("2012-01-01T00:00:00Z"),
                    currencyId = currencyIds["USD"]!!,
                    isIncludeIntoTotals = false
                )
            )
        )

        accountIds = accountIds2

        categoryIds = createDefaultCategories(categoryDao)

        createExchangeRate("USD", "EUR", r_c1c2_17th, LocalDate(2012, 1, 17))
        createExchangeRate("USD", "EUR", r_c1c2_18th, LocalDate(2012, 1, 18))
        createExchangeRate("USD", "SGD", r_c1c3_5th, LocalDate(2012, 1, 5))
        createExchangeRate("EUR", "SGD", r_c2c3_5th, LocalDate(2012, 1, 5))

        /*
        a1t1 09 A1 USD -100 (orig: EUR -20)
        a3t1_10th 10 A3 SGD +555
        a1t2_17th 17 A1 USD +100
        a2t1_17th 17 A2 EUR -100
        a2t2_18th 18 A2 EUR -250
        a1t3_20th 20 A1 USD -50 FT
        a2t3 20 A2 EUR +20 TT
        a1t4_22nd 22 A1 USD -450
        a1t5_23rd 23 A1 USD -50      S
             23 A1 USD -150 FT  S
             23 A2 EUR +100 TT  S
         */

        a1t1_09th = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash"]!!,
                fromAmount = Amount(-100),
                datetime = Instant.parse("2012-01-09T12:00:00Z"),
                originalCurrencyId = currencyIds["EUR"]!!,
                originalFromAmount = Amount(-20)
            )
        )

        a3t1_10th = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash2"]!!,
                fromAmount = Amount(555),
                datetime = Instant.parse("2012-01-10T12:00:00Z")
            )
        )

        a1t2_17th = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash"]!!,
                fromAmount = Amount(100),
                datetime = Instant.parse("2012-01-17T13:30:00Z")
            )
        )
        a2t1_17th = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Bank"]!!,
                fromAmount = Amount(-100),
                datetime = Instant.parse("2012-01-17T13:30:00Z")
            )
        )

        a2t2_18th = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Bank"]!!,
                fromAmount = Amount(-250),
                datetime = Instant.parse("2012-01-18T18:40:00Z")
            )
        )

        a1t3_20th = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash"]!!,
                fromAmount = Amount(-50),
                toAccountId = accountIds["Bank"]!!,
                toAmount = Amount(20),
                datetime = Instant.parse("2012-01-20T12:00:00Z")
            )
        )

        a1t4_22nd = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash"]!!,
                fromAmount = Amount(-450),
                datetime = Instant.parse("2012-01-22T00:00:00Z")
            )
        )

        a1t5_23rd = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash"]!!,
                fromAmount = Amount(-200),
                datetime = Instant.parse("2012-01-23T00:00:00Z")
            ), listOf(
                Transaction(
                    fromAccountId = accountIds["Cash"]!!,
                    fromAmount = Amount(-50),
                    categoryId = categoryIds["A1"],
                    datetime = Instant.parse("2012-01-23T00:00:00Z")
                ), Transaction(
                    fromAccountId = accountIds["Cash"]!!,
                    fromAmount = Amount(-150),
                    toAccountId = accountIds["Bank"]!!,
                    toAmount = Amount(100),
                    datetime = Instant.parse("2012-01-23T00:00:00Z")
                )
            )
        )

        val splits = transactionDao.getSplitsForTransaction(a1t5_23rd.id)
        a1t5_23rd_s1 = splits[0]
        a1t5_23rd_s2 = splits[1]
    }

    @After
    @Throws(IOException::class)
    fun closeDb() {
        db.close()
    }

    @Test
    fun `should return error if exchange rate not available`() = runBlocking {
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash"]!!,
                fromAmount = Amount(1),
                datetime = Instant.parse("2012-01-10T00:00:00Z")
            )
        )

        val totalUsd = blotterRepository.getAccountBalance(currencyIds["USD"]!!, accountIds["Cash"]!!)
        val totalSgd = blotterRepository.getAccountBalance(currencyIds["SGD"]!!, accountIds["Cash"]!!)
        // no conversion
        assertEquals(Amount(-699L), totalUsd)
        // all rates are available
        assertEquals(Amount(-436L), totalSgd)

        val totalEur = blotterRepository.getAccountBalance(currencyIds["EUR"]!!, accountIds["Cash"]!!)
        // no rate available on 10th
        assertEquals(null, totalEur)

        val totalRub = blotterRepository.getAccountBalance(currencyIds["RUB"]!!, accountIds["Cash"]!!)
        // no rates at all
        assertEquals(null, totalRub)
    }

    @Test
    fun `should calculate blotter total in home currency`() {
        assertEquals(
            Amount((-100.0 + 100.0 - (1.0 / r_c1c2_17th) * 100.0 - (1.0 / r_c1c2_18th) * 250.0 - 50.0 + 50.0 - 450.0 - 50.0 - 150.0 + 150.0).roundToLong()),
            runBlocking { blotterRepository.getBlotterBalance(currencyIds["USD"]!!) }
        )
        assertEquals(
            Amount(-20L + (r_c1c2_17th * 100).roundToLong() - 100 - 250 - 20 + 20 - (r_c1c2_18th * 450).roundToLong() - (r_c1c2_18th * 50).roundToLong() - 100 + 100),
            runBlocking { blotterRepository.getBlotterBalance(currencyIds["EUR"]!!) }
        )
        assertEquals(
            runBlocking { blotterRepository.getBlotterBalance(currencyIds["USD"]!!) },
            runBlocking { blotterRepository.getBlotterBalanceInHomeCurrency() })
    }

    @Test
    fun `should calculate blotter total in multiple currencies`() {
        val totals = runBlocking {
            blotterRepository.getTransactionsSumByCurrency().associate { it.currencyId to it.total }
        }

        assertEquals(2, totals.size)
        assertEquals(Amount(-700L), totals[currencyIds["USD"]])
        assertEquals(Amount(-230L), totals[currencyIds["EUR"]])
    }

    @Test
    fun `should calculate account total in home currency`() {
        //no conversion
        assertEquals(
            a1t1_09th.fromAmount + a1t2_17th.fromAmount + a1t3_20th.fromAmount + a1t4_22nd.fromAmount + a1t5_23rd.fromAmount,
            runBlocking {
                blotterRepository.getAccountBalance(
                    currencyIds["USD"]!!,
                    accountIds["Cash"]!!
                )
            })

        //note that a1t3_20th is taken from the transfer without conversion
        assertEquals(
            Amount(a1t1_09th.originalFromAmount.value + (r_c1c2_17th * a1t2_17th.fromAmount.value).roundToLong() - a1t3_20th.toAmount.value + (r_c1c2_18th * a1t4_22nd.fromAmount.value).roundToLong() + (r_c1c2_18th * a1t5_23rd.fromAmount.value).roundToLong()),
            runBlocking {
                blotterRepository.getAccountBalance(
                    currencyIds["EUR"]!!,
                    accountIds["Cash"]!!
                )
            })

        //no conversion
        assertEquals(
            a2t1_17th.fromAmount + a2t2_18th.fromAmount + a1t3_20th.toAmount + a1t5_23rd_s2.toAmount,
            runBlocking {
                blotterRepository.getAccountBalance(
                    currencyIds["EUR"]!!,
                    accountIds["Bank"]!!
                )
            }
        )

        //conversion+transfers
        assertEquals(
            Amount((r_c2c1_17th * a2t1_17th.fromAmount.value + r_c2c1_18th * a2t2_18th.fromAmount.value - a1t3_20th.fromAmount.value - a1t5_23rd_s2.fromAmount.value).roundToLong()),
            runBlocking {
                blotterRepository.getAccountBalance(
                    currencyIds["USD"]!!,
                    accountIds["Bank"]!!
                )
            }
        )

        //conversions
        assertEquals(
            Amount((r_c1c3_5th * a1t1_09th.fromAmount.value).roundToLong() + (r_c1c3_5th * a1t2_17th.fromAmount.value).roundToLong() + (r_c1c3_5th * a1t3_20th.fromAmount.value).roundToLong() + (r_c1c3_5th * a1t4_22nd.fromAmount.value).roundToLong() + (r_c1c3_5th * a1t5_23rd.fromAmount.value).roundToLong()),
            runBlocking {
                blotterRepository.getAccountBalance(
                    currencyIds["SGD"]!!,
                    accountIds["Cash"]!!
                )
            }
        )

        assertEquals(
            Amount((r_c2c3_5th * (a2t1_17th.fromAmount + a2t2_18th.fromAmount + a1t3_20th.toAmount + a1t5_23rd_s2.toAmount).value).roundToLong()),
            runBlocking {
                blotterRepository.getAccountBalance(
                    currencyIds["SGD"]!!,
                    accountIds["Bank"]!!
                )
            }
        )
    }

    @Test
    fun `should calculate account total in home currency with big amounts`() = runBlocking {
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash"]!!,
                fromAmount = Amount(45000000000L),
                datetime = Instant.parse("2012-01-10T00:00:00Z")
            )
        )

        //no conversion
        assertEquals(
            Amount(45000000000L + -100L + 100L - 50L - 450L - 50L - 150L),
            blotterRepository.getAccountBalance(
                currencyIds["USD"]!!,
                accountIds["Cash"]!!
            )
        )
    }

    @Test
    fun `filtered blotter total and breakdown sum same-currency rows in SQL and match row-by-row results`() = runBlocking {
        val accounts = accountDao.getAll().associateBy { it.id }
        val currencies = currencyDao.getAll().associateBy { it.id }
        val usdId = currencyIds["USD"]!!
        val eurId = currencyIds["EUR"]!!
        val rubId = currencyIds["RUB"]!!
        val cashId = accountIds["Cash"]!!
        val bankId = accountIds["Bank"]!!
        val today = LocalDate(2012, 1, 31)

        // 1. Global blotter total in home currency (USD): matches getBlotterBalance(USD)
        val expectedGlobalUsd = blotterRepository.getBlotterBalance(usdId)!!
        val actualGlobalUsd = blotterRepository.getFilteredBlotterTotal(
            criteria = BlotterFilterCriteria.EMPTY,
            expandedCategoryIds = emptySet(),
            accounts = accounts,
            currencies = currencies,
            today = today,
        )
        assertEquals(
            BlotterTotalResult.Value(amount = expectedGlobalUsd, currency = currencies[usdId]!!),
            actualGlobalUsd,
        )

        // Verify SQL hybrid split: only Bank's 2 EUR expenses need USD conversion; all USD rows and transfers sum in SQL
        val globalSummary = blotterDao.getFilteredBlotterTotalSummary(
            targetCurrencyId = usdId,
            periodStart = null,
            periodEndExclusive = null,
            accountId = null,
            currencyId = null,
            hasCategoryFilter = false,
            categoryIds = BlotterRepository.SENTINEL_CATEGORY_IDS,
            hasPayeeFilter = false,
            payeeIds = BlotterRepository.SENTINEL_PAYEE_IDS,
            hasTagFilter = false,
            tagIds = BlotterRepository.SENTINEL_TAG_IDS,
            notePattern = null,
            hasStatusFilter = false,
            statuses = BlotterRepository.SENTINEL_STATUSES,
        )
        assertEquals(2, globalSummary.needsConversionCount)

        // 2. Single-account Cash blotter in native currency (USD): pure SQL fast path (0 rows needing conversion)
        val cashSummary = blotterDao.getFilteredBlotterTotalSummary(
            targetCurrencyId = usdId,
            periodStart = null,
            periodEndExclusive = null,
            accountId = cashId,
            currencyId = null,
            hasCategoryFilter = false,
            categoryIds = BlotterRepository.SENTINEL_CATEGORY_IDS,
            hasPayeeFilter = false,
            payeeIds = BlotterRepository.SENTINEL_PAYEE_IDS,
            hasTagFilter = false,
            tagIds = BlotterRepository.SENTINEL_TAG_IDS,
            notePattern = null,
            hasStatusFilter = false,
            statuses = BlotterRepository.SENTINEL_STATUSES,
        )
        assertEquals(0, cashSummary.needsConversionCount)
        assertEquals(
            BlotterTotalResult.Value(
                amount = blotterRepository.getAccountBalance(usdId, cashId)!!,
                currency = currencies[usdId]!!,
            ),
            blotterRepository.getFilteredBlotterTotal(
                criteria = BlotterFilterCriteria(accountId = cashId),
                expandedCategoryIds = emptySet(),
                accounts = accounts,
                currencies = currencies,
                today = today,
            ),
        )

        // 3. Single-account Bank blotter in native currency (EUR): pure SQL fast path (0 rows needing conversion)
        assertEquals(
            BlotterTotalResult.Value(
                amount = blotterRepository.getAccountBalance(eurId, bankId)!!,
                currency = currencies[eurId]!!,
            ),
            blotterRepository.getFilteredBlotterTotal(
                criteria = BlotterFilterCriteria(accountId = bankId),
                expandedCategoryIds = emptySet(),
                accounts = accounts,
                currencies = currencies,
                today = today,
            ),
        )

        // 4. Global totals breakdown matches row-by-row calculation
        val globalBreakdown = blotterRepository.getFilteredBlotterTotalsBreakdown(
            criteria = BlotterFilterCriteria.EMPTY,
            expandedCategoryIds = emptySet(),
            accounts = accounts,
            currencies = currencies,
            today = today,
        )
        val expectedBreakdown = blotterRepository.calculateEntriesTotalsBreakdown(
            entries = blotterDao.getAllTransactionsExcludeSplits(),
            currencies = currencies,
        )
        assertEquals(expectedBreakdown, globalBreakdown)
        assertEquals(
            HomeTotalSummary.Value(amount = expectedGlobalUsd, currency = currencies[usdId]!!),
            globalBreakdown.homeTotal,
        )
        assertEquals(2, globalBreakdown.entries.size)
        assertEquals(Amount(-500L), globalBreakdown.entries.first { it.currency.id == usdId }.amount)
        assertEquals(Amount(-350L), globalBreakdown.entries.first { it.currency.id == eurId }.amount)

        // 5. Empty filter returns BlotterTotalResult.Empty and CurrencyTotalsBreakdown.EMPTY
        val futureFilter = BlotterFilterCriteria(
            period = BlotterPeriod.Custom(LocalDate(2030, 1, 1), LocalDate(2030, 1, 2)),
        )
        assertEquals(
            BlotterTotalResult.Empty,
            blotterRepository.getFilteredBlotterTotal(
                criteria = futureFilter,
                expandedCategoryIds = emptySet(),
                accounts = accounts,
                currencies = currencies,
                today = today,
            ),
        )
        assertEquals(
            CurrencyTotalsBreakdown.EMPTY,
            blotterRepository.getFilteredBlotterTotalsBreakdown(
                criteria = futureFilter,
                expandedCategoryIds = emptySet(),
                accounts = accounts,
                currencies = currencies,
                today = today,
            ),
        )

        // 6. Missing exchange rate surfaces MissingExchangeRate
        val rubAccount = AccountId(
            accountDao.insert(
                Account(
                    title = "Rubles",
                    creationDatetime = Instant.parse("2012-01-01T00:00:00Z"),
                    currencyId = rubId,
                    isIncludeIntoTotals = true,
                ),
            ),
        )
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = rubAccount,
                fromAmount = Amount(-500),
                datetime = Instant.parse("2012-01-19T00:00:00Z"),
            ),
        )
        val updatedAccounts = accountDao.getAll().associateBy { it.id }
        assertEquals(
            BlotterTotalResult.MissingExchangeRate,
            blotterRepository.getFilteredBlotterTotal(
                criteria = BlotterFilterCriteria.EMPTY,
                expandedCategoryIds = emptySet(),
                accounts = updatedAccounts,
                currencies = currencies,
                today = today,
            ),
        )
        val missingBreakdown = blotterRepository.getFilteredBlotterTotalsBreakdown(
            criteria = BlotterFilterCriteria.EMPTY,
            expandedCategoryIds = emptySet(),
            accounts = updatedAccounts,
            currencies = currencies,
            today = today,
        )
        assertEquals(
            HomeTotalSummary.MissingExchangeRates(
                homeCurrency = currencies[usdId]!!,
                missingCurrencies = listOf(currencies[rubId]!!),
            ),
            missingBreakdown.homeTotal,
        )
    }

}
