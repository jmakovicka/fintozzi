package dev.jmakovicka.fintozzi.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dev.jmakovicka.fintozzi.data.currency.CurrencyEditableFields
import dev.jmakovicka.fintozzi.data.currency.CurrencyPreset
import dev.jmakovicka.fintozzi.data.currency.CurrencySeparator
import dev.jmakovicka.fintozzi.data.repository.CurrencyDeleteResult
import dev.jmakovicka.fintozzi.data.repository.CurrencyRepository
import dev.jmakovicka.fintozzi.data.repository.CurrencyUpdateResult
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.BudgetDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyExchangeRateDao
import dev.jmakovicka.fintozzi.db.dao.RunningBalanceDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Budget
import dev.jmakovicka.fintozzi.db.entities.BudgetId
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRate
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.SymbolFormat
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.sumOfAmount
import dev.jmakovicka.fintozzi.di.AppModule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import javax.inject.Inject
import kotlin.time.Instant

@RunWith(AndroidJUnit4::class)
@HiltAndroidTest
@UninstallModules(AppModule::class)
class CurrencyRepositoryTest {

    @get:Rule
    var hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var db: MainDatabase

    @Inject
    lateinit var currencyRepository: CurrencyRepository

    @Inject
    lateinit var currencyDao: CurrencyDao

    @Inject
    lateinit var currencyExchangeRateDao: CurrencyExchangeRateDao

    @Inject
    lateinit var accountDao: AccountDao

    @Inject
    lateinit var transactionDao: TransactionDao

    @Inject
    lateinit var budgetDao: BudgetDao

    @Inject
    lateinit var runningBalanceDao: RunningBalanceDao

    private val t0 = Instant.fromEpochMilliseconds(1_700_000_000_000L)

    @Before
    fun setup() {
        hiltRule.inject()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `first currency becomes default and make default transfers flag`() = runBlocking {
        val czkId = currencyRepository.createFromPreset(
            CurrencyPreset(
                code = "CZK",
                title = "Czech koruna",
                symbol = "Kč",
                decimals = 2,
                decimalSeparator = CurrencySeparator.COMMA,
                groupSeparator = CurrencySeparator.SPACE,
                symbolFormat = SymbolFormat.RIGHT_SPACE,
            ),
            now = t0,
        )
        val eurId = currencyRepository.createFromPreset(
            CurrencyPreset(
                code = "EUR",
                title = "Euro",
                symbol = "€",
                decimals = 2,
                decimalSeparator = CurrencySeparator.COMMA,
                groupSeparator = CurrencySeparator.SPACE,
                symbolFormat = SymbolFormat.RIGHT_SPACE,
            ),
            now = t0,
        )
        val audId = currencyRepository.createCurrency(
            CurrencyEditableFields(
                title = "Australian dollar",
                code = "aud",
                symbol = "A$",
                decimals = 2,
                decimalSeparator = CurrencySeparator.PERIOD,
                groupSeparator = CurrencySeparator.COMMA,
                symbolFormat = SymbolFormat.LEFT,
                isDefault = false,
            ),
            now = t0,
        )

        val initial = currencyRepository.observeAllOrdered().first()
        assertEquals(listOf(czkId, audId, eurId), initial.map { it.id })
        assertTrue(initial[0].isDefault)
        assertFalse(initial[1].isDefault)
        assertFalse(initial[2].isDefault)
        assertEquals("AUD", initial[1].name)

        currencyRepository.makeDefault(eurId, now = t0)
        val afterDefaultChange = currencyRepository.observeAllOrdered().first()
        assertEquals(listOf(eurId, audId, czkId), afterDefaultChange.map { it.id })
        assertTrue(afterDefaultChange.first { it.id == eurId }.isDefault)
        assertFalse(afterDefaultChange.first { it.id == czkId }.isDefault)
    }

    @Test
    fun `update currency preserves metadata and can switch default`() = runBlocking {
        val id1 = currencyRepository.createCurrency(
            CurrencyEditableFields(
                title = "Euro",
                code = "EUR",
                symbol = "€",
                decimals = 2,
                decimalSeparator = CurrencySeparator.COMMA,
                groupSeparator = CurrencySeparator.SPACE,
                symbolFormat = SymbolFormat.RIGHT_SPACE,
                isDefault = true,
            ),
            now = t0,
        )
        val id2 = currencyRepository.createCurrency(
            CurrencyEditableFields(
                title = "Dollar",
                code = "USD",
                symbol = "$",
                decimals = 2,
                decimalSeparator = CurrencySeparator.PERIOD,
                groupSeparator = CurrencySeparator.COMMA,
                symbolFormat = SymbolFormat.LEFT,
                isDefault = false,
            ),
            now = t0,
        )

        currencyRepository.updateCurrency(
            currencyId = id2,
            fields = CurrencyEditableFields(
                title = "US Dollar",
                code = "usd",
                symbol = "US$",
                decimals = 0,
                decimalSeparator = CurrencySeparator.PERIOD,
                groupSeparator = CurrencySeparator.NONE,
                symbolFormat = SymbolFormat.LEFT_SPACE,
                isDefault = true,
            ),
            now = t0,
        )

        val updated = currencyRepository.getCurrency(id2)!!
        assertEquals("US Dollar", updated.title)
        assertEquals("USD", updated.name)
        assertEquals("US$", updated.symbol)
        assertEquals(0, updated.decimals)
        assertEquals("''", updated.groupSeparator)
        assertEquals(SymbolFormat.LEFT_SPACE, updated.symbolFormat)
        assertTrue(updated.isDefault)
        assertFalse(currencyRepository.getCurrency(id1)!!.isDefault)
    }

    @Test
    fun `delete currency deletes unused and blocks when referenced`() = runBlocking {
        val eurId = currencyRepository.createCurrency(
            CurrencyEditableFields(
                title = "Euro",
                code = "EUR",
                symbol = "€",
                decimals = 2,
                decimalSeparator = CurrencySeparator.COMMA,
                groupSeparator = CurrencySeparator.SPACE,
                symbolFormat = SymbolFormat.RIGHT_SPACE,
                isDefault = true,
            ),
            now = t0,
        )
        val usdId = currencyRepository.createCurrency(
            CurrencyEditableFields(
                title = "US Dollar",
                code = "USD",
                symbol = "$",
                decimals = 2,
                decimalSeparator = CurrencySeparator.PERIOD,
                groupSeparator = CurrencySeparator.COMMA,
                symbolFormat = SymbolFormat.LEFT,
                isDefault = false,
            ),
            now = t0,
        )
        val gbpId = currencyRepository.createCurrency(
            CurrencyEditableFields(
                title = "Pound",
                code = "GBP",
                symbol = "£",
                decimals = 2,
                decimalSeparator = CurrencySeparator.PERIOD,
                groupSeparator = CurrencySeparator.COMMA,
                symbolFormat = SymbolFormat.LEFT,
                isDefault = false,
            ),
            now = t0,
        )
        val chfId = currencyRepository.createCurrency(
            CurrencyEditableFields(
                title = "Swiss Franc",
                code = "CHF",
                symbol = "CHF",
                decimals = 2,
                decimalSeparator = CurrencySeparator.PERIOD,
                groupSeparator = CurrencySeparator.SPACE,
                symbolFormat = SymbolFormat.LEFT_SPACE,
                isDefault = false,
            ),
            now = t0,
        )

        // Exchange rate alone should NOT block deletion (cascades cleanly)
        currencyExchangeRateDao.insert(
            CurrencyExchangeRate(
                fromCurrencyId = chfId,
                toCurrencyId = eurId,
                rateDate = LocalDate(2026, 1, 1),
                rate = 1.05,
            ),
        )
        assertEquals(CurrencyDeleteResult.DELETED, currencyRepository.deleteCurrency(chfId))
        assertNull(currencyRepository.getCurrency(chfId))

        // Account blocks deletion (and account is NOT cascade-deleted)
        val accountId = AccountId(
            accountDao.insert(
                Account(
                    title = "Main EUR",
                    creationDatetime = t0,
                    currencyId = eurId,
                ),
            ),
        )
        assertEquals(CurrencyDeleteResult.IN_USE, currencyRepository.deleteCurrency(eurId))
        assertNotNull(currencyRepository.getCurrency(eurId))
        assertNotNull(accountDao.getById(accountId))

        // Transaction originalCurrencyId blocks deletion
        transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountId,
                fromAmount = Amount(-1000L),
                originalFromAmount = Amount(-1100L),
                originalCurrencyId = usdId,
                datetime = t0,
            ),
        )
        assertEquals(CurrencyDeleteResult.IN_USE, currencyRepository.deleteCurrency(usdId))
        assertNotNull(currencyRepository.getCurrency(usdId))

        // Budget currencyId blocks deletion
        budgetDao.insert(
            Budget(
                title = "GBP Budget",
                currencyId = gbpId,
                budgetCurrencyId = gbpId,
                amount = Amount(50_000L),
                recur = "2026-01-01~MONTHLY~0~INDEFINITELY~null",
            ),
        )
        assertEquals(CurrencyDeleteResult.IN_USE, currencyRepository.deleteCurrency(gbpId))
        assertNotNull(currencyRepository.getCurrency(gbpId))
    }

    @Test
    fun `updating or deleting default currency preserves default invariant`() = runBlocking {
        val czkId = currencyRepository.createCurrency(
            CurrencyEditableFields(
                title = "Czech Koruna",
                code = "CZK",
                symbol = "Kč",
                decimals = 2,
                decimalSeparator = CurrencySeparator.COMMA,
                groupSeparator = CurrencySeparator.SPACE,
                symbolFormat = SymbolFormat.RIGHT_SPACE,
                isDefault = true,
            ),
            now = t0,
        )
        val eurId = currencyRepository.createCurrency(
            CurrencyEditableFields(
                title = "Euro",
                code = "EUR",
                symbol = "€",
                decimals = 2,
                decimalSeparator = CurrencySeparator.COMMA,
                groupSeparator = CurrencySeparator.SPACE,
                symbolFormat = SymbolFormat.RIGHT_SPACE,
                isDefault = false,
            ),
            now = t0,
        )

        // Trying to unset isDefault on the current default keeps it default.
        currencyRepository.updateCurrency(
            currencyId = czkId,
            fields = CurrencyEditableFields(
                title = "Czech koruna",
                code = "CZK",
                symbol = "Kč",
                decimals = 2,
                decimalSeparator = CurrencySeparator.COMMA,
                groupSeparator = CurrencySeparator.SPACE,
                symbolFormat = SymbolFormat.RIGHT_SPACE,
                isDefault = false,
            ),
            now = t0,
        )
        assertTrue(currencyRepository.getCurrency(czkId)!!.isDefault)

        // Deleting an unused default currency promotes another remaining currency to default.
        assertEquals(CurrencyDeleteResult.DELETED, currencyRepository.deleteCurrency(czkId, now = t0))
        assertNull(currencyRepository.getCurrency(czkId))
        assertTrue(currencyRepository.getCurrency(eurId)!!.isDefault)
    }

    @Test
    fun `updating currency decimals atomically rescales amounts and rebuilds balances`() = runBlocking {
        val kwdFields = CurrencyEditableFields(
            title = "Kuwaiti Dinar",
            code = "KWD",
            symbol = "KD",
            decimals = 2,
            decimalSeparator = CurrencySeparator.PERIOD,
            groupSeparator = CurrencySeparator.COMMA,
            symbolFormat = SymbolFormat.RIGHT_SPACE,
            isDefault = true,
        )
        val kwdId = currencyRepository.createCurrency(kwdFields, now = t0)
        val usdId = currencyRepository.createCurrency(
            CurrencyEditableFields(
                title = "US Dollar",
                code = "USD",
                symbol = "$",
                decimals = 2,
                decimalSeparator = CurrencySeparator.PERIOD,
                groupSeparator = CurrencySeparator.COMMA,
                symbolFormat = SymbolFormat.LEFT,
                isDefault = false,
            ),
            now = t0,
        )

        val kwdCheckingId = AccountId(
            accountDao.insert(
                Account(
                    title = "KWD Checking",
                    creationDatetime = t0,
                    currencyId = kwdId,
                    totalLimit = Amount(50_000L), // 500.00 KD
                ),
            ),
        )
        val usdWalletId = AccountId(
            accountDao.insert(
                Account(
                    title = "USD Wallet",
                    creationDatetime = t0,
                    currencyId = usdId,
                    totalLimit = Amount(10_000L),
                ),
            ),
        )

        val t1 = Instant.fromEpochMilliseconds(t0.toEpochMilliseconds() + 1_000L)
        val t2 = Instant.fromEpochMilliseconds(t0.toEpochMilliseconds() + 2_000L)

        // Deposit 100.00 KD
        val deposit = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = kwdCheckingId,
                fromAmount = Amount(10_000L),
                datetime = t0,
            ),
        )
        // Split expense -1.00 KD (-0.34, -0.33, -0.33)
        val splitParent = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = kwdCheckingId,
                fromAmount = Amount(-100L),
                datetime = t1,
                isSplitParent = true,
            ),
            splits = listOf(
                Transaction(fromAccountId = kwdCheckingId, fromAmount = Amount(-34L), datetime = t1),
                Transaction(fromAccountId = kwdCheckingId, fromAmount = Amount(-33L), datetime = t1),
                Transaction(fromAccountId = kwdCheckingId, fromAmount = Amount(-33L), datetime = t1),
            ),
        )
        // USD expense with original currency KWD (-12.50 KD)
        val usdTx = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = usdWalletId,
                fromAmount = Amount(-4_000L),
                originalCurrencyId = kwdId,
                originalFromAmount = Amount(-1_250L),
                datetime = t2,
            ),
        )
        val kwdBudgetId = BudgetId(
            budgetDao.insert(
                Budget(
                    title = "KWD Monthly",
                    budgetCurrencyId = kwdId,
                    amount = Amount(20_000L),
                    recur = "2026-01-01~MONTHLY~0~INDEFINITELY~null",
                ),
            ),
        )

        // 1. Upscale KWD from 2 -> 3 decimals
        val upscaleResult = currencyRepository.updateCurrency(
            currencyId = kwdId,
            fields = kwdFields.copy(decimals = 3),
            now = t1,
        )
        assertEquals(CurrencyUpdateResult.UPDATED, upscaleResult)
        assertEquals(3, currencyRepository.getCurrency(kwdId)!!.decimals)
        assertEquals(Amount(500_000L), accountDao.getById(kwdCheckingId)!!.totalLimit)
        assertEquals(Amount(99_000L), accountDao.getById(kwdCheckingId)!!.totalAmount) // (10000 - 100) * 10
        assertEquals(Amount(100_000L), transactionDao.getTransaction(deposit.id)!!.fromAmount)
        assertEquals(Amount(-1_000L), transactionDao.getTransaction(splitParent.id)!!.fromAmount)
        assertEquals(
            Amount(-1_000L),
            transactionDao.getSplitsForTransaction(splitParent.id).sumOfAmount { it.fromAmount },
        )
        assertEquals(Amount(-4_000L), transactionDao.getTransaction(usdTx.id)!!.fromAmount)
        assertEquals(Amount(-12_500L), transactionDao.getTransaction(usdTx.id)!!.originalFromAmount)
        assertEquals(Amount(200_000L), budgetDao.getById(kwdBudgetId)!!.amount)
        val tAfter = Instant.fromEpochMilliseconds(t2.toEpochMilliseconds() + 1_000L)
        assertEquals(
            listOf(Amount(100_000L), Amount(99_000L)),
            runningBalanceDao.getForAccountOrderedUpTo(kwdCheckingId, tAfter).map { it.balance },
        )

        // 2. Downscale KWD from 3 -> 0 decimals (verifies split reconciliation and running balance rebuild)
        val downscaleResult = currencyRepository.updateCurrency(
            currencyId = kwdId,
            fields = kwdFields.copy(decimals = 0),
            now = t2,
        )
        assertEquals(CurrencyUpdateResult.UPDATED, downscaleResult)
        assertEquals(0, currencyRepository.getCurrency(kwdId)!!.decimals)
        assertEquals(Amount(500L), accountDao.getById(kwdCheckingId)!!.totalLimit)
        assertEquals(Amount(99L), accountDao.getById(kwdCheckingId)!!.totalAmount)
        assertEquals(Amount(100L), transactionDao.getTransaction(deposit.id)!!.fromAmount)
        val downscaledParent = transactionDao.getTransaction(splitParent.id)!!
        val downscaledSplits = transactionDao.getSplitsForTransaction(splitParent.id)
        assertEquals(Amount(-1L), downscaledParent.fromAmount)
        assertEquals(downscaledParent.fromAmount, downscaledSplits.sumOfAmount { it.fromAmount })
        assertEquals(Amount(-13L), transactionDao.getTransaction(usdTx.id)!!.originalFromAmount) // -12.500 -> -13
        assertEquals(Amount(200L), budgetDao.getById(kwdBudgetId)!!.amount)
        assertEquals(
            listOf(Amount(100L), Amount(99L)),
            runningBalanceDao.getForAccountOrderedUpTo(kwdCheckingId, tAfter).map { it.balance },
        )
    }

    @Test
    fun `updating currency decimals returns overflow without mutating database`() = runBlocking {
        val fields = CurrencyEditableFields(
            title = "Test Coin",
            code = "TST",
            symbol = "T",
            decimals = 2,
            decimalSeparator = CurrencySeparator.PERIOD,
            groupSeparator = CurrencySeparator.COMMA,
            symbolFormat = SymbolFormat.RIGHT_SPACE,
            isDefault = true,
        )
        val currencyId = currencyRepository.createCurrency(fields, now = t0)
        val accountId = AccountId(
            accountDao.insert(
                Account(
                    title = "Vault",
                    creationDatetime = t0,
                    currencyId = currencyId,
                ),
            ),
        )
        val hugeAmount = Amount(Long.MAX_VALUE / 2)
        val tx = transactionDao.insertTransaction(
            Transaction(
                fromAccountId = accountId,
                fromAmount = hugeAmount,
                datetime = t0,
            ),
        )

        val result = currencyRepository.updateCurrency(
            currencyId = currencyId,
            fields = fields.copy(decimals = 3),
            now = t0,
        )
        assertEquals(CurrencyUpdateResult.OVERFLOW, result)
        assertEquals(2, currencyRepository.getCurrency(currencyId)!!.decimals)
        assertEquals(hugeAmount, transactionDao.getTransaction(tx.id)!!.fromAmount)
        assertEquals(hugeAmount, accountDao.getById(accountId)!!.totalAmount)
    }

    @Test
    fun `makeDefault ignores nonexistent currency and keeps existing default`() = runBlocking {
        val eurId = currencyRepository.createCurrency(
            CurrencyEditableFields(
                title = "Euro",
                code = "EUR",
                symbol = "€",
                decimals = 2,
                decimalSeparator = CurrencySeparator.PERIOD,
                groupSeparator = CurrencySeparator.COMMA,
                symbolFormat = SymbolFormat.RIGHT_SPACE,
                isDefault = true,
            ),
            now = t0,
        )

        currencyRepository.makeDefault(CurrencyId(999_999L), now = t0)

        assertEquals(true, currencyRepository.getCurrency(eurId)!!.isDefault)
        assertEquals(1, currencyDao.countDefault())
    }
}
