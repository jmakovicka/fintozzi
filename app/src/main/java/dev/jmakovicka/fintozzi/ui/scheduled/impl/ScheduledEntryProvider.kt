package dev.jmakovicka.fintozzi.ui.scheduled.impl

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ActivityRetainedComponent
import dagger.multibindings.IntoSet
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import dev.jmakovicka.fintozzi.ui.account.api.AccountEditNavKey
import dev.jmakovicka.fintozzi.ui.blotter.api.TransactionEditNavKey
import dev.jmakovicka.fintozzi.ui.blotter.api.TransactionEditorMode
import dev.jmakovicka.fintozzi.ui.entities.api.CurrencyListNavKey
import dev.jmakovicka.fintozzi.ui.navigation.EntryProviderInstaller
import dev.jmakovicka.fintozzi.ui.navigation.Navigator
import dev.jmakovicka.fintozzi.ui.scheduled.api.ScheduledListNavKey

internal fun EntryProviderScope<NavKey>.scheduledEntryBuilder(
    navigator: Navigator,
) {
    entry<ScheduledListNavKey> {
        ScheduledListScreen(
            onNavigateBack = navigator::navigateBack,
            onNewScheduledTransaction = {
                navigator.navigate(
                    TransactionEditNavKey(
                        initialMode = TransactionEditorMode.TRANSACTION,
                        initialType = TransactionType.SCHEDULED,
                    ),
                )
            },
            onNewScheduledTransfer = {
                navigator.navigate(
                    TransactionEditNavKey(
                        initialMode = TransactionEditorMode.TRANSFER,
                        initialType = TransactionType.SCHEDULED,
                    ),
                )
            },
            onEditScheduledTransaction = { transactionId ->
                navigator.navigate(TransactionEditNavKey(transactionId = transactionId.value))
            },
            onSetupCurrencies = {
                navigator.navigate(CurrencyListNavKey)
            },
            onSetupAccounts = {
                navigator.navigate(AccountEditNavKey(accountId = null))
            },
        )
    }
}

@Module
@InstallIn(ActivityRetainedComponent::class)
object ScheduledModule {

    @IntoSet
    @Provides
    fun provideScheduledEntryBuilder(): EntryProviderInstaller = { navigator ->
        scheduledEntryBuilder(navigator)
    }
}
