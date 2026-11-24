package dev.jmakovicka.fintozzi.ui.entities.impl

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ActivityRetainedComponent
import dagger.multibindings.IntoSet
import dev.jmakovicka.fintozzi.ui.entities.api.EntitiesNavKey
import dev.jmakovicka.fintozzi.ui.navigation.EntryProviderInstaller
import dev.jmakovicka.fintozzi.ui.navigation.Navigator

internal fun EntryProviderScope<NavKey>.entitiesEntryBuilder(
    navigator: Navigator,
) {
    entry<EntitiesNavKey> {
        EntitiesScreen(
            onNavigateBack = navigator::navigateBack,
            onEntityClick = {
                // Entity editor screens will be wired here as they are implemented
            },
        )
    }
}

@Module
@InstallIn(ActivityRetainedComponent::class)
object EntitiesModule {

    @IntoSet
    @Provides
    fun provideEntitiesEntryBuilder(): EntryProviderInstaller = { navigator ->
        entitiesEntryBuilder(navigator)
    }
}
