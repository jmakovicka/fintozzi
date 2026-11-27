package dev.jmakovicka.fintozzi.data.rates

import kotlinx.serialization.Serializable
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

@Serializable
data class FrankfurterRate(
    val date: String = "",
    val base: String = "",
    val quote: String = "",
    val rate: Double = 0.0,
)

/**
 * Retrofit client for the Frankfurter v2 API (`https://api.frankfurter.dev/v2/openapi.json`),
 * which blends exchange rates published by multiple central banks.
 *
 * Example single-pair latest request:
 * `GET v2/rate/DOP/CZK`
 *
 * Example single-pair historical request:
 * `GET v2/rate/DOP/CZK?date=2025-01-15`
 *
 * Example batched latest request:
 * `GET v2/rates?base=EUR&quotes=CZK,DOP`
 */
interface FrankfurterApi {

    @GET("v2/rate/{base}/{quote}")
    suspend fun getRate(
        @Path("base") base: String,
        @Path("quote") quote: String,
        @Query("date") date: String? = null,
    ): FrankfurterRate

    @GET("v2/rates")
    suspend fun getRates(
        @Query("base") base: String,
        @Query("quotes") quotes: String? = null,
        @Query("date") date: String? = null,
    ): List<FrankfurterRate>
}
