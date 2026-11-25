package dev.jmakovicka.fintozzi.ui.csvimport.impl

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ActivityRetainedComponent
import dagger.multibindings.IntoSet
import dev.jmakovicka.fintozzi.ui.csvimport.api.CsvImportNavKey
import dev.jmakovicka.fintozzi.ui.navigation.EntryProviderInstaller
import dev.jmakovicka.fintozzi.ui.navigation.Navigator

internal fun EntryProviderScope<NavKey>.csvImportEntryBuilder(
    navigator: Navigator,
) {
    entry<CsvImportNavKey> {
        CsvImportScreen(
            onNavigateBack = navigator::navigateBack,
        )
    }
}

@Module
@InstallIn(ActivityRetainedComponent::class)
object CsvImportModule {

    @IntoSet
    @Provides
    fun provideCsvImportEntryBuilder(): EntryProviderInstaller = { navigator ->
        csvImportEntryBuilder(navigator)
    }
}
