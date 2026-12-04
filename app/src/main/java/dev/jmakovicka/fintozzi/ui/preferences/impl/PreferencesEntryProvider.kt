package dev.jmakovicka.fintozzi.ui.preferences.impl

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ActivityRetainedComponent
import dagger.multibindings.IntoSet
import dev.jmakovicka.fintozzi.ui.entities.api.NotificationTemplateListNavKey
import dev.jmakovicka.fintozzi.ui.navigation.EntryProviderInstaller
import dev.jmakovicka.fintozzi.ui.navigation.Navigator
import dev.jmakovicka.fintozzi.ui.preferences.api.PreferencesNavKey

internal fun EntryProviderScope<NavKey>.preferencesEntryBuilder(
    navigator: Navigator,
) {
    entry<PreferencesNavKey> {
        PreferencesScreen(
            onNavigateBack = navigator::navigateBack,
            onOpenNotificationTemplates = {
                navigator.navigate(NotificationTemplateListNavKey)
            },
        )
    }
}

@Module
@InstallIn(ActivityRetainedComponent::class)
object PreferencesModule {

    @IntoSet
    @Provides
    fun providePreferencesEntryBuilder(): EntryProviderInstaller = { navigator ->
        preferencesEntryBuilder(navigator)
    }
}
