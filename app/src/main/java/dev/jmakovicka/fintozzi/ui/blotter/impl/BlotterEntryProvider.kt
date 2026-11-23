package dev.jmakovicka.fintozzi.ui.blotter.impl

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
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import dev.jmakovicka.fintozzi.ui.blotter.api.AccountBlotterNavKey
import dev.jmakovicka.fintozzi.ui.blotter.api.BlotterNavKey
import dev.jmakovicka.fintozzi.ui.blotter.api.BlotterTotalsNavKey
import dev.jmakovicka.fintozzi.ui.blotter.api.TransactionEditNavKey
import dev.jmakovicka.fintozzi.ui.blotter.api.TransactionEditorMode
import dev.jmakovicka.fintozzi.ui.common.TotalsBreakdownScreen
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
            onNewTemplateClick = { accountId ->
                navigator.navigate(
                    TransactionEditNavKey(
                        initialMode = TransactionEditorMode.TRANSACTION,
                        initialType = TransactionType.TEMPLATE,
                        preselectedAccountId = accountId?.value,
                    ),
                )
            },
            onTotalClick = { criteria, accountTitle ->
                navigator.navigate(
                    BlotterTotalsNavKey.from(
                        criteria = criteria,
                        accountTitle = accountTitle,
                        isAccountBlotter = false,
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
            onNewTemplateClick = { accountId ->
                navigator.navigate(
                    TransactionEditNavKey(
                        initialMode = TransactionEditorMode.TRANSACTION,
                        initialType = TransactionType.TEMPLATE,
                        preselectedAccountId = accountId?.value ?: key.accountId,
                    ),
                )
            },
            onTotalClick = { criteria, accountTitle ->
                navigator.navigate(
                    BlotterTotalsNavKey.from(
                        criteria = criteria,
                        accountTitle = accountTitle ?: key.accountTitle,
                        isAccountBlotter = true,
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
                    isUpdateBalanceMode = key.isUpdateBalanceMode,
                )
            },
        )
        TransactionEditScreen(
            viewModel = viewModel,
            onNavigateBack = navigator::navigateBack,
        )
    }
    entry<BlotterTotalsNavKey> { key ->
        val viewModel = hiltViewModel<BlotterTotalsViewModel, BlotterTotalsViewModel.Factory>(
            creationCallback = { factory -> factory.create(navKey = key) },
        )
        val uiState by viewModel.uiState.collectAsStateWithLifecycle()
        val accountTitle by viewModel.accountTitle.collectAsStateWithLifecycle()
        val criteria = viewModel.criteria

        val screenTitle = if (key.isAccountBlotter) {
            accountTitle ?: stringResource(R.string.totals_breakdown_blotter_title)
        } else {
            stringResource(R.string.totals_breakdown_blotter_title)
        }
        val screenSubtitle = when {
            key.isAccountBlotter -> stringResource(R.string.totals_breakdown_account_blotter_subtitle)
            criteria.isActive -> pluralStringResource(
                R.plurals.totals_breakdown_filtered_subtitle,
                criteria.activeCount,
                criteria.activeCount,
            )
            else -> stringResource(R.string.totals_breakdown_blotter_all_subtitle)
        }

        TotalsBreakdownScreen(
            title = screenTitle,
            subtitle = screenSubtitle,
            uiState = uiState,
            onNavigateBack = navigator::navigateBack,
            itemCountLabel = { count ->
                pluralStringResource(R.plurals.totals_breakdown_transaction_count, count, count)
            },
            emptySubtitle = stringResource(R.string.totals_breakdown_empty_blotter_subtitle),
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
