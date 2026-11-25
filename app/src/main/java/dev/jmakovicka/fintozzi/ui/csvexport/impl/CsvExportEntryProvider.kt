package dev.jmakovicka.fintozzi.ui.csvexport.impl

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ActivityRetainedComponent
import dagger.multibindings.IntoSet
import dev.jmakovicka.fintozzi.ui.csvexport.api.CsvExportNavKey
import dev.jmakovicka.fintozzi.ui.navigation.EntryProviderInstaller
import dev.jmakovicka.fintozzi.ui.navigation.Navigator

internal fun EntryProviderScope<NavKey>.csvExportEntryBuilder(
    navigator: Navigator,
) {
    entry<CsvExportNavKey> {
        CsvExportScreen(
            onNavigateBack = navigator::navigateBack,
        )
    }
}

@Module
@InstallIn(ActivityRetainedComponent::class)
object CsvExportModule {

    @IntoSet
    @Provides
    fun provideCsvExportEntryBuilder(): EntryProviderInstaller = { navigator ->
        csvExportEntryBuilder(navigator)
    }
}
