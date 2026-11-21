package dev.jmakovicka.fintozzi.ui.menu.impl

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ActivityRetainedComponent
import dagger.multibindings.IntoSet
import dev.jmakovicka.fintozzi.ui.menu.api.MenuNavKey
import dev.jmakovicka.fintozzi.ui.navigation.EntryProviderInstaller

internal fun EntryProviderScope<NavKey>.menuEntryBuilder() {
    entry<MenuNavKey> {
        MenuScreen()
    }
}

@Module
@InstallIn(ActivityRetainedComponent::class)
object MenuModule {

    @IntoSet
    @Provides
    fun provideMenuEntryBuilder(): EntryProviderInstaller = { _ ->
        menuEntryBuilder()
    }
}
