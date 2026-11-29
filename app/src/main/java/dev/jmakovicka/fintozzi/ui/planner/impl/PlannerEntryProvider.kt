package dev.jmakovicka.fintozzi.ui.planner.impl

import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalResources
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
import dev.jmakovicka.fintozzi.ui.common.TotalsBreakdownScreen
import dev.jmakovicka.fintozzi.ui.entities.api.CurrencyListNavKey
import dev.jmakovicka.fintozzi.ui.navigation.EntryProviderInstaller
import dev.jmakovicka.fintozzi.ui.navigation.Navigator
import dev.jmakovicka.fintozzi.ui.planner.api.PlannerNavKey
import dev.jmakovicka.fintozzi.ui.planner.api.PlannerTotalsNavKey
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

internal fun EntryProviderScope<NavKey>.plannerEntryBuilder(
    navigator: Navigator,
) {
    entry<PlannerNavKey> {
        PlannerScreen(
            onNavigateBack = navigator::navigateBack,
            onOpenTransaction = { transactionId ->
                navigator.navigate(TransactionEditNavKey(transactionId = transactionId.value))
            },
            onOpenTotals = { period ->
                navigator.navigate(PlannerTotalsNavKey.from(period))
            },
            onSetupCurrencies = {
                navigator.navigate(CurrencyListNavKey)
            },
            onSetupAccounts = {
                navigator.navigate(AccountEditNavKey(accountId = null))
            },
        )
    }

    entry<PlannerTotalsNavKey> { key ->
        val viewModel = hiltViewModel<PlannerTotalsViewModel, PlannerTotalsViewModel.Factory>(
            key = "planner_totals_${key.presetName}_${key.customStartDate}_${key.customEndDate}",
            creationCallback = { factory -> factory.create(key) },
        )
        val uiState by viewModel.uiState.collectAsStateWithLifecycle()
        val dateRange by viewModel.dateRange.collectAsStateWithLifecycle()
        val locale = LocalLocale.current.platformLocale
        val resources = LocalResources.current
        val dateFormatter = remember(locale) {
            DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
        }
        val subtitle = remember(viewModel.period, dateRange, dateFormatter, resources) {
            formatPlannerPeriodBanner(
                period = viewModel.period,
                range = dateRange,
                dateFormatter = dateFormatter,
                resources = resources,
            )
        }
        TotalsBreakdownScreen(
            title = stringResource(R.string.planner_totals_title),
            subtitle = subtitle,
            uiState = uiState,
            onNavigateBack = navigator::navigateBack,
            itemCountLabel = { count ->
                pluralStringResource(R.plurals.planner_item_count, count, count)
            },
            emptySubtitle = stringResource(R.string.planner_totals_empty_subtitle),
        )
    }
}

@Module
@InstallIn(ActivityRetainedComponent::class)
object PlannerModule {

    @IntoSet
    @Provides
    fun providePlannerEntryBuilder(): EntryProviderInstaller = { navigator ->
        plannerEntryBuilder(navigator)
    }
}
