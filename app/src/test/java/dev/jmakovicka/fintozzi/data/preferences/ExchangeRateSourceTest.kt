package dev.jmakovicka.fintozzi.data.preferences

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ExchangeRateSourceTest {

    @Test
    fun `from storage key resolves canonical legacy and fallback values`() {
        assertEquals(
            ExchangeRateSource.EXCHANGE_RATES,
            ExchangeRateSource.fromStorageKey("exchange_rates"),
        )
        assertEquals(
            ExchangeRateSource.EXCHANGE_RATES,
            ExchangeRateSource.fromStorageKey("EXCHANGE_RATES"),
        )
        assertEquals(
            ExchangeRateSource.EXCHANGE_RATES,
            ExchangeRateSource.fromStorageKey("rates"),
        )
        assertEquals(
            ExchangeRateSource.HISTORICAL_TRANSACTIONS,
            ExchangeRateSource.fromStorageKey("historical_transactions"),
        )
        assertEquals(
            ExchangeRateSource.HISTORICAL_TRANSACTIONS,
            ExchangeRateSource.fromStorageKey("HISTORICAL_TRANSACTIONS"),
        )
        assertEquals(
            ExchangeRateSource.HISTORICAL_TRANSACTIONS,
            ExchangeRateSource.fromStorageKey("transactions"),
        )
        assertEquals(
            ExchangeRateSource.DEFAULT,
            ExchangeRateSource.fromStorageKey(null),
        )
        assertEquals(
            ExchangeRateSource.DEFAULT,
            ExchangeRateSource.fromStorageKey(""),
        )
        assertEquals(
            ExchangeRateSource.DEFAULT,
            ExchangeRateSource.fromStorageKey("   "),
        )
        assertEquals(
            ExchangeRateSource.DEFAULT,
            ExchangeRateSource.fromStorageKey("unknown_source"),
        )
    }

    @Test
    fun `all sources have unique storage keys`() {
        val keys = ExchangeRateSource.entries.map { it.storageKey }
        assertEquals(keys.size, keys.toSet().size)
    }
}
