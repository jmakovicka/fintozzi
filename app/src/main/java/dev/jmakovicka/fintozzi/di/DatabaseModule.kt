package dev.jmakovicka.fintozzi.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.jmakovicka.fintozzi.db.MainDatabase
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideAccountDao(db: MainDatabase) = db.accountDao()

    @Provides
    @Singleton
    fun provideAttributeDao(db: MainDatabase) = db.attributeDao()

    @Provides
    @Singleton
    fun provideBackupDao(db: MainDatabase) = db.backupDao()

    @Provides
    @Singleton
    fun provideBudgetDao(db: MainDatabase) = db.budgetDao()

    @Provides
    @Singleton
    fun provideBudgetCategoryDao(db: MainDatabase) = db.budgetCategoryDao()

    @Provides
    @Singleton
    fun provideBudgetProjectDao(db: MainDatabase) = db.budgetProjectDao()

    @Provides
    @Singleton
    fun provideBlotterDao(db: MainDatabase) = db.blotterDao()

    @Provides
    @Singleton
    fun provideCategoryAttributeDao(db: MainDatabase) = db.categoryAttributeDao()

    @Provides
    @Singleton
    fun provideCategoryDao(db: MainDatabase) = db.categoryDao()

    @Provides
    @Singleton
    fun provideCurrencyDao(db: MainDatabase) = db.currencyDao()

    @Provides
    @Singleton
    fun provideCurrencyExchangeRateDao(db: MainDatabase) = db.currencyExchangeRateDao()

    @Provides
    @Singleton
    fun provideLocationDao(db: MainDatabase) = db.locationDao()

    @Provides
    @Singleton
    fun providePayeeDao(db: MainDatabase) = db.payeeDao()

    @Provides
    @Singleton
    fun provideProjectDao(db: MainDatabase) = db.projectDao()

    @Provides
    @Singleton
    fun provideRunningBalanceDao(db: MainDatabase) = db.runningBalanceDao()

    @Provides
    @Singleton
    fun provideTransactionAttributeDao(db: MainDatabase) = db.transactionAttributeDao()

    @Provides
    @Singleton
    fun provideTransactionDao(db: MainDatabase) = db.transactionDao()
}
