package dev.jmakovicka.fintozzi.data.preferences

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppPreferencesStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val prefs: SharedPreferences by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    @Volatile
    private var isProviderLoaded: Boolean = false

    private val _exchangeRateProvider = MutableStateFlow(ExchangeRateProvider.DEFAULT)
    val exchangeRateProvider: StateFlow<ExchangeRateProvider> = _exchangeRateProvider.asStateFlow()

    suspend fun loadExchangeRateProvider(): ExchangeRateProvider {
        if (isProviderLoaded) return _exchangeRateProvider.value
        val loaded = withContext(Dispatchers.IO) {
            ExchangeRateProvider.fromStorageKey(
                prefs.getString(KEY_EXCHANGE_RATE_PROVIDER, null),
            )
        }
        if (!isProviderLoaded) {
            _exchangeRateProvider.value = loaded
            isProviderLoaded = true
        }
        return _exchangeRateProvider.value
    }

    fun setExchangeRateProvider(provider: ExchangeRateProvider) {
        isProviderLoaded = true
        _exchangeRateProvider.value = provider
        prefs.edit {
            putString(KEY_EXCHANGE_RATE_PROVIDER, provider.storageKey)
        }
    }

    private companion object {
        const val PREFS_NAME = "app_preferences"
        const val KEY_EXCHANGE_RATE_PROVIDER = "exchange_rate_provider"
    }
}
