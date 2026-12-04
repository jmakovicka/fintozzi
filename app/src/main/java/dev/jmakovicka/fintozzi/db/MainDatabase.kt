package dev.jmakovicka.fintozzi.db

import android.content.Context
import androidx.room3.Database
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.room3.ColumnTypeConverters
import androidx.room3.migration.Migration
import androidx.sqlite.execSQL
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
import dev.jmakovicka.fintozzi.db.dao.BudgetTagDao
import dev.jmakovicka.fintozzi.db.dao.CategoryAttributeDao
import dev.jmakovicka.fintozzi.db.dao.CategoryDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyExchangeRateDao
import dev.jmakovicka.fintozzi.db.dao.PayeeDao
import dev.jmakovicka.fintozzi.db.dao.RunningBalanceDao
import dev.jmakovicka.fintozzi.db.dao.TagDao
import dev.jmakovicka.fintozzi.db.dao.TransactionAttributeDao
import dev.jmakovicka.fintozzi.db.dao.TransactionDao
import dev.jmakovicka.fintozzi.db.dao.TransactionTagDao
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.Attribute
import dev.jmakovicka.fintozzi.db.entities.Budget
import dev.jmakovicka.fintozzi.db.entities.BudgetCategory
import dev.jmakovicka.fintozzi.db.entities.BudgetTag
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryAttribute
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRate
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.RunningBalance
import dev.jmakovicka.fintozzi.db.entities.Tag
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionAttribute
import dev.jmakovicka.fintozzi.db.entities.TransactionTag

@Database(
    entities = [
        Account::class,
        Attribute::class,
        Budget::class,
        BudgetCategory::class,
        BudgetTag::class,
        CategoryAttribute::class,
        Category::class,
        Currency::class,
        CurrencyExchangeRate::class,
        Payee::class,
        RunningBalance::class,
        Tag::class,
        TransactionAttribute::class,
        Transaction::class,
        TransactionTag::class],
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
    abstract fun budgetTagDao(): BudgetTagDao
    abstract fun blotterDao(): BlotterDao
    abstract fun categoryAttributeDao(): CategoryAttributeDao
    abstract fun categoryDao(): CategoryDao
    abstract fun currencyDao(): CurrencyDao
    abstract fun currencyExchangeRateDao(): CurrencyExchangeRateDao
    abstract fun payeeDao(): PayeeDao
    abstract fun runningBalanceDao(): RunningBalanceDao
    abstract fun tagDao(): TagDao
    abstract fun transactionAttributeDao(): TransactionAttributeDao
    abstract fun transactionDao(): TransactionDao
    abstract fun transactionTagDao(): TransactionTagDao

    companion object {
        const val SCHEMA_VERSION = 2

        val MIGRATION_1_2: Migration = Migration(1, 2) { connection ->
            connection.execSQL("ALTER TABLE `Payee` ADD COLUMN `aliases` TEXT")
        }

        val ALL_MIGRATIONS: Array<Migration> = arrayOf(
            MIGRATION_1_2,
        )

        fun build(context: Context): MainDatabase {
            return Room.databaseBuilder(context, MainDatabase::class.java, "my_finances.db")
                .addMigrations(*ALL_MIGRATIONS)
                .build()
        }
    }
}
