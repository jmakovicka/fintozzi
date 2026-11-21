package dev.jmakovicka.fintozzi.db

import android.content.Context
import androidx.room3.Database
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.room3.ColumnTypeConverters
import dev.jmakovicka.fintozzi.db.converters.AccountTypeConverter
import dev.jmakovicka.fintozzi.db.converters.AttributeTypeConverter
import dev.jmakovicka.fintozzi.db.converters.CategoryTypeConverter
import dev.jmakovicka.fintozzi.db.converters.DateConverter
import dev.jmakovicka.fintozzi.db.converters.DatetimeConverter
import dev.jmakovicka.fintozzi.db.converters.SymbolFormatConverter
import dev.jmakovicka.fintozzi.db.converters.TransactionStatusConverter
import dev.jmakovicka.fintozzi.db.converters.TransactionTypeConverter
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.AttributeDao
import dev.jmakovicka.fintozzi.db.dao.BackupDao
import dev.jmakovicka.fintozzi.db.dao.BlotterDao
import dev.jmakovicka.fintozzi.db.dao.BudgetCategoryDao
import dev.jmakovicka.fintozzi.db.dao.BudgetDao
import dev.jmakovicka.fintozzi.db.dao.BudgetProjectDao
import dev.jmakovicka.fintozzi.db.dao.CategoryAttributeDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyExchangeRateDao
import dev.jmakovicka.fintozzi.db.dao.LocationDao
import dev.jmakovicka.fintozzi.db.dao.PayeeDao
import dev.jmakovicka.fintozzi.db.dao.ProjectDao
import dev.jmakovicka.fintozzi.db.dao.RunningBalanceDao
import dev.jmakovicka.fintozzi.db.dao.TransactionAttributeDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.Attribute
import dev.jmakovicka.fintozzi.db.entities.Budget
import dev.jmakovicka.fintozzi.db.entities.BudgetCategory
import dev.jmakovicka.fintozzi.db.entities.BudgetProject
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryAttribute
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRate
import dev.jmakovicka.fintozzi.db.entities.Location
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.Project
import dev.jmakovicka.fintozzi.db.entities.RunningBalance
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionAttribute

@Database(
    entities = [
        Account::class,
        Attribute::class,
        Budget::class,
        BudgetCategory::class,
        BudgetProject::class,
        CategoryAttribute::class,
        Category::class,
        Currency::class,
        CurrencyExchangeRate::class,
        Location::class,
        Payee::class,
        Project::class,
        RunningBalance::class,
        TransactionAttribute::class,
        Transaction::class],
    version = MainDatabase.SCHEMA_VERSION
)
@ColumnTypeConverters(
    AccountTypeConverter::class,
    AttributeTypeConverter::class,
    CategoryTypeConverter::class,
    DateConverter::class,
    DatetimeConverter::class,
    SymbolFormatConverter::class,
    TransactionStatusConverter::class,
    TransactionTypeConverter::class,
)
abstract class MainDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun attributeDao(): AttributeDao
    abstract fun backupDao(): BackupDao
    abstract fun budgetDao(): BudgetDao
    abstract fun budgetCategoryDao(): BudgetCategoryDao
    abstract fun budgetProjectDao(): BudgetProjectDao
    abstract fun blotterDao(): BlotterDao
    abstract fun categoryAttributeDao(): CategoryAttributeDao
    abstract fun categoryDao(): CategoryDao
    abstract fun currencyDao(): CurrencyDao
    abstract fun currencyExchangeRateDao(): CurrencyExchangeRateDao
    abstract fun locationDao(): LocationDao
    abstract fun payeeDao(): PayeeDao
    abstract fun projectDao(): ProjectDao
    abstract fun runningBalanceDao(): RunningBalanceDao
    abstract fun transactionAttributeDao(): TransactionAttributeDao
    abstract fun transactionDao(): TransactionDao

    companion object {
        const val SCHEMA_VERSION = 1

        fun build(context: Context): MainDatabase {
            return Room.databaseBuilder(context, MainDatabase::class.java, "my_finances.db")
                //.createFromAsset("financisto.db") // <--- Pre-load your legacy data here
                // .addMigrations(...) // You might need to write migrations if you change schema
                .build()
        }
    }
}
