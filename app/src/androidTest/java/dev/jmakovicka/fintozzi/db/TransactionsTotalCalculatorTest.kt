package dev.jmakovicka.fintozzi.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.BlotterDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyExchangeRateDao
import dev.jmakovicka.fintozzi.db.dao.RunningBalanceDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.entities.AccountEntity
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CurrencyEntity
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRateEntity
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.TransactionEntity
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import kotlin.math.roundToLong
import kotlin.time.Instant

@RunWith(AndroidJUnit4::class)
class TransactionsTotalCalculatorTest {
    private lateinit var currencyDao: CurrencyDao
    private lateinit var accountDao: AccountDao
    private lateinit var categoryDao: CategoryDao
    private lateinit var transactionDao: TransactionDao
    private lateinit var blotterDao: BlotterDao
    private lateinit var currencyExchangeRateDao: CurrencyExchangeRateDao
    private lateinit var runningBalanceDao: RunningBalanceDao

    private lateinit var db: MainDatabase

    private lateinit var accountIds: Map<String, AccountId>
    private lateinit var currencyIds: Map<String, CurrencyId>
    private lateinit var categoryIds: Map<String, CategoryId>

    private val r_c1c2_17th = 0.78592f
    private val r_c1c2_18th = 0.78635f
    private val r_c1c3_5th = 0.62510f
    private val r_c2c3_5th = 0.12453f

    private val r_c2c1_17th = 1f / r_c1c2_17th
    private val r_c2c1_18th = 1f / r_c1c2_18th

    private lateinit var a1t1_09th: TransactionEntity
    private lateinit var a3t1_10th: TransactionEntity
    private lateinit var a1t2_17th: TransactionEntity
    private lateinit var a2t1_17th: TransactionEntity
    private lateinit var a2t2_18th: TransactionEntity
    private lateinit var a1t3_20th: TransactionEntity
    private lateinit var a1t4_22nd: TransactionEntity
    private lateinit var a1t5_23rd: TransactionEntity
    private lateinit var a1t5_23rd_s1: TransactionEntity
    private lateinit var a1t5_23rd_s2: TransactionEntity

    private fun createExchangeRate(
        fromCurrency: String,
        toCurrency: String,
        rate: Float,
        rateDate: LocalDate
    ) {
        val fromCurrencyId =
            requireNotNull(currencyIds[fromCurrency], { "Currency $fromCurrency not found" })
        val toCurrencyId =
            requireNotNull(currencyIds[toCurrency], { "Currency $toCurrency not found" })
        currencyExchangeRateDao.insert(
            CurrencyExchangeRateEntity(
                fromCurrencyId = fromCurrencyId,
                toCurrencyId = toCurrencyId,
                rate = rate,
                rateDate = rateDate
            )
        )
    }

    private fun assertFromAccountBalanceForTransaction(
        transaction: TransactionEntity, expectedBalance: Long
    ) {
        assertEquals(
            expectedBalance, transactionDao.getAccountRunningBalance(
                transaction.fromAccountId, transaction.datetime, transaction.id
            )
        )
    }

    private fun assertToAccountBalanceForTransaction(
        transaction: TransactionEntity, expectedBalance: Long
    ) {
        assertEquals(
            expectedBalance, transactionDao.getAccountRunningBalance(
                transaction.toAccountId!!, transaction.datetime, transaction.id
            )
        )
    }

    private fun assertAccountFinalBalance(accountId: AccountId, expectedBalance: Long) {
        assertEquals(expectedBalance, runningBalanceDao.getLastAccountRunningBalance(accountId))
    }

    private fun assertLastTransactionDatetime(accountId: AccountId, expectedDatetime: Instant) {
        assertEquals(
            expectedDatetime,
            accountDao.getLastTransactionDatetimeForAccount(accountId)
        )
    }

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        db = Room.inMemoryDatabaseBuilder(
            context, MainDatabase::class.java
        ).build()
        accountDao = db.accountDao()
        currencyDao = db.currencyDao()
        categoryDao = db.categoryDao()
        transactionDao = db.transactionDao()
        currencyExchangeRateDao = db.currencyExchangeRateDao()
        blotterDao = db.blotterDao()

        currencyIds = createCurrencies(
            currencyDao, listOf(
                CurrencyEntity(
                    title = "Dollar",
                    name = "USD",
                    symbol = "S$",
                    isDefault = true
                ),
                CurrencyEntity(
                    title = "Euro",
                    name = "EUR",
                    symbol = "€"
                ),
                CurrencyEntity(
                    title = "Singapore Dollar",
                    name = "SGD",
                    symbol = "S$"
                ),
                CurrencyEntity(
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
                AccountEntity(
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
            TransactionEntity(
                fromAccountId = accountIds["Cash"]!!,
                fromAmount = -100,
                datetime = Instant.parse("2012-01-09T12:00:00Z"),
                originalCurrencyId = currencyIds["EUR"]!!,
                originalFromAmount = -20
            )
        )

        a3t1_10th = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountIds["Cash2"]!!,
                fromAmount = 555,
                datetime = Instant.parse("2012-01-10T12:00:00Z")
            )
        )

        a1t2_17th = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountIds["Cash"]!!,
                fromAmount = 100,
                datetime = Instant.parse("2012-01-17T13:30:00Z")
            )
        )
        a2t1_17th = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountIds["Bank"]!!,
                fromAmount = -100,
                datetime = Instant.parse("2012-01-17T13:30:00Z")
            )
        )

        a2t2_18th = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountIds["Bank"]!!,
                fromAmount = -250,
                datetime = Instant.parse("2012-01-18T18:40:00Z")
            )
        )

        a1t3_20th = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountIds["Cash"]!!,
                fromAmount = -50,
                toAccountId = accountIds["Bank"]!!,
                toAmount = 20,
                datetime = Instant.parse("2012-01-20T12:00:00Z")
            )
        )

        a1t4_22nd = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountIds["Cash"]!!,
                fromAmount = -450,
                datetime = Instant.parse("2012-01-22T00:00:00Z")
            )
        )

        a1t5_23rd = transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountIds["Cash"]!!,
                fromAmount = -200,
                datetime = Instant.parse("2012-01-23T00:00:00Z")
            ), listOf(
                TransactionEntity(
                    fromAccountId = accountIds["Cash"]!!,
                    fromAmount = -50,
                    categoryId = categoryIds["A1"],
                    datetime = Instant.parse("2012-01-23T00:00:00Z")
                ), TransactionEntity(
                    fromAccountId = accountIds["Cash"]!!,
                    fromAmount = -150,
                    toAccountId = accountIds["Bank"]!!,
                    toAmount = 100,
                    datetime = Instant.parse("2012-01-23T00:00:00Z")
                )
            )
        )

        val splits = transactionDao.getSplitsForTransaction(a1t5_23rd.id)
        a1t5_23rd_s1 = splits.get(0)
        a1t5_23rd_s2 = splits.get(1)
    }

    @After
    @Throws(IOException::class)
    fun closeDb() {
        db.close()
    }

    @Test
    fun `should return error if exchange rate not available`() {
        transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountIds["Cash"]!!,
                fromAmount = 1,
                datetime = Instant.parse("2012-01-10T00:00:00Z")
            )
        )

        val totalUsd = runBlocking {
            blotterDao.getAccountBalance(currencyIds["USD"]!!, accountIds["Cash"]!!)
        }
        val totalSgd = runBlocking {
            blotterDao.getAccountBalance(currencyIds["SGD"]!!, accountIds["Cash"]!!)
        }
        // no conversion
        assertEquals(-699L, totalUsd)
        // all rates are available
        assertEquals(-436L, totalSgd)

        val totalEur = runBlocking {
            blotterDao.getAccountBalance(currencyIds["EUR"]!!, accountIds["Cash"]!!)
        }
        // no rate available on 10th
        assertEquals(null, totalEur)

        val totalRub = runBlocking {
            blotterDao.getAccountBalance(currencyIds["RUB"]!!, accountIds["Cash"]!!)
        }
        // no rates at all
        assertEquals(null, totalRub)
    }

    @Test
    fun `should calculate blotter total in home currency`() {
        assertEquals(
            (-100f + 100f - (1f / r_c1c2_17th) * 100f - (1f / r_c1c2_18th) * 250f - 50f + 50f - 450f - 50f - 150f + 150f).roundToLong(),
            runBlocking { blotterDao.getBlotterBalance(currencyIds["USD"]!!) }
        )
        assertEquals(
            -20L + (r_c1c2_17th * 100).roundToLong() - 100 - 250 - 20 + 20 - (r_c1c2_18th * 450).roundToLong() - (r_c1c2_18th * 50).roundToLong() - 100 + 100,
            runBlocking { blotterDao.getBlotterBalance(currencyIds["EUR"]!!) }
        )
        assertEquals(
            runBlocking { blotterDao.getBlotterBalance(currencyIds["USD"]!!) },
            runBlocking { blotterDao.getBlotterBalanceInHomeCurrency() })
    }

    @Test
    fun `should calculate blotter total in multiple currencies`() {
        val totals = runBlocking {
            blotterDao.getTransactionsSumByCurrency().associate { it.currencyId to it.total }
        }

        assertEquals(2, totals.size)
        assertEquals(-700L, totals[currencyIds["USD"]])
        assertEquals(-230L, totals[currencyIds["EUR"]])
    }

    @Test
    fun `should calculate account total in home currency`() {
        //no conversion
        assertEquals(
            a1t1_09th.fromAmount + a1t2_17th.fromAmount + a1t3_20th.fromAmount + a1t4_22nd.fromAmount + a1t5_23rd.fromAmount,
            runBlocking {
                blotterDao.getAccountBalance(
                    currencyIds["USD"]!!,
                    accountIds["Cash"]!!
                )
            })

        //note that a1t3_20th is taken from the transfer without conversion
        assertEquals(
            a1t1_09th.originalFromAmount + (r_c1c2_17th * a1t2_17th.fromAmount).roundToLong() - a1t3_20th.toAmount + (r_c1c2_18th * a1t4_22nd.fromAmount).roundToLong() + (r_c1c2_18th * a1t5_23rd.fromAmount).roundToLong(),
            runBlocking {
                blotterDao.getAccountBalance(
                    currencyIds["EUR"]!!,
                    accountIds["Cash"]!!
                )
            })

        //no conversion
        assertEquals(
            a2t1_17th.fromAmount + a2t2_18th.fromAmount + a1t3_20th.toAmount + a1t5_23rd_s2.toAmount,
            runBlocking {
                blotterDao.getAccountBalance(
                    currencyIds["EUR"]!!,
                    accountIds["Bank"]!!
                )
            }
        )

        //conversion+transfers
        assertEquals(
            (r_c2c1_17th * a2t1_17th.fromAmount + r_c2c1_18th * a2t2_18th.fromAmount - a1t3_20th.fromAmount - a1t5_23rd_s2.fromAmount).roundToLong(),
            runBlocking {
                blotterDao.getAccountBalance(
                    currencyIds["USD"]!!,
                    accountIds["Bank"]!!
                )
            }
        )

        //conversions
        assertEquals(
            (r_c1c3_5th * a1t1_09th.fromAmount).roundToLong() + (r_c1c3_5th * a1t2_17th.fromAmount).roundToLong() + (r_c1c3_5th * a1t3_20th.fromAmount).roundToLong() + (r_c1c3_5th * a1t4_22nd.fromAmount).roundToLong() + (r_c1c3_5th * a1t5_23rd.fromAmount).roundToLong(),
            runBlocking {
                blotterDao.getAccountBalance(
                    currencyIds["SGD"]!!,
                    accountIds["Cash"]!!
                )
            }
        )

        assertEquals(
            (r_c2c3_5th * (a2t1_17th.fromAmount + a2t2_18th.fromAmount + a1t3_20th.toAmount + a1t5_23rd_s2.toAmount)).roundToLong(),
            runBlocking {
                blotterDao.getAccountBalance(
                    currencyIds["SGD"]!!,
                    accountIds["Bank"]!!
                )
            }
        )
    }

    @Test
    fun `should calculate account total in home currency with big amounts`() {
        transactionDao.insertTransaction(
            TransactionEntity(
                fromAccountId = accountIds["Cash"]!!,
                fromAmount = 45000000000L,
                datetime = Instant.parse("2012-01-10T00:00:00Z")
            )
        )

        //no conversion
        assertEquals(
            45000000000L + -100L + 100L - 50L - 450L - 50L - 150L,
            runBlocking {
                blotterDao.getAccountBalance(
                    currencyIds["USD"]!!,
                    accountIds["Cash"]!!
                )
            }
        )
    }

}
