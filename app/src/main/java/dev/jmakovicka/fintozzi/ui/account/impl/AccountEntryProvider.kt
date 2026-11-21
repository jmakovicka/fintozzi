package dev.jmakovicka.fintozzi.ui.account.impl

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ActivityRetainedComponent
import dagger.multibindings.IntoSet
import dev.jmakovicka.fintozzi.ui.account.api.AccountNavKey
import dev.jmakovicka.fintozzi.ui.blotter.api.AccountBlotterNavKey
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
