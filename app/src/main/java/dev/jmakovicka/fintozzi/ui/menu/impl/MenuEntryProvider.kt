package dev.jmakovicka.fintozzi.ui.menu.impl

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ActivityRetainedComponent
import dagger.multibindings.IntoSet
import dev.jmakovicka.fintozzi.ui.entities.api.EntitiesNavKey
import dev.jmakovicka.fintozzi.ui.menu.api.MenuNavKey
import dev.jmakovicka.fintozzi.ui.navigation.EntryProviderInstaller
import dev.jmakovicka.fintozzi.ui.navigation.Navigator

internal fun EntryProviderScope<NavKey>.menuEntryBuilder(
    navigator: Navigator,
) {
    entry<MenuNavKey> {
        MenuScreen(
            onOpenEntities = { navigator.navigate(EntitiesNavKey) },
        )
    }
}

@Module
@InstallIn(ActivityRetainedComponent::class)
object MenuModule {

    @IntoSet
    @Provides
    fun provideMenuEntryBuilder(): EntryProviderInstaller = { navigator ->
        menuEntryBuilder(navigator)
    }
}
