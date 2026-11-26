package dev.jmakovicka.fintozzi.ui.budgets.impl

import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalLocale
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
import dev.jmakovicka.fintozzi.ui.blotter.api.TransactionEditNavKey
import dev.jmakovicka.fintozzi.ui.blotter.api.TransactionEditorMode
import dev.jmakovicka.fintozzi.ui.budgets.api.BudgetBlotterNavKey
import dev.jmakovicka.fintozzi.ui.budgets.api.BudgetBlotterTotalsNavKey
import dev.jmakovicka.fintozzi.ui.budgets.api.BudgetEditNavKey
import dev.jmakovicka.fintozzi.ui.budgets.api.BudgetTotalsNavKey
import dev.jmakovicka.fintozzi.ui.budgets.api.BudgetsNavKey
import dev.jmakovicka.fintozzi.ui.common.TotalsBreakdownScreen
import dev.jmakovicka.fintozzi.ui.common.formatPeriodLabel
import dev.jmakovicka.fintozzi.ui.entities.api.CurrencyListNavKey
import dev.jmakovicka.fintozzi.ui.navigation.EntryProviderInstaller
import dev.jmakovicka.fintozzi.ui.navigation.Navigator
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

internal fun EntryProviderScope<NavKey>.budgetsEntryBuilder(
    navigator: Navigator,
) {
    entry<BudgetsNavKey> {
        BudgetsScreen(
            onBudgetClick = { budgetId, title ->
                navigator.navigate(
                    BudgetBlotterNavKey(
                        budgetId = budgetId.value,
                        budgetTitle = title,
                    ),
                )
            },
            onCreateBudgetClick = {
                navigator.navigate(BudgetEditNavKey())
            },
            onEditBudgetClick = { budgetId ->
                navigator.navigate(BudgetEditNavKey(budgetId = budgetId.value))
            },
            onTotalClick = { period ->
                navigator.navigate(BudgetTotalsNavKey.from(period))
            },
            onSetupCurrencies = {
                navigator.navigate(CurrencyListNavKey)
            },
            onSetupAccounts = {
                navigator.navigate(AccountEditNavKey(accountId = null))
            },
        )
    }

    entry<BudgetEditNavKey> { key ->
        val viewModel = hiltViewModel<BudgetEditViewModel, BudgetEditViewModel.Factory>(
            creationCallback = { factory -> factory.create(budgetId = key.budgetId) },
        )
        BudgetEditScreen(
            viewModel = viewModel,
            onNavigateBack = navigator::navigateBack,
        )
    }

    entry<BudgetBlotterNavKey> { key ->
        val viewModel = hiltViewModel<BudgetBlotterViewModel, BudgetBlotterViewModel.Factory>(
            creationCallback = { factory -> factory.create(budgetId = key.budgetId) },
        )
        BudgetBlotterScreen(
            viewModel = viewModel,
            initialTitle = key.budgetTitle,
            onNavigateBack = navigator::navigateBack,
            onTransactionClick = { txId ->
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
            onTotalClick = { budgetTitle ->
                navigator.navigate(
                    BudgetBlotterTotalsNavKey(
                        budgetId = key.budgetId,
                        budgetTitle = budgetTitle ?: key.budgetTitle,
                    ),
                )
            },
        )
    }

    entry<BudgetBlotterTotalsNavKey> { key ->
        val viewModel = hiltViewModel<BudgetBlotterTotalsViewModel, BudgetBlotterTotalsViewModel.Factory>(
            creationCallback = { factory -> factory.create(navKey = key) },
        )
        val uiState by viewModel.uiState.collectAsStateWithLifecycle()
        val locale = LocalLocale.current.platformLocale
        val dateFormatter = remember(locale) {
            DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
                .withLocale(locale)
                .withZone(ZoneId.systemDefault())
        }
        val dateRangeText = formatBudgetDateRange(uiState.startDate, uiState.endDate, dateFormatter)
        val screenTitle = uiState.budgetTitle ?: stringResource(R.string.budget_untitled)
        val screenSubtitle = if (dateRangeText != null) {
            stringResource(R.string.totals_breakdown_budget_blotter_period_subtitle, dateRangeText)
        } else {
            stringResource(R.string.totals_breakdown_budget_blotter_subtitle)
        }

        TotalsBreakdownScreen(
            title = screenTitle,
            subtitle = screenSubtitle,
            uiState = uiState.breakdown,
            onNavigateBack = navigator::navigateBack,
            itemCountLabel = { count ->
                pluralStringResource(R.plurals.totals_breakdown_transaction_count, count, count)
            },
            emptySubtitle = stringResource(R.string.budget_blotter_empty_subtitle),
        )
    }

    entry<BudgetTotalsNavKey> { key ->
        val viewModel = hiltViewModel<BudgetTotalsViewModel, BudgetTotalsViewModel.Factory>(
            creationCallback = { factory -> factory.create(navKey = key) },
        )
        val uiState by viewModel.uiState.collectAsStateWithLifecycle()
        val locale = LocalLocale.current.platformLocale
        val dateFormatter = remember(locale) {
            DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
                .withLocale(locale)
                .withZone(ZoneOffset.UTC)
        }
        val period = viewModel.period
        val subtitle = if (period != null) {
            stringResource(
                R.string.totals_breakdown_budgets_period_subtitle,
                formatPeriodLabel(period, dateFormatter),
            )
        } else {
            stringResource(R.string.totals_breakdown_budgets_all_subtitle)
        }

        TotalsBreakdownScreen(
            title = stringResource(R.string.totals_breakdown_budgets_title),
            subtitle = subtitle,
            uiState = uiState,
            onNavigateBack = navigator::navigateBack,
            itemCountLabel = { count ->
                pluralStringResource(R.plurals.totals_breakdown_budget_count, count, count)
            },
            emptySubtitle = stringResource(R.string.totals_breakdown_empty_budgets_subtitle),
        )
    }
}

@Module
@InstallIn(ActivityRetainedComponent::class)
object BudgetsModule {

    @IntoSet
    @Provides
    fun provideBudgetsEntryBuilder(): EntryProviderInstaller = { navigator ->
        budgetsEntryBuilder(navigator)
    }
}
