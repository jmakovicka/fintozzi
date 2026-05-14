package dev.jmakovicka.fintozzi.db

import android.content.Context
import androidx.room3.Database
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.room3.ColumnTypeConverters
import dev.jmakovicka.fintozzi.db.converters.DateConverter
import dev.jmakovicka.fintozzi.db.converters.DatetimeConverter
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.AttributeDao
import dev.jmakovicka.fintozzi.db.dao.BlotterDao
import dev.jmakovicka.fintozzi.db.dao.BudgetDao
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
import dev.jmakovicka.fintozzi.db.entities.AccountEntity
import dev.jmakovicka.fintozzi.db.entities.AttributeEntity
import dev.jmakovicka.fintozzi.db.entities.BudgetEntity
import dev.jmakovicka.fintozzi.db.entities.CategoryAttributeEntity
import dev.jmakovicka.fintozzi.db.entities.CategoryEntity
import dev.jmakovicka.fintozzi.db.entities.CurrencyEntity
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRateEntity
import dev.jmakovicka.fintozzi.db.entities.LocationEntity
import dev.jmakovicka.fintozzi.db.entities.PayeeEntity
import dev.jmakovicka.fintozzi.db.entities.ProjectEntity
import dev.jmakovicka.fintozzi.db.entities.RunningBalanceEntity
import dev.jmakovicka.fintozzi.db.entities.TransactionAttributeEntity
import dev.jmakovicka.fintozzi.db.entities.TransactionEntity

@Database(
    entities = [
        AccountEntity::class,
        AttributeEntity::class,
        BudgetEntity::class,
        CategoryAttributeEntity::class,
        CategoryEntity::class,
        CurrencyEntity::class,
        CurrencyExchangeRateEntity::class,
        LocationEntity::class,
        PayeeEntity::class,
        ProjectEntity::class,
        RunningBalanceEntity::class,
        TransactionAttributeEntity::class,
        TransactionEntity::class],
    version = 1
)
@ColumnTypeConverters(
    DateConverter::class,
    DatetimeConverter::class,
)
abstract class MainDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun attributeDao(): AttributeDao
    abstract fun budgetDao(): BudgetDao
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
        fun build(context: Context): MainDatabase {
            return Room.databaseBuilder(context, MainDatabase::class.java, "my_finances.db")
                //.createFromAsset("financisto.db") // <--- Pre-load your legacy data here
                // .addMigrations(...) // You might need to write migrations if you change schema
                .build()
        }
    }
}