package dev.jmakovicka.fintozzi.data.preferences

/**
 * Supported online exchange rate providers configurable in Preferences.
 *
 * API download integration will use [baseUrl] when implemented.
 */
enum class ExchangeRateProvider(
    val storageKey: String,
    val baseUrl: String,
) {
    /**
     * FreeCurrencyRates JSON API (`https://freecurrencyrates.com/api/action.php?...`),
     * ported from Financisto's `FreeCurrencyRateDownloader`.
     */
    FREE_CURRENCY(
        storageKey = "free_currency",
        baseUrl = "https://freecurrencyrates.com/",
    ),

    /**
     * Free central-bank-backed Frankfurter v2 API (`https://api.frankfurter.dev/v2/...`).
     */
    FRANKFURTER(
        storageKey = "frankfurter",
        baseUrl = "https://api.frankfurter.dev/",
    );

    companion object {
        val DEFAULT: ExchangeRateProvider = FREE_CURRENCY

        fun fromStorageKey(raw: String?): ExchangeRateProvider {
            if (raw.isNullOrBlank()) return DEFAULT
            val normalized = raw.trim()
            return entries.firstOrNull {
                it.storageKey.equals(normalized, ignoreCase = true) ||
                    it.name.equals(normalized, ignoreCase = true)
            } ?: when (normalized.lowercase()) {
                "freecurrency" -> FREE_CURRENCY
                else -> DEFAULT
            }
        }
    }
}
