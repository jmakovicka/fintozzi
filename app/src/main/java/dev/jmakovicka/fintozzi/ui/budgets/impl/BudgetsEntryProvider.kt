package dev.jmakovicka.fintozzi.ui.budgets.impl

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ActivityRetainedComponent
import dagger.multibindings.IntoSet
import dev.jmakovicka.fintozzi.ui.budgets.api.BudgetsNavKey
import dev.jmakovicka.fintozzi.ui.navigation.EntryProviderInstaller

internal fun EntryProviderScope<NavKey>.budgetsEntryBuilder() {
    entry<BudgetsNavKey> {
        // TODO: BudgetsScreen()
    }
}

@Module
@InstallIn(ActivityRetainedComponent::class)
object BudgetsModule {

    @IntoSet
    @Provides
    fun provideBudgetsEntryBuilder(): EntryProviderInstaller = { _ ->
        budgetsEntryBuilder()
    }
}
