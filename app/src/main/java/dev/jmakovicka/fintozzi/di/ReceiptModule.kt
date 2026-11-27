package dev.jmakovicka.fintozzi.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.jmakovicka.fintozzi.data.receipt.MlKitReceiptScannerSessionFactory
import dev.jmakovicka.fintozzi.data.receipt.ReceiptScannerSessionFactory
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class ReceiptModule {

    @Binds
    @Singleton
    abstract fun bindReceiptScannerSessionFactory(
        impl: MlKitReceiptScannerSessionFactory,
    ): ReceiptScannerSessionFactory
}
