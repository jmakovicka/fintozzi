package dev.jmakovicka.fintozzi.ui.account.impl

import androidx.compose.runtime.getValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ActivityRetainedComponent
import dagger.multibindings.IntoSet
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.ui.account.api.AccountEditNavKey
import dev.jmakovicka.fintozzi.ui.account.api.AccountNavKey
import dev.jmakovicka.fintozzi.ui.account.api.AccountTotalsNavKey
import dev.jmakovicka.fintozzi.ui.blotter.api.AccountBlotterNavKey
import dev.jmakovicka.fintozzi.ui.blotter.api.TransactionEditNavKey
import dev.jmakovicka.fintozzi.ui.blotter.api.TransactionEditorMode
import dev.jmakovicka.fintozzi.ui.common.TotalsBreakdownScreen
import dev.jmakovicka.fintozzi.ui.entities.api.CurrencyListNavKey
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
            onUpdateBalanceClick = { accountId ->
                navigator.navigate(
                    TransactionEditNavKey(
                        initialMode = TransactionEditorMode.TRANSACTION,
                        preselectedAccountId = accountId.value,
                        isUpdateBalanceMode = true,
                    ),
                )
            },
            onTotalClick = {
                navigator.navigate(AccountTotalsNavKey)
            },
            onSetupCurrencies = {
                navigator.navigate(CurrencyListNavKey)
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
    entry<AccountTotalsNavKey> {
        val viewModel = hiltViewModel<AccountTotalsViewModel>()
        val uiState by viewModel.uiState.collectAsStateWithLifecycle()
        TotalsBreakdownScreen(
            title = stringResource(R.string.totals_breakdown_accounts_title),
            subtitle = stringResource(R.string.totals_breakdown_accounts_subtitle),
            uiState = uiState,
            onNavigateBack = navigator::navigateBack,
            itemCountLabel = { count ->
                pluralStringResource(R.plurals.totals_breakdown_account_count, count, count)
            },
            emptySubtitle = stringResource(R.string.totals_breakdown_empty_accounts_subtitle),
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
