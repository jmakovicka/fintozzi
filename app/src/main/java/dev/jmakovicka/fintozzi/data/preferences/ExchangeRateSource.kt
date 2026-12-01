package dev.jmakovicka.fintozzi.data.preferences

import java.util.Locale

/**
 * Preferred source used to prefill the initial exchange rate when entering a
 * multi-currency transaction or transfer.
 */
enum class ExchangeRateSource(
    val storageKey: String,
) {
    /**
     * Prefer the latest saved rate from the Exchange Rates table (falling back
     * to historical transactions if no saved rate is available).
     */
    EXCHANGE_RATES(storageKey = "exchange_rates"),

    /**
     * Prefer the rate derived from the most recent matching historical transaction
     * or transfer (falling back to saved exchange rates if none exists).
     */
    HISTORICAL_TRANSACTIONS(storageKey = "historical_transactions");

    companion object {
        val DEFAULT: ExchangeRateSource = EXCHANGE_RATES

        fun fromStorageKey(raw: String?): ExchangeRateSource {
            if (raw.isNullOrBlank()) return DEFAULT
            val normalized = raw.trim()
            return entries.firstOrNull {
                it.storageKey.equals(normalized, ignoreCase = true) ||
                    it.name.equals(normalized, ignoreCase = true)
            } ?: when (normalized.lowercase(Locale.ROOT)) {
                "rates" -> EXCHANGE_RATES
                "transactions" -> HISTORICAL_TRANSACTIONS
                else -> DEFAULT
            }
        }
    }
}
