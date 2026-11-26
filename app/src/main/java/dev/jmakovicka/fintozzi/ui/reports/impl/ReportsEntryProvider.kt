package dev.jmakovicka.fintozzi.ui.reports.impl

import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ActivityRetainedComponent
import dagger.multibindings.IntoSet
import dev.jmakovicka.fintozzi.data.reports.BarReportKind
import dev.jmakovicka.fintozzi.ui.account.api.AccountEditNavKey
import dev.jmakovicka.fintozzi.ui.blotter.api.FilteredBlotterNavKey
import dev.jmakovicka.fintozzi.ui.blotter.api.TransactionEditNavKey
import dev.jmakovicka.fintozzi.ui.blotter.api.TransactionEditorMode
import dev.jmakovicka.fintozzi.ui.entities.api.CurrencyListNavKey
import dev.jmakovicka.fintozzi.ui.navigation.EntryProviderInstaller
import dev.jmakovicka.fintozzi.ui.navigation.Navigator
import dev.jmakovicka.fintozzi.ui.reports.api.BarReportNavKey
import dev.jmakovicka.fintozzi.ui.reports.api.ReportsNavKey
import dev.jmakovicka.fintozzi.ui.reports.api.TotalsReportNavKey

internal fun EntryProviderScope<NavKey>.reportsEntryBuilder(
    navigator: Navigator,
) {
    entry<ReportsNavKey> {
        ReportsScreen(
            onOpenTotalsReport = {
                navigator.navigate(TotalsReportNavKey)
            },
            onOpenReport = { kind ->
                navigator.navigate(BarReportNavKey.from(kind = kind))
            },
            onSetupCurrencies = {
                navigator.navigate(CurrencyListNavKey)
            },
            onSetupAccounts = {
                navigator.navigate(AccountEditNavKey(accountId = null))
            },
            onCreateTransaction = {
                navigator.navigate(
                    TransactionEditNavKey(
                        initialMode = TransactionEditorMode.TRANSACTION,
                    ),
                )
            },
        )
    }
    entry<TotalsReportNavKey> {
        TotalsReportScreen(
            onNavigateBack = navigator::navigateBack,
        )
    }
    entry<BarReportNavKey> { key ->
        val viewModel = hiltViewModel<BarReportViewModel, BarReportViewModel.Factory>(
            creationCallback = { factory -> factory.create(navKey = key) },
        )
        BarReportScreen(
            viewModel = viewModel,
            onNavigateBack = navigator::navigateBack,
            onOpenSubCategories = { item, mode, filter ->
                navigator.navigate(
                    BarReportNavKey.from(
                        kind = BarReportKind.BY_CATEGORY,
                        criteria = filter,
                        parentCategoryId = item.entityId,
                        parentCategoryTitle = item.label,
                        initialMode = mode,
                    ),
                )
            },
            onOpenFilteredBlotter = { criteria, title ->
                navigator.navigate(
                    FilteredBlotterNavKey.from(
                        criteria = criteria,
                        title = title,
                    ),
                )
            },
        )
    }
}

@Module
@InstallIn(ActivityRetainedComponent::class)
object ReportsModule {

    @IntoSet
    @Provides
    fun provideReportsEntryBuilder(): EntryProviderInstaller = { navigator ->
        reportsEntryBuilder(navigator)
    }
}
