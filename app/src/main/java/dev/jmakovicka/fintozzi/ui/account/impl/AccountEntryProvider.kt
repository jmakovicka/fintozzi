package dev.jmakovicka.fintozzi.ui.account.impl

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ActivityRetainedComponent
import dagger.multibindings.IntoSet
import dev.jmakovicka.fintozzi.ui.account.api.AccountNavKey

fun EntryProviderScope<NavKey>.accountEntryBuilder() {
    entry< AccountNavKey> {
        //TODO: Screen()
    }
}

@Module
@InstallIn(ActivityRetainedComponent::class)
object AccountModule {

    @IntoSet
    @Provides
    fun provideAccountEntryBuilder() : EntryProviderScope<NavKey>.() -> Unit = {
        accountEntryBuilder()
    }
}