package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Transaction as RoomTransaction
import dev.jmakovicka.fintozzi.data.backup.AccountBalanceRebuilder
import dev.jmakovicka.fintozzi.data.backup.BackupSnapshot
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.Attribute
import dev.jmakovicka.fintozzi.db.entities.Budget
import dev.jmakovicka.fintozzi.db.entities.BudgetCategory
import dev.jmakovicka.fintozzi.db.entities.BudgetTag
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryAttribute
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRate
import dev.jmakovicka.fintozzi.db.entities.NotificationTemplate
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.RunningBalance
import dev.jmakovicka.fintozzi.db.entities.Tag
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionAttribute
import dev.jmakovicka.fintozzi.db.entities.TransactionTag

@Dao
abstract class BackupDao {

    @Query("SELECT * FROM Currency ORDER BY id ASC")
    protected abstract suspend fun getAllCurrencies(): List<Currency>

    @Query("SELECT * FROM Tag ORDER BY id ASC")
    protected abstract suspend fun getAllTags(): List<Tag>

    @Query("SELECT * FROM Category ORDER BY sortOrder ASC, id ASC")
    protected abstract suspend fun getAllCategories(): List<Category>

    @Query("SELECT * FROM Payee ORDER BY id ASC")
    protected abstract suspend fun getAllPayees(): List<Payee>

    @Query("SELECT * FROM Account ORDER BY sortOrder ASC, id ASC")
    protected abstract suspend fun getAllAccounts(): List<Account>

    @Query("SELECT * FROM Attribute ORDER BY id ASC")
    protected abstract suspend fun getAllAttributes(): List<Attribute>

    @Query("SELECT * FROM CategoryAttribute ORDER BY categoryId ASC, attributeId ASC")
    protected abstract suspend fun getAllCategoryAttributes(): List<CategoryAttribute>

    @Query(
        """
        SELECT t.* FROM `Transaction` t
        LEFT JOIN `Transaction` p ON p.id = t.parentId
        ORDER BY
            COALESCE(p.datetime, t.datetime) ASC,
            COALESCE(t.parentId, t.id) ASC,
            CASE WHEN t.parentId IS NULL THEN 0 ELSE 1 END ASC,
            t.id ASC
        """
    )
    protected abstract suspend fun getAllTransactions(): List<Transaction>

    @Query("SELECT * FROM TransactionTag ORDER BY transactionId ASC, tagId ASC")
    protected abstract suspend fun getAllTransactionTags(): List<TransactionTag>

    @Query("SELECT * FROM TransactionAttribute ORDER BY transactionId ASC, attributeId ASC")
    protected abstract suspend fun getAllTransactionAttributes(): List<TransactionAttribute>

    @Query("SELECT * FROM CurrencyExchangeRate ORDER BY fromCurrencyId ASC, toCurrencyId ASC, rateDate ASC")
    protected abstract suspend fun getAllExchangeRates(): List<CurrencyExchangeRate>

    @Query("SELECT * FROM Budget ORDER BY CASE WHEN parentBudgetId IS NULL THEN 0 ELSE 1 END, id ASC")
    protected abstract suspend fun getAllBudgets(): List<Budget>

    @Query("SELECT * FROM BudgetCategory ORDER BY budgetId ASC, categoryId ASC")
    protected abstract suspend fun getAllBudgetCategories(): List<BudgetCategory>

    @Query("SELECT * FROM BudgetTag ORDER BY budgetId ASC, tagId ASC")
    protected abstract suspend fun getAllBudgetTags(): List<BudgetTag>

    @Query("SELECT * FROM NotificationTemplate ORDER BY sortOrder ASC, id ASC")
    protected abstract suspend fun getAllNotificationTemplates(): List<NotificationTemplate>

    @Query("DELETE FROM RunningBalance")
    protected abstract suspend fun deleteAllRunningBalances()

    @Query("DELETE FROM BudgetTag")
    protected abstract suspend fun deleteAllBudgetTags()

    @Query("DELETE FROM NotificationTemplate")
    protected abstract suspend fun deleteAllNotificationTemplates()

    @Query("DELETE FROM BudgetCategory")
    protected abstract suspend fun deleteAllBudgetCategories()

    @Query("UPDATE Budget SET parentBudgetId = NULL")
    protected abstract suspend fun clearBudgetParents()

    @Query("DELETE FROM Budget")
    protected abstract suspend fun deleteAllBudgets()

    @Query("DELETE FROM CurrencyExchangeRate")
    protected abstract suspend fun deleteAllExchangeRates()

    @Query("DELETE FROM TransactionTag")
    protected abstract suspend fun deleteAllTransactionTags()

    @Query("DELETE FROM TransactionAttribute")
    protected abstract suspend fun deleteAllTransactionAttributes()

    @Query("DELETE FROM `Transaction` WHERE parentId IS NOT NULL")
    protected abstract suspend fun deleteAllSplitTransactions()

    @Query("DELETE FROM `Transaction`")
    protected abstract suspend fun deleteAllTransactions()

    @Query("DELETE FROM CategoryAttribute")
    protected abstract suspend fun deleteAllCategoryAttributes()

    @Query("DELETE FROM Attribute")
    protected abstract suspend fun deleteAllAttributes()

    @Query("DELETE FROM Account")
    protected abstract suspend fun deleteAllAccounts()

    @Query("DELETE FROM Payee")
    protected abstract suspend fun deleteAllPayees()

    @Query("UPDATE Category SET parentId = NULL")
    protected abstract suspend fun clearCategoryParents()

    @Query("DELETE FROM Category")
    protected abstract suspend fun deleteAllCategories()

    @Query("DELETE FROM Tag")
    protected abstract suspend fun deleteAllTags()

    @Query("DELETE FROM Currency")
    protected abstract suspend fun deleteAllCurrencies()

    @Insert
    protected abstract suspend fun insertCurrencies(items: List<Currency>)

    @Insert
    protected abstract suspend fun insertTags(items: List<Tag>)

    @Insert
    protected abstract suspend fun insertCategories(items: List<Category>)

    @Insert
    protected abstract suspend fun insertPayees(items: List<Payee>)

    @Insert
    protected abstract suspend fun insertAccounts(items: List<Account>)

    @Insert
    protected abstract suspend fun insertAttributes(items: List<Attribute>)

    @Insert
    protected abstract suspend fun insertCategoryAttributes(items: List<CategoryAttribute>)

    @Insert
    protected abstract suspend fun insertTransactions(items: List<Transaction>)

    @Insert
    protected abstract suspend fun insertTransactionTags(items: List<TransactionTag>)

    @Insert
    protected abstract suspend fun insertTransactionAttributes(items: List<TransactionAttribute>)

    @Insert
    protected abstract suspend fun insertExchangeRates(items: List<CurrencyExchangeRate>)

    @Insert
    protected abstract suspend fun insertBudgets(items: List<Budget>)

    @Insert
    protected abstract suspend fun insertBudgetCategories(items: List<BudgetCategory>)

    @Insert
    protected abstract suspend fun insertBudgetTags(items: List<BudgetTag>)

    @Insert
    protected abstract suspend fun insertNotificationTemplates(items: List<NotificationTemplate>)

    @Insert
    protected abstract suspend fun insertRunningBalances(items: List<RunningBalance>)

    /**
     * Reads all backup tables into a [BackupSnapshot].
     * Callers MUST execute this inside a read transaction (`database.withReadTransaction`) so
     * all tables are read from a single consistent snapshot without acquiring the writer lock.
     */
    internal suspend fun readAllData(): BackupSnapshot {
        return BackupSnapshot(
            currencies = getAllCurrencies(),
            tags = getAllTags(),
            categories = getAllCategories(),
            payees = getAllPayees(),
            accounts = getAllAccounts(),
            attributes = getAllAttributes(),
            categoryAttributes = getAllCategoryAttributes(),
            transactions = getAllTransactions(),
            transactionTags = getAllTransactionTags(),
            transactionAttributes = getAllTransactionAttributes(),
            exchangeRates = getAllExchangeRates(),
            budgets = getAllBudgets(),
            budgetCategories = getAllBudgetCategories(),
            budgetTags = getAllBudgetTags(),
            notificationTemplates = getAllNotificationTemplates(),
        )
    }

    @RoomTransaction
    open suspend fun replaceAllData(snapshot: BackupSnapshot) {
        val rebuilt = AccountBalanceRebuilder.rebuild(
            accounts = snapshot.accounts,
            transactions = snapshot.transactions,
        )

        clearAllTables()

        if (snapshot.currencies.isNotEmpty()) insertCurrencies(snapshot.currencies)
        if (snapshot.tags.isNotEmpty()) insertTags(snapshot.tags)
        if (snapshot.categories.isNotEmpty()) insertCategories(snapshot.categories)
        if (snapshot.payees.isNotEmpty()) insertPayees(snapshot.payees)
        if (rebuilt.accounts.isNotEmpty()) insertAccounts(rebuilt.accounts)
        if (snapshot.attributes.isNotEmpty()) insertAttributes(snapshot.attributes)
        if (snapshot.categoryAttributes.isNotEmpty()) insertCategoryAttributes(snapshot.categoryAttributes)
        if (snapshot.transactions.isNotEmpty()) insertTransactions(snapshot.transactions)
        if (snapshot.transactionTags.isNotEmpty()) insertTransactionTags(snapshot.transactionTags)
        if (snapshot.transactionAttributes.isNotEmpty()) insertTransactionAttributes(snapshot.transactionAttributes)
        if (snapshot.exchangeRates.isNotEmpty()) insertExchangeRates(snapshot.exchangeRates)
        if (snapshot.budgets.isNotEmpty()) insertBudgets(snapshot.budgets)
        if (snapshot.budgetCategories.isNotEmpty()) insertBudgetCategories(snapshot.budgetCategories)
        if (snapshot.budgetTags.isNotEmpty()) insertBudgetTags(snapshot.budgetTags)
        if (snapshot.notificationTemplates.isNotEmpty()) {
            insertNotificationTemplates(snapshot.notificationTemplates)
        }
        if (rebuilt.runningBalances.isNotEmpty()) insertRunningBalances(rebuilt.runningBalances)
    }

    private suspend fun clearAllTables() {
        deleteAllRunningBalances()
        deleteAllNotificationTemplates()
        deleteAllBudgetTags()
        deleteAllBudgetCategories()
        clearBudgetParents()
        deleteAllBudgets()
        deleteAllExchangeRates()
        deleteAllTransactionTags()
        deleteAllTransactionAttributes()
        deleteAllSplitTransactions()
        deleteAllTransactions()
        deleteAllCategoryAttributes()
        deleteAllAttributes()
        deleteAllAccounts()
        deleteAllPayees()
        clearCategoryParents()
        deleteAllCategories()
        deleteAllTags()
        deleteAllCurrencies()
    }
}
