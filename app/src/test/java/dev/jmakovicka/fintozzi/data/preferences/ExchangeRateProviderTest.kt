package dev.jmakovicka.fintozzi.data.preferences

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ExchangeRateProviderTest {

    @Test
    fun `from storage key resolves canonical legacy and fallback values`() {
        assertEquals(ExchangeRateProvider.FREE_CURRENCY, ExchangeRateProvider.fromStorageKey("free_currency"))
        assertEquals(ExchangeRateProvider.FREE_CURRENCY, ExchangeRateProvider.fromStorageKey("FREE_CURRENCY"))
        assertEquals(ExchangeRateProvider.FREE_CURRENCY, ExchangeRateProvider.fromStorageKey("freeCurrency"))
        assertEquals(ExchangeRateProvider.FRANKFURTER, ExchangeRateProvider.fromStorageKey("frankfurter"))
        assertEquals(ExchangeRateProvider.FRANKFURTER, ExchangeRateProvider.fromStorageKey("FRANKFURTER"))
        assertEquals(ExchangeRateProvider.FLOAT_RATES, ExchangeRateProvider.fromStorageKey("float_rates"))
        assertEquals(ExchangeRateProvider.FLOAT_RATES, ExchangeRateProvider.fromStorageKey("FLOAT_RATES"))
        assertEquals(ExchangeRateProvider.FLOAT_RATES, ExchangeRateProvider.fromStorageKey("floatRates"))
        assertEquals(ExchangeRateProvider.DEFAULT, ExchangeRateProvider.fromStorageKey(null))
        assertEquals(ExchangeRateProvider.DEFAULT, ExchangeRateProvider.fromStorageKey(""))
        assertEquals(ExchangeRateProvider.DEFAULT, ExchangeRateProvider.fromStorageKey("unknown_provider"))
    }

    @Test
    fun `all providers have unique keys and HTTPS base URLs`() {
        val keys = ExchangeRateProvider.entries.map { it.storageKey }
        assertEquals(keys.size, keys.toSet().size)
        for (provider in ExchangeRateProvider.entries) {
            assertTrue(provider.baseUrl.startsWith("https://"), "Expected https baseUrl for $provider")
            assertTrue(provider.baseUrl.endsWith("/"), "Expected trailing slash for Retrofit baseUrl on $provider")
        }
    }
}
