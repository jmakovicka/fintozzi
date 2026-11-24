package dev.jmakovicka.fintozzi.ui.preferences.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.preferences.AppPreferencesStore
import dev.jmakovicka.fintozzi.data.preferences.ExchangeRateProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

internal data class PreferencesUiState(
    val exchangeRateProvider: ExchangeRateProvider = ExchangeRateProvider.DEFAULT,
)

@HiltViewModel
internal class PreferencesViewModel @Inject constructor(
    private val appPreferencesStore: AppPreferencesStore,
) : ViewModel() {

    val uiState: StateFlow<PreferencesUiState> = appPreferencesStore.exchangeRateProvider
        .map { provider -> PreferencesUiState(exchangeRateProvider = provider) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = PreferencesUiState(
                exchangeRateProvider = appPreferencesStore.exchangeRateProvider.value,
            ),
        )

    init {
        viewModelScope.launch {
            try {
                appPreferencesStore.loadExchangeRateProvider()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                // Keep default provider on read failure
            }
        }
    }

    fun onExchangeRateProviderSelected(provider: ExchangeRateProvider) {
        appPreferencesStore.setExchangeRateProvider(provider)
    }
}
