package dev.jmakovicka.fintozzi.ui.blotter.impl

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ActivityRetainedComponent
import dagger.multibindings.IntoSet
import dev.jmakovicka.fintozzi.ui.blotter.api.BlotterNavKey
import dev.jmakovicka.fintozzi.ui.navigation.EntryProviderInstaller

internal fun EntryProviderScope<NavKey>.blotterEntryBuilder() {
    entry<BlotterNavKey> {
        // TODO: BlotterScreen()
    }
}

@Module
@InstallIn(ActivityRetainedComponent::class)
object BlotterModule {

    @IntoSet
    @Provides
    fun provideBlotterEntryBuilder(): EntryProviderInstaller = { _ ->
        blotterEntryBuilder()
    }
}
