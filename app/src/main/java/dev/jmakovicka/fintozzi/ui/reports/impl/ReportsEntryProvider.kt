package dev.jmakovicka.fintozzi.ui.reports.impl

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ActivityRetainedComponent
import dagger.multibindings.IntoSet
import dev.jmakovicka.fintozzi.ui.navigation.EntryProviderInstaller
import dev.jmakovicka.fintozzi.ui.reports.api.ReportsNavKey

internal fun EntryProviderScope<NavKey>.reportsEntryBuilder() {
    entry<ReportsNavKey> {
        // TODO: ReportsScreen()
    }
}

@Module
@InstallIn(ActivityRetainedComponent::class)
object ReportsModule {

    @IntoSet
    @Provides
    fun provideReportsEntryBuilder(): EntryProviderInstaller = { _ ->
        reportsEntryBuilder()
    }
}
