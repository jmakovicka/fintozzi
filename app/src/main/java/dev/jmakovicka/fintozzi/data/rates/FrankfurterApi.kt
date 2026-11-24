package dev.jmakovicka.fintozzi.data.rates

import kotlinx.serialization.Serializable
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

@Serializable
data class FrankfurterRatesResponse(
    val amount: Double = 1.0,
    val base: String = "",
    val date: String = "",
    val rates: Map<String, Double> = emptyMap(),
)

/**
 * Retrofit client for the ECB-backed Frankfurter API (`https://api.frankfurter.dev/`).
 *
 * Example latest request:
 * `GET v1/latest?base=EUR&symbols=CZK,USD`
 *
 * Example historical request:
 * `GET v1/2025-01-15?base=EUR&symbols=CZK`
 */
interface FrankfurterApi {

    @GET("v1/latest")
    suspend fun getLatestRates(
        @Query("base") base: String,
        @Query("symbols") symbols: String,
    ): FrankfurterRatesResponse

    @GET("v1/{date}")
    suspend fun getHistoricalRates(
        @Path("date") dateIso: String,
        @Query("base") base: String,
        @Query("symbols") symbols: String,
    ): FrankfurterRatesResponse
}
