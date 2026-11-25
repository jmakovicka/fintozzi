package dev.jmakovicka.fintozzi.ui.menu.impl

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ActivityRetainedComponent
import dagger.multibindings.IntoSet
import dev.jmakovicka.fintozzi.ui.about.api.AboutNavKey
import dev.jmakovicka.fintozzi.ui.blotter.api.MassOperationsNavKey
import dev.jmakovicka.fintozzi.ui.csvexport.api.CsvExportNavKey
import dev.jmakovicka.fintozzi.ui.csvimport.api.CsvImportNavKey
import dev.jmakovicka.fintozzi.ui.entities.api.EntitiesNavKey
import dev.jmakovicka.fintozzi.ui.menu.api.MenuNavKey
import dev.jmakovicka.fintozzi.ui.navigation.EntryProviderInstaller
import dev.jmakovicka.fintozzi.ui.navigation.Navigator
import dev.jmakovicka.fintozzi.ui.planner.api.PlannerNavKey
import dev.jmakovicka.fintozzi.ui.preferences.api.PreferencesNavKey
import dev.jmakovicka.fintozzi.ui.scheduled.api.ScheduledListNavKey

internal fun EntryProviderScope<NavKey>.menuEntryBuilder(
    navigator: Navigator,
) {
    entry<MenuNavKey> {
        MenuScreen(
            onOpenPreferences = { navigator.navigate(PreferencesNavKey) },
            onOpenEntities = { navigator.navigate(EntitiesNavKey) },
            onOpenCsvExport = { navigator.navigate(CsvExportNavKey) },
            onOpenCsvImport = { navigator.navigate(CsvImportNavKey) },
            onOpenMassOperations = { navigator.navigate(MassOperationsNavKey()) },
            onOpenScheduled = { navigator.navigate(ScheduledListNavKey) },
            onOpenPlanner = { navigator.navigate(PlannerNavKey) },
            onOpenAbout = { navigator.navigate(AboutNavKey) },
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
