package dev.jmakovicka.fintozzi.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import dev.jmakovicka.fintozzi.db.converters.DateConverter
import dev.jmakovicka.fintozzi.db.dao.AccountDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.entities.AccountEntity
import dev.jmakovicka.fintozzi.db.entities.AttributeEntity
import dev.jmakovicka.fintozzi.db.entities.CategoryAttributeEntity
import dev.jmakovicka.fintozzi.db.entities.CategoryEntity
import dev.jmakovicka.fintozzi.db.entities.CurrencyEntity
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRateEntity
import dev.jmakovicka.fintozzi.db.entities.LocationEntity
import dev.jmakovicka.fintozzi.db.entities.PayeeEntity
import dev.jmakovicka.fintozzi.db.entities.ProjectEntity
import dev.jmakovicka.fintozzi.db.entities.SplitEntity
import dev.jmakovicka.fintozzi.db.entities.TransactionAttributeEntity
import dev.jmakovicka.fintozzi.db.entities.TransactionEntity

@Database(
    entities = [
        AccountEntity::class,
        AttributeEntity::class,
        CategoryAttributeEntity::class,
        CategoryEntity::class,
        CurrencyEntity::class,
        CurrencyExchangeRateEntity::class,
        LocationEntity::class,
        PayeeEntity::class,
        ProjectEntity::class,
        SplitEntity::class,
        TransactionAttributeEntity::class,
        TransactionEntity::class],
    version = 1
)
@TypeConverters(DateConverter::class)
abstract class MainDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun currencyDao(): CurrencyDao
    // ... other DAOs

    companion object {
        fun build(context: Context): MainDatabase {
            return Room.databaseBuilder(context, MainDatabase::class.java, "my_finances.db")
                //.createFromAsset("financisto.db") // <--- Pre-load your legacy data here
                // .addMigrations(...) // You might need to write migrations if you change schema
                .build()
        }
    }
}