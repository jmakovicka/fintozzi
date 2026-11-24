package dev.jmakovicka.fintozzi.data.rates

import kotlinx.serialization.json.JsonObject
import retrofit2.http.GET
import retrofit2.http.Query

/**
 * Retrofit client for FreeCurrencyRates (`https://freecurrencyrates.com/`).
 *
 * Example request:
 * `GET api/action.php?s=fcr&iso=CZK-USD&f=EUR&v=1&do=cvals`
 *
 * Example response:
 * `{"updated":"1795542302","CZK":24.43286343366152,"USD":1.0950333868385034}`
 */
interface FreeCurrencyApi {

    @GET("api/action.php")
    suspend fun getRates(
        @Query("iso") toCodes: String,
        @Query("f") fromCode: String,
        @Query("s") source: String = "fcr",
        @Query("v") value: Int = 1,
        @Query("do") action: String = "cvals",
    ): JsonObject
}
