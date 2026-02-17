package dev.jmakovicka.fintozzi.ui

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.navigation3.runtime.NavKey
import dagger.hilt.android.scopes.ActivityRetainedScoped
import dev.jmakovicka.fintozzi.ui.account.api.AccountNavKey
import javax.inject.Inject

@ActivityRetainedScoped
class Navigator @Inject constructor() {
    val backStack: SnapshotStateList<NavKey> = mutableStateListOf(AccountNavKey)

    fun navigate(navKey: NavKey) {
        backStack.add(navKey)
    }

    fun navigateBack() {
        if (backStack.size > 1) {
            backStack.removeAt(backStack.lastIndex)
        }
    }
}
