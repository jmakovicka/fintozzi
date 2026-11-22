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
import dev.jmakovicka.fintozzi.ui.blotter.api.TransactionEditNavKey
import dev.jmakovicka.fintozzi.ui.blotter.api.TransactionEditorMode
import dev.jmakovicka.fintozzi.ui.navigation.EntryProviderInstaller
import dev.jmakovicka.fintozzi.ui.navigation.Navigator

internal fun EntryProviderScope<NavKey>.blotterEntryBuilder(
    navigator: Navigator,
) {
    entry<BlotterNavKey> {
        val viewModel = hiltViewModel<BlotterViewModel, BlotterViewModel.Factory>(
            creationCallback = { factory -> factory.create(fixedAccountId = null) },
        )
        BlotterScreen(
            viewModel = viewModel,
            onEditTransactionClick = { txId ->
                navigator.navigate(TransactionEditNavKey(transactionId = txId.value))
            },
            onNewTransactionClick = { accountId ->
                navigator.navigate(
                    TransactionEditNavKey(
                        initialMode = TransactionEditorMode.TRANSACTION,
                        preselectedAccountId = accountId?.value,
                    ),
                )
            },
            onNewTransferClick = { accountId ->
                navigator.navigate(
                    TransactionEditNavKey(
                        initialMode = TransactionEditorMode.TRANSFER,
                        preselectedAccountId = accountId?.value,
                    ),
                )
            },
        )
    }
    entry<AccountBlotterNavKey> { key ->
        val viewModel = hiltViewModel<BlotterViewModel, BlotterViewModel.Factory>(
            creationCallback = { factory -> factory.create(fixedAccountId = key.accountId) },
        )
        BlotterScreen(
            viewModel = viewModel,
            initialAccountTitle = key.accountTitle,
            isFilterEnabled = false,
            onEditTransactionClick = { txId ->
                navigator.navigate(TransactionEditNavKey(transactionId = txId.value))
            },
            onNewTransactionClick = { accountId ->
                navigator.navigate(
                    TransactionEditNavKey(
                        initialMode = TransactionEditorMode.TRANSACTION,
                        preselectedAccountId = accountId?.value ?: key.accountId,
                    ),
                )
            },
            onNewTransferClick = { accountId ->
                navigator.navigate(
                    TransactionEditNavKey(
                        initialMode = TransactionEditorMode.TRANSFER,
                        preselectedAccountId = accountId?.value ?: key.accountId,
                    ),
                )
            },
        )
    }
    entry<TransactionEditNavKey> { key ->
        val viewModel = hiltViewModel<TransactionEditViewModel, TransactionEditViewModel.Factory>(
            creationCallback = { factory ->
                factory.create(
                    transactionId = key.transactionId,
                    initialMode = key.initialMode,
                    initialType = key.initialType,
                    preselectedAccountId = key.preselectedAccountId,
                )
            },
        )
        TransactionEditScreen(
            viewModel = viewModel,
            onNavigateBack = navigator::navigateBack,
        )
    }
}

@Module
@InstallIn(ActivityRetainedComponent::class)
object BlotterModule {

    @IntoSet
    @Provides
    fun provideBlotterEntryBuilder(): EntryProviderInstaller = { navigator ->
        blotterEntryBuilder(navigator)
    }
}
