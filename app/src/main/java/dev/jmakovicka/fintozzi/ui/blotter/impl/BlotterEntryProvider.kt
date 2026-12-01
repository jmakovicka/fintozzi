package dev.jmakovicka.fintozzi.ui.blotter.impl

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterCriteria
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import dev.jmakovicka.fintozzi.ui.account.api.AccountEditNavKey
import dev.jmakovicka.fintozzi.ui.blotter.api.AccountBlotterNavKey
import dev.jmakovicka.fintozzi.ui.blotter.api.BlotterNavKey
import dev.jmakovicka.fintozzi.ui.blotter.api.BlotterTotalsNavKey
import dev.jmakovicka.fintozzi.ui.blotter.api.FilteredBlotterNavKey
import dev.jmakovicka.fintozzi.ui.blotter.api.MassOperationsNavKey
import dev.jmakovicka.fintozzi.ui.blotter.api.TransactionEditNavKey
import dev.jmakovicka.fintozzi.ui.blotter.api.TransactionEditorMode
import dev.jmakovicka.fintozzi.ui.common.TotalsBreakdownScreen
import dev.jmakovicka.fintozzi.ui.entities.api.CategoryEditNavKey
import dev.jmakovicka.fintozzi.ui.entities.api.CurrencyListNavKey
import dev.jmakovicka.fintozzi.ui.entities.api.PayeeEditNavKey
import dev.jmakovicka.fintozzi.ui.navigation.EntryProviderInstaller
import dev.jmakovicka.fintozzi.ui.navigation.Navigator

private const val TRANSACTION_EDIT_CREATED_PAYEE_RESULT_KEY = "transaction_edit_created_payee"
private const val TRANSACTION_EDIT_CREATED_CATEGORY_RESULT_KEY = "transaction_edit_created_category"
private const val TRANSACTION_EDIT_CREATED_SPLIT_CATEGORY_RESULT_KEY = "transaction_edit_created_split_category"

internal fun EntryProviderScope<NavKey>.blotterEntryBuilder(
    navigator: Navigator,
) {
    entry<BlotterNavKey> {
        BlotterDestination(navigator = navigator)
    }
    entry<AccountBlotterNavKey> { key ->
        BlotterDestination(
            navigator = navigator,
            fixedAccountId = key.accountId,
            initialAccountTitle = key.accountTitle,
            isFilterEnabled = false,
        )
    }
    entry<FilteredBlotterNavKey> { key ->
        BlotterDestination(
            navigator = navigator,
            initialFilter = key.toFilterCriteria(),
            initialAccountTitle = key.title,
            isFilterEnabled = true,
            onNavigateBack = navigator::navigateBack,
        )
    }
    entry<MassOperationsNavKey> { key ->
        BlotterDestination(
            navigator = navigator,
            initialFilter = key.toFilterCriteria(),
            isFilterEnabled = true,
            isMassOperationsMode = true,
            onNavigateBack = navigator::navigateBack,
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
        val createdPayeeId = navigator.peekResult(TRANSACTION_EDIT_CREATED_PAYEE_RESULT_KEY)
        LaunchedEffect(createdPayeeId) {
            if (createdPayeeId != null) {
                navigator.consumeResult(TRANSACTION_EDIT_CREATED_PAYEE_RESULT_KEY)
                viewModel.onCreatedPayeeReturned(PayeeId(createdPayeeId))
            }
        }
        val createdCategoryId = navigator.peekResult(TRANSACTION_EDIT_CREATED_CATEGORY_RESULT_KEY)
        LaunchedEffect(createdCategoryId) {
            if (createdCategoryId != null) {
                navigator.consumeResult(TRANSACTION_EDIT_CREATED_CATEGORY_RESULT_KEY)
                viewModel.onCreatedCategoryReturned(CategoryId(createdCategoryId), forSplit = false)
            }
        }
        val createdSplitCategoryId = navigator.peekResult(TRANSACTION_EDIT_CREATED_SPLIT_CATEGORY_RESULT_KEY)
        LaunchedEffect(createdSplitCategoryId) {
            if (createdSplitCategoryId != null) {
                navigator.consumeResult(TRANSACTION_EDIT_CREATED_SPLIT_CATEGORY_RESULT_KEY)
                viewModel.onCreatedCategoryReturned(CategoryId(createdSplitCategoryId), forSplit = true)
            }
        }

        TransactionEditScreen(
            viewModel = viewModel,
            onNavigateBack = {
                navigator.clearResult(TRANSACTION_EDIT_CREATED_PAYEE_RESULT_KEY)
                navigator.clearResult(TRANSACTION_EDIT_CREATED_CATEGORY_RESULT_KEY)
                navigator.clearResult(TRANSACTION_EDIT_CREATED_SPLIT_CATEGORY_RESULT_KEY)
                navigator.navigateBack()
            },
            onCreateNewPayee = { initialTitle ->
                navigator.clearResult(TRANSACTION_EDIT_CREATED_PAYEE_RESULT_KEY)
                navigator.navigate(
                    PayeeEditNavKey(
                        payeeId = null,
                        initialTitle = initialTitle,
                        resultKey = TRANSACTION_EDIT_CREATED_PAYEE_RESULT_KEY,
                    ),
                )
            },
            onCreateNewCategory = { initialType, initialTitle ->
                navigator.clearResult(TRANSACTION_EDIT_CREATED_CATEGORY_RESULT_KEY)
                navigator.navigate(
                    CategoryEditNavKey(
                        categoryId = null,
                        initialParentId = null,
                        initialType = initialType,
                        initialTitle = initialTitle,
                        resultKey = TRANSACTION_EDIT_CREATED_CATEGORY_RESULT_KEY,
                    ),
                )
            },
            onCreateNewSplitCategory = { initialType, initialTitle ->
                navigator.clearResult(TRANSACTION_EDIT_CREATED_SPLIT_CATEGORY_RESULT_KEY)
                navigator.navigate(
                    CategoryEditNavKey(
                        categoryId = null,
                        initialParentId = null,
                        initialType = initialType,
                        initialTitle = initialTitle,
                        resultKey = TRANSACTION_EDIT_CREATED_SPLIT_CATEGORY_RESULT_KEY,
                    ),
                )
            },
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
        val trimmedSearchQuery = key.searchQuery?.trim()?.takeIf(String::isNotEmpty)
        val screenSubtitle = when {
            trimmedSearchQuery != null && criteria.isActive && !key.isAccountBlotter -> pluralStringResource(
                R.plurals.totals_breakdown_filtered_subtitle,
                criteria.activeCount + 1,
                criteria.activeCount + 1,
            )
            trimmedSearchQuery != null -> stringResource(
                R.string.totals_breakdown_search_subtitle,
                trimmedSearchQuery,
            )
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

@Composable
private fun BlotterDestination(
    navigator: Navigator,
    fixedAccountId: Long? = null,
    initialFilter: BlotterFilterCriteria = BlotterFilterCriteria.EMPTY,
    initialAccountTitle: String? = null,
    isFilterEnabled: Boolean = true,
    isMassOperationsMode: Boolean = false,
    onNavigateBack: (() -> Unit)? = null,
) {
    val viewModel = hiltViewModel<BlotterViewModel, BlotterViewModel.Factory>(
        creationCallback = { factory ->
            factory.create(
                fixedAccountId = fixedAccountId,
                initialFilter = initialFilter,
                isMassOperationsMode = isMassOperationsMode,
            )
        },
    )
    BlotterScreen(
        viewModel = viewModel,
        initialAccountTitle = initialAccountTitle,
        isFilterEnabled = isFilterEnabled,
        isMassOperationsMode = isMassOperationsMode,
        onNavigateBack = onNavigateBack,
        onEditTransactionClick = { txId ->
            navigator.navigate(
                TransactionEditNavKey(
                    transactionId = txId.value,
                    preselectedAccountId = fixedAccountId,
                ),
            )
        },
        onNewTransactionClick = { accountId ->
            navigator.navigate(
                TransactionEditNavKey(
                    initialMode = TransactionEditorMode.TRANSACTION,
                    preselectedAccountId = accountId?.value ?: fixedAccountId,
                ),
            )
        },
        onNewTransferClick = { accountId ->
            navigator.navigate(
                TransactionEditNavKey(
                    initialMode = TransactionEditorMode.TRANSFER,
                    preselectedAccountId = accountId?.value ?: fixedAccountId,
                ),
            )
        },
        onNewTemplateClick = { accountId ->
            navigator.navigate(
                TransactionEditNavKey(
                    initialMode = TransactionEditorMode.TRANSACTION,
                    initialType = TransactionType.TEMPLATE,
                    preselectedAccountId = accountId?.value ?: fixedAccountId,
                ),
            )
        },
        onTotalClick = { criteria, accountTitle, searchQuery ->
            navigator.navigate(
                BlotterTotalsNavKey.from(
                    criteria = criteria,
                    accountTitle = accountTitle ?: initialAccountTitle,
                    isAccountBlotter = fixedAccountId != null,
                    searchQuery = searchQuery,
                ),
            )
        },
        onSetupCurrencies = {
            navigator.navigate(CurrencyListNavKey)
        },
        onSetupAccounts = {
            navigator.navigate(AccountEditNavKey(accountId = null))
        },
    )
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
