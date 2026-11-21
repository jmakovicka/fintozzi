package dev.jmakovicka.fintozzi.ui.blotter.impl

import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ActivityRetainedComponent
import dagger.multibindings.IntoSet
import dev.jmakovicka.fintozzi.ui.blotter.api.AccountBlotterNavKey
import dev.jmakovicka.fintozzi.ui.blotter.api.BlotterNavKey
import dev.jmakovicka.fintozzi.ui.navigation.EntryProviderInstaller

internal fun EntryProviderScope<NavKey>.blotterEntryBuilder() {
    entry<BlotterNavKey> {
        val viewModel = hiltViewModel<BlotterViewModel, BlotterViewModel.Factory>(
            creationCallback = { factory -> factory.create(fixedAccountId = null) },
        )
        BlotterScreen(viewModel = viewModel)
    }
    entry<AccountBlotterNavKey> { key ->
        val viewModel = hiltViewModel<BlotterViewModel, BlotterViewModel.Factory>(
            creationCallback = { factory -> factory.create(fixedAccountId = key.accountId) },
        )
        BlotterScreen(
            viewModel = viewModel,
            initialAccountTitle = key.accountTitle,
            isFilterEnabled = false,
        )
    }
}

@Module
@InstallIn(ActivityRetainedComponent::class)
object BlotterModule {

    @IntoSet
    @Provides
    fun provideBlotterEntryBuilder(): EntryProviderInstaller = { _ ->
        blotterEntryBuilder()
    }
}
