package dev.jmakovicka.fintozzi.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dev.jmakovicka.fintozzi.data.backup.BackupFormat
import dev.jmakovicka.fintozzi.data.backup.BackupFormatException
import dev.jmakovicka.fintozzi.data.repository.BackupRepository
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.BudgetCategoryDao
import dev.jmakovicka.fintozzi.db.dao.BudgetDao
import dev.jmakovicka.fintozzi.db.dao.BudgetTagDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.RunningBalanceDao
import dev.jmakovicka.fintozzi.db.dao.TagDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.dao.TransactionTagDao
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.BudgetId
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.di.AppModule
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.GZIPOutputStream
import javax.inject.Inject
import kotlin.time.Instant

@RunWith(AndroidJUnit4::class)
@HiltAndroidTest
@UninstallModules(AppModule::class)
class BackupRestoreTest {

    @get:Rule
    var hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var db: MainDatabase

    @Inject
    lateinit var backupRepository: BackupRepository

    @Inject
    lateinit var currencyDao: CurrencyDao

    @Inject
    lateinit var accountDao: AccountDao

    @Inject
    lateinit var categoryDao: CategoryDao

    @Inject
    lateinit var transactionDao: TransactionDao

    @Inject
    lateinit var runningBalanceDao: RunningBalanceDao

    @Inject
    lateinit var budgetDao: BudgetDao

    @Inject
    lateinit var budgetCategoryDao: BudgetCategoryDao

    @Inject
    lateinit var budgetTagDao: BudgetTagDao

    @Inject
    lateinit var tagDao: TagDao

    @Inject
    lateinit var transactionTagDao: TransactionTagDao

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `restores legacy Financisto backup and round-trips native backup`() {
        runBlocking {
            // Seed pre-existing data that must be cleanly replaced on restore
            val oldCurrencyIds = createCurrencies(
                currencyDao,
                listOf(Currency(title = "Old", name = "OLD", symbol = "O")),
            )
            val oldAccountIds = createAccounts(accountDao, mapOf("Old Account" to "OLD"), oldCurrencyIds)
            transactionDao.insertTransaction(
                Transaction(
                    fromAccountId = oldAccountIds["Old Account"]!!,
                    fromAmount = Amount(12345),
                    datetime = Instant.fromEpochMilliseconds(5000),
                )
            )

            val legacyBackup = """
                PACKAGE:ru.orangesoftware.financisto
                VERSION_CODE:100
                VERSION_NAME:1.7.0
                DATABASE_VERSION:217
                #START
                ${"$"}ENTITY:currency
                _id:1
                name:EUR
                title:Euro
                symbol:€
                is_default:1
                decimals:2
                symbol_format:RS
                ${"$$"}
                ${"$"}ENTITY:project
                _id:10
                title:Household
                is_active:1
                ${"$$"}
                ${"$"}ENTITY:category
                _id:1
                title:Living
                left:1
                right:4
                type:0
                ${"$$"}
                ${"$"}ENTITY:category
                _id:2
                title:Groceries
                left:2
                right:3
                type:0
                ${"$$"}
                ${"$"}ENTITY:account
                _id:1
                title:Wallet
                creation_date:1700000000000
                currency_id:1
                total_amount:999999
                type:CASH
                ${"$$"}
                ${"$"}ENTITY:account
                _id:2
                title:Savings
                creation_date:1700000000000
                currency_id:1
                total_amount:999999
                type:BANK
                ${"$$"}
                ${"$"}ENTITY:transactions
                _id:1
                from_account_id:1
                from_amount:10000
                datetime:1700001000000
                is_template:0
                status:CL
                ${"$$"}
                ${"$"}ENTITY:transactions
                _id:2
                from_account_id:1
                to_account_id:2
                from_amount:-2500
                to_amount:2500
                datetime:1700002000000
                is_template:0
                status:CL
                ${"$$"}
                ${"$"}ENTITY:transactions
                _id:3
                from_account_id:1
                category_id:-1
                from_amount:-1500
                datetime:1700003000000
                is_template:0
                status:UR
                ${"$$"}
                ${"$"}ENTITY:transactions
                _id:4
                from_account_id:1
                category_id:2
                project_id:10
                from_amount:-1000
                datetime:1700003000000
                parent_id:3
                is_template:0
                ${"$$"}
                ${"$"}ENTITY:transactions
                _id:5
                from_account_id:1
                to_account_id:2
                from_amount:-500
                to_amount:500
                datetime:1700003000000
                parent_id:3
                is_template:0
                ${"$$"}
                ${"$"}ENTITY:budget
                _id:1
                title:Monthly Living
                currency_id:0
                budget_account_id:1
                category_id:1,2
                project_id:10
                amount:50000
                ${"$$"}
                #END
            """.trimIndent()

            val summary = backupRepository.restoreFromStream(ByteArrayInputStream(gzip(legacyBackup)))
            assertThat(summary.format).isEqualTo(BackupFormat.FINANCISTO)
            assertThat(summary.accountsCount).isEqualTo(2)
            assertThat(summary.categoriesCount).isEqualTo(2)
            assertThat(summary.transactionsCount).isEqualTo(5)
            assertThat(summary.budgetsCount).isEqualTo(1)

            // Verify old data replaced and balances rebuilt accurately
            // Wallet: +10000 - 2500 - 1500 = 6000
            assertThat(accountDao.getTotalAmountForAccount(AccountId(1))).isEqualTo(Amount(6000L))
            assertThat(accountDao.getLastTransactionDatetimeForAccount(AccountId(1)))
                .isEqualTo(Instant.fromEpochMilliseconds(1700003000000))
            // Savings: +2500 + 500 (split transfer) = 3000
            assertThat(accountDao.getTotalAmountForAccount(AccountId(2))).isEqualTo(Amount(3000L))
            assertThat(runningBalanceDao.getLastAccountRunningBalance(AccountId(1))).isEqualTo(Amount(6000L))
            assertThat(runningBalanceDao.getLastAccountRunningBalance(AccountId(2))).isEqualTo(Amount(3000L))

            // Verify category parent & budget join tables
            val categoriesById = categoryDao.getAll().associateBy { it.id }
            assertThat(categoriesById[CategoryId(2)]?.parentId).isEqualTo(CategoryId(1))
            assertThat(budgetDao.getAll().single().currencyId).isNull()
            assertThat(budgetCategoryDao.getByBudgetId(BudgetId(1)).map { it.categoryId })
                .containsExactly(CategoryId(1), CategoryId(2))
            assertThat(tagDao.getAll().map { it.id to it.title })
                .containsExactly(TagId(10) to "Household")
            assertThat(transactionTagDao.getByTransactionId(TransactionId(4)).map { it.tagId })
                .containsExactly(TagId(10))
            assertThat(budgetTagDao.getByBudgetId(BudgetId(1)).map { it.tagId })
                .containsExactly(TagId(10))

            // Export native Fintozzi backup and restore it back
            val exportedBytes = ByteArrayOutputStream()
            backupRepository.backupToStream(exportedBytes, useGzip = true)

            val nativeSummary = backupRepository.restoreFromStream(
                ByteArrayInputStream(exportedBytes.toByteArray())
            )
            assertThat(nativeSummary.format).isEqualTo(BackupFormat.FINTOZZI)
            assertThat(accountDao.getTotalAmountForAccount(AccountId(1))).isEqualTo(Amount(6000L))
            assertThat(accountDao.getTotalAmountForAccount(AccountId(2))).isEqualTo(Amount(3000L))
            assertThat(budgetCategoryDao.getByBudgetId(BudgetId(1)).map { it.categoryId })
                .containsExactly(CategoryId(1), CategoryId(2))
            assertThat(budgetTagDao.getByBudgetId(BudgetId(1)).map { it.tagId })
                .containsExactly(TagId(10))
            assertThat(transactionTagDao.getByTransactionId(TransactionId(4)).map { it.tagId })
                .containsExactly(TagId(10))
            assertThat(transactionDao.getAll()).hasSize(5)
        }
    }

    @Test
    fun `invalid backup does not wipe existing database`() {
        runBlocking {
            val currencyIds = createCurrencies(
                currencyDao,
                listOf(Currency(title = "Euro", name = "EUR", symbol = "€")),
            )
            createAccounts(accountDao, mapOf("Keep Me" to "EUR"), currencyIds)

            assertThrows(BackupFormatException::class.java) {
                runBlocking {
                    backupRepository.restoreFromStream(
                        ByteArrayInputStream("not a backup".toByteArray(StandardCharsets.UTF_8))
                    )
                }
            }

            assertThat(accountDao.getAll().map { it.title }).containsExactly("Keep Me")
        }
    }

    @Test
    fun `exports transactions chronologically with split children following parent`() {
        runBlocking {
            val currencyIds = createCurrencies(
                currencyDao,
                listOf(Currency(title = "Euro", name = "EUR", symbol = "€", isDefault = true)),
            )
            val accountIds = createAccounts(
                accountDao,
                mapOf("Wallet" to "EUR", "Savings" to "EUR"),
                currencyIds,
            )
            val walletId = accountIds["Wallet"]!!
            val savingsId = accountIds["Savings"]!!

            // Insert intentionally out of chronological order (newest first, then middle split, then oldest)
            val newest = transactionDao.insertTransaction(
                Transaction(
                    fromAccountId = walletId,
                    fromAmount = Amount(-300),
                    datetime = Instant.fromEpochMilliseconds(3000),
                )
            )
            val middleSplit = transactionDao.insertTransaction(
                Transaction(
                    fromAccountId = walletId,
                    fromAmount = Amount(-200),
                    datetime = Instant.fromEpochMilliseconds(2000),
                ),
                splits = listOf(
                    Transaction(
                        fromAccountId = walletId,
                        fromAmount = Amount(-120),
                        datetime = Instant.fromEpochMilliseconds(2000),
                    ),
                    Transaction(
                        fromAccountId = walletId,
                        toAccountId = savingsId,
                        fromAmount = Amount(-80),
                        toAmount = Amount(80),
                        datetime = Instant.fromEpochMilliseconds(2000),
                    ),
                ),
            )
            val middleChildren = transactionDao.getSplitsForTransaction(middleSplit.id)
                .sortedBy { it.id.value }
            val oldest = transactionDao.insertTransaction(
                Transaction(
                    fromAccountId = walletId,
                    fromAmount = Amount(1000),
                    datetime = Instant.fromEpochMilliseconds(1000),
                )
            )

            val exportedBytes = ByteArrayOutputStream()
            backupRepository.backupToStream(exportedBytes, useGzip = false)
            val plainText = exportedBytes.toString(StandardCharsets.UTF_8.name())

            val exportedTxIds = Regex("\\\$ENTITY:transaction\\R(?:[^\\r\\n]*\\R)*?id:(\\d+)")
                .findAll(plainText)
                .map { it.groupValues[1].toLong() }
                .toList()

            assertThat(exportedTxIds).containsExactly(
                oldest.id.value,
                middleSplit.id.value,
                middleChildren[0].id.value,
                middleChildren[1].id.value,
                newest.id.value,
            ).inOrder()
        }
    }

    private fun gzip(text: String): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { gz ->
            gz.write(text.toByteArray(StandardCharsets.UTF_8))
        }
        return out.toByteArray()
    }
}
