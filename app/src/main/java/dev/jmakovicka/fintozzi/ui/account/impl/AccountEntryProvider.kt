package dev.jmakovicka.fintozzi.ui.account.impl

import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ActivityRetainedComponent
import dagger.multibindings.IntoSet
import dev.jmakovicka.fintozzi.ui.account.api.AccountEditNavKey
import dev.jmakovicka.fintozzi.ui.account.api.AccountNavKey
import dev.jmakovicka.fintozzi.ui.blotter.api.AccountBlotterNavKey
import dev.jmakovicka.fintozzi.ui.blotter.api.TransactionEditNavKey
import dev.jmakovicka.fintozzi.ui.blotter.api.TransactionEditorMode
import dev.jmakovicka.fintozzi.ui.navigation.EntryProviderInstaller
import dev.jmakovicka.fintozzi.ui.navigation.Navigator

internal fun EntryProviderScope<NavKey>.accountEntryBuilder(
    navigator: Navigator,
) {
    entry<AccountNavKey> {
        AccountScreen(
            onAccountClick = { accountId, accountTitle ->
                navigator.navigate(
                    AccountBlotterNavKey(
                        accountId = accountId.value,
                        accountTitle = accountTitle,
                    ),
                )
            },
            onCreateAccountClick = {
                navigator.navigate(AccountEditNavKey(accountId = null))
            },
            onEditAccountClick = { accountId ->
                navigator.navigate(AccountEditNavKey(accountId = accountId.value))
            },
            onNewTransactionClick = { accountId ->
                navigator.navigate(
                    TransactionEditNavKey(
                        initialMode = TransactionEditorMode.TRANSACTION,
                        preselectedAccountId = accountId.value,
                    ),
                )
            },
            onNewTransferClick = { accountId ->
                navigator.navigate(
                    TransactionEditNavKey(
                        initialMode = TransactionEditorMode.TRANSFER,
                        preselectedAccountId = accountId.value,
                    ),
                )
            },
        )
    }
    entry<AccountEditNavKey> { key ->
        val viewModel = hiltViewModel<AccountEditViewModel, AccountEditViewModel.Factory> { factory ->
            factory.create(accountId = key.accountId)
        }
        AccountEditScreen(
            viewModel = viewModel,
            onNavigateBack = navigator::navigateBack,
        )
    }
}

@Module
@InstallIn(ActivityRetainedComponent::class)
object AccountModule {

    @IntoSet
    @Provides
    fun provideAccountEntryBuilder(): EntryProviderInstaller = { navigator ->
        accountEntryBuilder(navigator)
    }
}
