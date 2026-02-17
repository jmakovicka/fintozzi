package dev.jmakovicka.fintozzi.ui.account.impl

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.ui.Navigator
import dev.jmakovicka.fintozzi.ui.blotter.api.BlotterNavKey
import javax.inject.Inject

@HiltViewModel
class AccountViewModel @Inject constructor(
    private val navigator: Navigator
) : ViewModel() {

    fun onGoToBlotterClicked() {
        navigator.navigate(BlotterNavKey)
    }
}
