package dev.jmakovicka.fintozzi.data.rates

import kotlinx.serialization.Serializable
import retrofit2.http.GET

@Serializable
data class FloatRatesEntry(
    val code: String = "",
    val rate: Double = 0.0,
    val inverseRate: Double = 0.0,
    val date: String = "",
)

/**
 * Retrofit client for the FloatRates daily USD JSON feed
 * (`https://www.floatrates.com/daily/usd.json`).
 *
 * Each map key is a lowercase ISO-4217 currency code (e.g. `"eur"`, `"czk"`), where `rate` is
 * `1 USD -> currency` and `inverseRate` is `1 currency -> USD`.
 */
interface FloatRatesApi {

    @GET("daily/usd.json")
    suspend fun getDailyUsdRates(): Map<String, FloatRatesEntry>
}
