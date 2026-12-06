package dev.jmakovicka.fintozzi.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dev.jmakovicka.fintozzi.data.account.AccountTotalCalculator
import dev.jmakovicka.fintozzi.data.account.AccountsTotalResult
import dev.jmakovicka.fintozzi.data.common.EntityFilterUtils
import dev.jmakovicka.fintozzi.data.repository.AccountEditableFields
import dev.jmakovicka.fintozzi.data.repository.AccountRepository
import dev.jmakovicka.fintozzi.data.repository.TransactionDraftForSave
import dev.jmakovicka.fintozzi.data.repository.TransactionRepository
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.AccountType
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import dev.jmakovicka.fintozzi.di.AppModule
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import javax.inject.Inject
import kotlin.time.Instant

@RunWith(AndroidJUnit4::class)
@HiltAndroidTest
@UninstallModules(AppModule::class)
class AccountTest {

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
    lateinit var accountRepository: AccountRepository
    @Inject
    lateinit var transactionRepository: TransactionRepository

    private lateinit var accountIds: Map<String, AccountId>
    private lateinit var currencyIds: Map<String, CurrencyId>
    private lateinit var categoryIds: Map<String, CategoryId>

    private suspend fun assertAccountBalances(vararg expectedBalances: Pair<String, Long>) {
        for ((accountName, expectedBalance) in expectedBalances) {
            val accountId = requireNotNull(accountIds[accountName]) { "Account $accountName not found" }
            assertEquals(Amount(expectedBalance), accountDao.getTotalAmountForAccount(accountId))
        }
    }

    @Before
    fun createDb() = runBlocking {
        hiltRule.inject()

        currencyIds = createCurrencies(
            currencyDao, listOf(
                Currency(
                    title = "Singapore Dollar",
                    name = "SGD",
                    symbol = "S$"
                )
            )
        )

        accountIds = createAccounts(
            accountDao,
            mapOf("Cash1" to "SGD", "Cash2" to "SGD", "Cash3" to "SGD"),
            currencyIds
        )

        categoryIds = createDefaultCategories(categoryDao)
    }

    @After
    @Throws(IOException::class)
    fun closeDb() {
        db.close()
    }

    @Test
    fun `should update account total when credit transaction is added`() = runBlocking {
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(1000)
            )
        )
        assertAccountBalances("Cash1" to 1000)

        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(1234)
            )
        )
        assertAccountBalances("Cash1" to 2234)
    }

    @Test
    fun `should update account total when debit transaction is added`() = runBlocking {
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-1000)
            )
        )
        assertAccountBalances("Cash1" to -1000)

        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-1234)
            )
        )
        assertAccountBalances("Cash1" to -2234)
    }

    @Test
    fun `should update account total when credit transaction is updated with bigger amount`() = runBlocking {
        val transaction1 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(1000)
            )
        )
        assertAccountBalances("Cash1" to 1000)

        val transaction2 = transaction1.copy(fromAmount = Amount(1234))
        transactionDao.upsertTransaction(transaction2)
        assertAccountBalances("Cash1" to 1234)
    }

    @Test
    fun `should update account total when credit transaction is updated with lesser amount`() = runBlocking {
        val transaction1 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(1000)
            )
        )
        assertAccountBalances("Cash1" to 1000)

        val transaction2 = transaction1.copy(fromAmount = Amount(900))
        transactionDao.upsertTransaction(transaction2)
        assertAccountBalances("Cash1" to 900)
    }

    @Test
    fun `should update account total when debit transaction is updated with lesser amount`() = runBlocking {
        val transaction1 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-1000)
            )
        )
        assertAccountBalances("Cash1" to -1000)

        val transaction2 = transaction1.copy(fromAmount = Amount(-900))
        transactionDao.upsertTransaction(transaction2)
        assertAccountBalances("Cash1" to -900)
    }

    @Test
    fun `should update account total when debit transaction is updated with bigger amount`() = runBlocking {
        val transaction1 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-1000)
            )
        )
        assertAccountBalances("Cash1" to -1000)

        val transaction2 = transaction1.copy(fromAmount = Amount(-1920))
        transactionDao.upsertTransaction(transaction2)
        assertAccountBalances("Cash1" to -1920)
    }

    @Test
    fun `should update account total when credit transaction is converted to debit and back`() = runBlocking {
        val transaction1 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(1000)
            )
        )
        assertAccountBalances("Cash1" to 1000)

        val transaction2 = transaction1.copy(fromAmount = Amount(-550))
        transactionDao.upsertTransaction(transaction2)
        assertAccountBalances("Cash1" to -550)

        val transaction3 = transaction1.copy(fromAmount = Amount(226))
        transactionDao.upsertTransaction(transaction3)
        assertAccountBalances("Cash1" to 226)
    }

    @Test
    fun `should update account total when debit transaction is converted to credit and back`() = runBlocking {
        val transaction1 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-1000)
            )
        )
        assertAccountBalances("Cash1" to -1000)

        val transaction2 = transaction1.copy(fromAmount = Amount(245))
        transactionDao.upsertTransaction(transaction2)
        assertAccountBalances("Cash1" to 245)

        val transaction3 = transaction1.copy(fromAmount = Amount(-110))
        transactionDao.upsertTransaction(transaction3)
        assertAccountBalances("Cash1" to -110)
    }

    @Test
    fun `should update account total after mix of debit and credit transactions`() = runBlocking {
        val transaction1 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(1000)
            )
        )
        assertAccountBalances("Cash1" to 1000)

        val transaction2 = transaction1.copy(fromAmount = Amount(900))
        transactionDao.upsertTransaction(transaction2)
        assertAccountBalances("Cash1" to 900)

        val transaction3 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-123)
            )
        )
        assertAccountBalances("Cash1" to 777)

        val transaction4 = transaction3.copy(fromAmount = Amount(-120))
        transactionDao.upsertTransaction(transaction4)
        assertAccountBalances("Cash1" to 780)

        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(100)
            )
        )
        assertAccountBalances("Cash1" to 880)

        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-80)
            )
        )
        assertAccountBalances("Cash1" to 800)
    }

    @Test
    fun `should update account total when transaction is deleted`() = runBlocking {
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(1000)
            )
        )
        assertAccountBalances("Cash1" to 1000)

        val transaction2 =
            transactionDao.insertTransaction(
                Transaction(
                    fromAccountId = accountIds["Cash1"]!!,
                    fromAmount = Amount(1234)
                )
            )
        assertAccountBalances("Cash1" to 2234)

        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-234)
            )
        )
        assertAccountBalances("Cash1" to 2000)

        transactionDao.deleteTransaction(transaction2)
        assertAccountBalances("Cash1" to 766)
    }

    @Test
    fun `should update accounts total when transfer is added`() = runBlocking {
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(1000)
            )
        )
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash2"]!!,
                fromAmount = Amount(2000)
            )
        )
        assertAccountBalances("Cash1" to 1000, "Cash2" to 2000)

        val transaction3 = Transaction(
            fromAccountId = accountIds["Cash1"]!!,
            fromAmount = Amount(-500),
            toAccountId = accountIds["Cash2"]!!,
            toAmount = Amount(400)
        )
        transactionDao.insertTransaction(transaction3)
        assertAccountBalances("Cash1" to 500, "Cash2" to 2400)
    }

    @Test
    fun `should update accounts total when transfer is updated`() = runBlocking {
        val transaction1 = Transaction(fromAccountId = accountIds["Cash1"]!!, fromAmount = Amount(1000))
        transactionDao.insertTransaction(transaction1)
        val transaction2 = Transaction(fromAccountId = accountIds["Cash2"]!!, fromAmount = Amount(2000))
        transactionDao.insertTransaction(transaction2)
        assertAccountBalances("Cash1" to 1000, "Cash2" to 2000)

        val transaction3 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-500),
                toAccountId = accountIds["Cash2"]!!,
                toAmount = Amount(400)
            )
        )
        assertAccountBalances("Cash1" to 500, "Cash2" to 2400)

        val transaction4 = transaction3.copy(fromAmount = Amount(-600), toAmount = Amount(500))
        transactionDao.upsertTransaction(transaction4)
        assertAccountBalances("Cash1" to 400, "Cash2" to 2500)
    }

    @Test
    fun `should update accounts total when transfer is deleted`() = runBlocking {
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(1000)
            )
        )
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash2"]!!,
                fromAmount = Amount(2000)
            )
        )
        assertAccountBalances("Cash1" to 1000, "Cash2" to 2000)

        val transaction3 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-500),
                toAccountId = accountIds["Cash2"]!!,
                toAmount = Amount(400)
            )
        )
        assertAccountBalances("Cash1" to 500, "Cash2" to 2400)

        transactionDao.deleteTransaction(transaction3)
        assertAccountBalances("Cash1" to 1000, "Cash2" to 2000)
    }

    @Test
    fun `should update account total when regular split is added`() = runBlocking {
        val transaction1 = Transaction(fromAccountId = accountIds["Cash1"]!!, fromAmount = Amount(1000))
        transactionDao.insertTransaction(transaction1)
        assertAccountBalances("Cash1" to 1000)

        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-500)
            ),
            listOf(
                Transaction(
                    fromAccountId = accountIds["Cash1"]!!,
                    fromAmount = Amount(-400),
                    categoryId = categoryIds["A1"]
                ),
                Transaction(
                    fromAccountId = accountIds["Cash1"]!!,
                    fromAmount = Amount(-100),
                    categoryId = categoryIds["A2"]
                )
            )
        )

        assertAccountBalances("Cash1" to 500)
    }

    @Test
    fun `should update account total when regular split is updated`() = runBlocking {
        val transaction1 = Transaction(fromAccountId = accountIds["Cash1"]!!, fromAmount = Amount(1000))
        transactionDao.insertTransaction(transaction1)
        assertAccountBalances("Cash1" to 1000)

        val transaction2 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(500)
            ),
            listOf(
                Transaction(
                    fromAccountId = accountIds["Cash1"]!!,
                    fromAmount = Amount(400),
                    categoryId = categoryIds["A1"]
                ),
                Transaction(
                    fromAccountId = accountIds["Cash1"]!!,
                    fromAmount = Amount(100),
                    categoryId = categoryIds["A2"]
                )
            )
        )
        assertAccountBalances("Cash1" to 1500)

        val splits = transactionDao.getSplitsForTransaction(transaction2.id)
        assertEquals(2, splits.size)

        val transaction3 = transaction2.copy(fromAmount = Amount(800))
        val splits3 = listOf(splits[0].copy(fromAmount = Amount(500)), splits[1].copy(fromAmount = Amount(300)))
        transactionDao.upsertTransaction(transaction3, splits3)
        assertAccountBalances("Cash1" to 1800)
    }

    @Test
    fun `should update account total when regular split is deleted`() = runBlocking {
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(1000)
            )
        )
        assertAccountBalances("Cash1" to 1000)

        val transaction2 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(500)
            ),
            listOf(
                Transaction(
                    fromAccountId = accountIds["Cash1"]!!,
                    fromAmount = Amount(400),
                    categoryId = categoryIds["A1"]
                ),
                Transaction(
                    fromAccountId = accountIds["Cash1"]!!,
                    fromAmount = Amount(100),
                    categoryId = categoryIds["A2"]
                )
            )
        )
        assertAccountBalances("Cash1" to 1500)

        transactionDao.deleteTransaction(transaction2)
        assertAccountBalances("Cash1" to 1000)
    }

    @Test
    fun `should update account total when transfer split is added`() = runBlocking {
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(1000)
            )
        )
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash2"]!!,
                fromAmount = Amount(2000)
            )
        )
        assertAccountBalances("Cash1" to 1000, "Cash2" to 2000)

        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-500)
            ),
            listOf(
                Transaction(
                    fromAccountId = accountIds["Cash1"]!!,
                    fromAmount = Amount(-500),
                    toAccountId = accountIds["Cash2"]!!,
                    toAmount = Amount(200),
                )
            )
        )
        assertAccountBalances("Cash1" to 500, "Cash2" to 2200)
    }

    @Test
    fun `should update account total when transfer split is updated`() = runBlocking {
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(1000)
            )
        )
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash2"]!!,
                fromAmount = Amount(2000)
            )
        )
        assertAccountBalances("Cash1" to 1000, "Cash2" to 2000)

        val transaction3 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-500)
            ),
            listOf(
                Transaction(
                    fromAccountId = accountIds["Cash1"]!!,
                    fromAmount = Amount(-500),
                    toAccountId = accountIds["Cash2"]!!,
                    toAmount = Amount(200),
                )
            )
        )
        assertAccountBalances("Cash1" to 500, "Cash2" to 2200)

        val splits = transactionDao.getSplitsForTransaction(transaction3.id)
        assertEquals(1, splits.size)

        val transaction4 = transaction3.copy(fromAmount = Amount(-400))
        val splits4 = listOf(splits[0].copy(fromAmount = Amount(-400), toAmount = Amount(100)))
        transactionDao.upsertTransaction(transaction4, splits4)

        assertAccountBalances("Cash1" to 600, "Cash2" to 2100)
    }

    @Test
    fun `should update account total when transfer split is deleted`() = runBlocking {
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(1000)
            )
        )
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash2"]!!,
                fromAmount = Amount(2000)
            )
        )
        assertAccountBalances("Cash1" to 1000, "Cash2" to 2000)

        val transaction3 = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-500)
            ),
            listOf(
                Transaction(
                    fromAccountId = accountIds["Cash1"]!!,
                    fromAmount = Amount(-500),
                    toAccountId = accountIds["Cash2"]!!,
                    toAmount = Amount(200),
                )
            )
        )
        assertAccountBalances("Cash1" to 500, "Cash2" to 2200)

        transactionDao.deleteTransaction(transaction3)
        assertAccountBalances("Cash1" to 1000, "Cash2" to 2000)
    }

    @Test
    fun `should update account total when transfer split with multiple transfers is added`() = runBlocking {
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(2000)
            )
        )
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash2"]!!,
                fromAmount = Amount(3000)
            )
        )
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash3"]!!,
                fromAmount = Amount(4000)
            )
        )
        assertAccountBalances(
            "Cash1" to 2000,
            "Cash2" to 3000,
            "Cash3" to 4000
        )

        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-1000)
            ),
            listOf(
                Transaction(
                    fromAccountId = accountIds["Cash1"]!!,
                    fromAmount = Amount(-100),
                    toAccountId = accountIds["Cash2"]!!,
                    toAmount = Amount(50),
                ),
                Transaction(
                    fromAccountId = accountIds["Cash1"]!!,
                    fromAmount = Amount(-200),
                    toAccountId = accountIds["Cash2"]!!,
                    toAmount = Amount(60),
                ),
                Transaction(
                    fromAccountId = accountIds["Cash1"]!!,
                    fromAmount = Amount(-300),
                    toAccountId = accountIds["Cash2"]!!,
                    toAmount = Amount(70),
                ),
                Transaction(
                    fromAccountId = accountIds["Cash1"]!!,
                    fromAmount = Amount(-100),
                    toAccountId = accountIds["Cash3"]!!,
                    toAmount = Amount(80),
                ),
                Transaction(
                    fromAccountId = accountIds["Cash1"]!!,
                    fromAmount = Amount(-300),
                    toAccountId = accountIds["Cash3"]!!,
                    toAmount = Amount(90),
                ),
            )
        )
        assertAccountBalances(
            "Cash1" to 1000,
            "Cash2" to 3180,
            "Cash3" to 4170
        )
    }

    @Test
    fun `should not affect account balance for template and scheduled transactions`() = runBlocking {
        val template = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                toAccountId = accountIds["Cash2"]!!,
                fromAmount = Amount(-500),
                toAmount = Amount(500),
                type = TransactionType.TEMPLATE,
                templateName = "Monthly transfer"
            )
        )
        val scheduled = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-1000),
                type = TransactionType.SCHEDULED
            ),
            listOf(
                Transaction(
                    fromAccountId = accountIds["Cash1"]!!,
                    fromAmount = Amount(-600),
                    categoryId = categoryIds["A"]
                ),
                Transaction(
                    fromAccountId = accountIds["Cash1"]!!,
                    fromAmount = Amount(-400),
                    toAccountId = accountIds["Cash2"]!!,
                    toAmount = Amount(400)
                )
            )
        )
        assertAccountBalances("Cash1" to 0, "Cash2" to 0)

        transactionDao.upsertTransaction(template.copy(fromAmount = Amount(-800), toAmount = Amount(800)))
        assertAccountBalances("Cash1" to 0, "Cash2" to 0)

        transactionDao.deleteTransaction(template)
        transactionDao.deleteTransaction(scheduled)
        assertAccountBalances("Cash1" to 0, "Cash2" to 0)
    }

    @Test
    fun `should restore account balance when self-transfer is updated or deleted`() = runBlocking {
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(1000)
            )
        )
        assertAccountBalances("Cash1" to 1000)

        val selfTransfer = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                toAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-500),
                toAmount = Amount(300)
            )
        )
        assertAccountBalances("Cash1" to 800)

        val updated = transactionDao.upsertTransaction(
            selfTransfer.copy(fromAmount = Amount(-400), toAmount = Amount(400))
        )
        assertAccountBalances("Cash1" to 1000)

        transactionDao.deleteTransaction(updated)
        assertAccountBalances("Cash1" to 1000)
    }

    @Test
    fun `should handle split transfer to same account on insert and delete`() = runBlocking {
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(1000)
            )
        )

        val splitParent = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountIds["Cash1"]!!,
                fromAmount = Amount(-500)
            ),
            listOf(
                Transaction(
                    fromAccountId = accountIds["Cash1"]!!,
                    fromAmount = Amount(-300),
                    categoryId = categoryIds["A"]
                ),
                Transaction(
                    fromAccountId = accountIds["Cash1"]!!,
                    fromAmount = Amount(-200),
                    toAccountId = accountIds["Cash1"]!!,
                    toAmount = Amount(200)
                )
            )
        )
        assertAccountBalances("Cash1" to 700)

        transactionDao.deleteTransaction(splitParent)
        assertAccountBalances("Cash1" to 1000)
    }

    @Test
    fun `should close and reopen account preserving balance and totals`() = runBlocking {
        val cash1 = accountIds["Cash1"]!!
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = cash1,
                fromAmount = Amount(2_500L),
                datetime = Instant.fromEpochMilliseconds(1_000L),
            ),
        )
        assertAccountBalances("Cash1" to 2_500L)

        val closeTime = Instant.fromEpochMilliseconds(5_000L)
        assertTrue(accountRepository.setAccountActive(cash1, isActive = false, now = closeTime))

        val closedAccount = accountDao.getById(cash1)!!
        assertFalse(closedAccount.isActive)
        assertEquals(closeTime, closedAccount.updateDatetime)
        assertEquals(Amount(2_500L), closedAccount.totalAmount)
        assertEquals(1, transactionDao.getAll().size)

        val currenciesById = currencyDao.getAll().associateBy { it.id }
        val totalWhileClosed = AccountTotalCalculator.calculateHomeTotal(
            accounts = listOf(closedAccount),
            currencies = currenciesById,
            exchangeRates = emptyList(),
        )
        assertTrue(totalWhileClosed is AccountsTotalResult.Value)
        assertEquals(Amount.ZERO, (totalWhileClosed as AccountsTotalResult.Value).money.amount)

        val reopenTime = Instant.fromEpochMilliseconds(9_000L)
        assertTrue(accountRepository.setAccountActive(cash1, isActive = true, now = reopenTime))

        val reopenedAccount = accountDao.getById(cash1)!!
        assertTrue(reopenedAccount.isActive)
        assertEquals(reopenTime, reopenedAccount.updateDatetime)
        assertEquals(Amount(2_500L), reopenedAccount.totalAmount)
        assertEquals(1, transactionDao.getAll().size)

        val totalAfterReopen = AccountTotalCalculator.calculateHomeTotal(
            accounts = listOf(reopenedAccount),
            currencies = currenciesById,
            exchangeRates = emptyList(),
        )
        assertTrue(totalAfterReopen is AccountsTotalResult.Value)
        assertEquals(Amount(2_500L), (totalAfterReopen as AccountsTotalResult.Value).money.amount)

        assertFalse(accountRepository.setAccountActive(AccountId(999_999L), isActive = false))
    }

    @Test
    fun `should reach exact target balance when updating balance adjustment transaction`() = runBlocking {
        val cash1 = accountIds["Cash1"]!!
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = cash1,
                fromAmount = Amount(10_000L),
                datetime = Instant.fromEpochMilliseconds(1_000L),
            ),
        )
        assertAccountBalances("Cash1" to 10_000L)

        // Adjust balance up from 10_000 to 13_250 (+3_250)
        val current1 = accountDao.getTotalAmountForAccount(cash1)
        val target1 = Amount(13_250L)
        val tx1Id = transactionRepository.saveTransaction(
            TransactionDraftForSave(
                fromAccountId = cash1,
                categoryId = categoryIds["A"],
                note = "Balance check 1",
                fromAmount = target1 - current1,
                datetime = Instant.fromEpochMilliseconds(2_000L),
            ),
        )
        assertAccountBalances("Cash1" to target1.value)
        assertEquals(target1, transactionDao.getAccountRunningBalance(cash1, Instant.fromEpochMilliseconds(2_000L), tx1Id))

        // Adjust balance down into negative from 13_250 to -1_500 (-14_750)
        val current2 = accountDao.getTotalAmountForAccount(cash1)
        val target2 = Amount(-1_500L)
        val tx2Id = transactionRepository.saveTransaction(
            TransactionDraftForSave(
                fromAccountId = cash1,
                note = "Balance check 2",
                fromAmount = target2 - current2,
                datetime = Instant.fromEpochMilliseconds(3_000L),
            ),
        )
        assertAccountBalances("Cash1" to target2.value)
        assertEquals(target2, transactionDao.getAccountRunningBalance(cash1, Instant.fromEpochMilliseconds(3_000L), tx2Id))
    }

    @Test
    fun `should persist descending sort order when reordering accounts and survive account edit`() = runBlocking {
        val cash1 = accountIds["Cash1"]!!
        val cash2 = accountIds["Cash2"]!!
        val cash3 = accountIds["Cash3"]!!
        val reorderTime = Instant.fromEpochMilliseconds(12_000L)

        // Desired custom order: Cash2 -> Cash3 -> Cash1
        val desiredOrder = listOf(cash2, cash3, cash1)
        accountRepository.updateAccountSortOrders(desiredOrder, now = reorderTime)

        val sortedAfterReorder = accountDao.getAll().sortedWith(EntityFilterUtils.ACCOUNT_COMPARATOR)
        assertEquals(desiredOrder, sortedAfterReorder.map { it.id })
        assertEquals(3, accountDao.getById(cash2)!!.sortOrder)
        assertEquals(2, accountDao.getById(cash3)!!.sortOrder)
        assertEquals(1, accountDao.getById(cash1)!!.sortOrder)

        // Editing Cash2's title/note must preserve its persisted sortOrder
        val cash2BeforeEdit = accountDao.getById(cash2)!!
        accountRepository.updateAccount(
            accountId = cash2,
            fields = AccountEditableFields(
                title = "ZZZ Renamed Wallet",
                type = AccountType.CASH,
                currencyId = cash2BeforeEdit.currencyId,
                issuer = null,
                number = null,
                creditLimit = Amount.ZERO,
                note = "Updated note",
                isIncludeIntoTotals = true,
            ),
            now = Instant.fromEpochMilliseconds(13_000L),
        )

        val sortedAfterEdit = accountDao.getAll().sortedWith(EntityFilterUtils.ACCOUNT_COMPARATOR)
        assertEquals(desiredOrder, sortedAfterEdit.map { it.id })
        assertEquals(3, accountDao.getById(cash2)!!.sortOrder)
        assertEquals("ZZZ Renamed Wallet", accountDao.getById(cash2)!!.title)

        // Newly created account starts at sortOrder = 0 and sorts after explicitly ordered accounts
        val newAccountId = accountRepository.createAccount(
            fields = AccountEditableFields(
                title = "AAA New Account",
                type = AccountType.BANK,
                currencyId = cash2BeforeEdit.currencyId,
                issuer = null,
                number = null,
                creditLimit = Amount.ZERO,
                note = null,
                isIncludeIntoTotals = true,
                isIncludeIntoReports = false,
            ),
            openingAmount = Amount.ZERO,
            openingAmountNote = "",
            now = Instant.fromEpochMilliseconds(14_000L),
        )
        val createdAccount = accountDao.getById(newAccountId)!!
        assertEquals(0, createdAccount.sortOrder)
        assertEquals(false, createdAccount.isIncludeIntoReports)
        val sortedAfterCreate = accountDao.getAll().sortedWith(EntityFilterUtils.ACCOUNT_COMPARATOR)
        assertEquals(desiredOrder + newAccountId, sortedAfterCreate.map { it.id })

        // Toggling isIncludeIntoReports via updateAccount persists properly
        accountRepository.updateAccount(
            accountId = newAccountId,
            fields = AccountEditableFields(
                title = createdAccount.title,
                type = createdAccount.type,
                currencyId = createdAccount.currencyId,
                issuer = null,
                number = null,
                creditLimit = Amount.ZERO,
                note = null,
                isIncludeIntoTotals = true,
                isIncludeIntoReports = true,
            ),
            now = Instant.fromEpochMilliseconds(15_000L),
        )
        assertEquals(true, accountDao.getById(newAccountId)!!.isIncludeIntoReports)
    }
}
