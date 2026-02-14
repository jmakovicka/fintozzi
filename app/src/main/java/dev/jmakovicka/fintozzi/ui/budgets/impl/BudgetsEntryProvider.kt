package dev.jmakovicka.fintozzi.ui.budgets.impl

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ActivityRetainedComponent
import dagger.multibindings.IntoSet
import dev.jmakovicka.fintozzi.ui.budgets.api.BudgetsNavKey

fun EntryProviderScope<NavKey>.budgetsEntryBuilder() {
    entry<BudgetsNavKey> {
        //TODO: Screen()
    }
}

@Module
@InstallIn(ActivityRetainedComponent::class)
object BudgetsModule {

    @IntoSet
    @Provides
    fun provideBudgetsEntryBuilder() : EntryProviderScope<NavKey>.() -> Unit = {
        budgetsEntryBuilder()
    }
}