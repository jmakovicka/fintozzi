package dev.jmakovicka.fintozzi.ui.about.impl

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ActivityRetainedComponent
import dagger.multibindings.IntoSet
import dev.jmakovicka.fintozzi.ui.about.api.AboutNavKey
import dev.jmakovicka.fintozzi.ui.navigation.EntryProviderInstaller
import dev.jmakovicka.fintozzi.ui.navigation.Navigator

internal fun EntryProviderScope<NavKey>.aboutEntryBuilder(
    navigator: Navigator,
) {
    entry<AboutNavKey> {
        AboutScreen(
            onNavigateBack = navigator::navigateBack,
        )
    }
}

@Module
@InstallIn(ActivityRetainedComponent::class)
object AboutModule {

    @IntoSet
    @Provides
    fun provideAboutEntryBuilder(): EntryProviderInstaller = { navigator ->
        aboutEntryBuilder(navigator)
    }
}
