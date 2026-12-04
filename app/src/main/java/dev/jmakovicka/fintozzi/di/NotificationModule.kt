package dev.jmakovicka.fintozzi.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import dev.jmakovicka.fintozzi.data.notification.specialization.GoogleWalletSpecialization
import dev.jmakovicka.fintozzi.data.notification.specialization.NotificationSpecialization

/**
 * Binds built-in [NotificationSpecialization] implementations into the specialization set.
 *
 * Add future app-specific notification specializations here with `@Binds @IntoSet`.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class NotificationModule {

    @Binds
    @IntoSet
    abstract fun bindGoogleWalletSpecialization(
        impl: GoogleWalletSpecialization,
    ): NotificationSpecialization
}
