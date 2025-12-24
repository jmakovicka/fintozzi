package dev.jmakovicka.fintozzi

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Disabled

import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.TreeMap

class RetrofitUnitTest {
    // --- 1. Data Models ---

    data class FrankfurterResponse(
        @SerializedName("amount") val amount: Double,
        @SerializedName("base") val base: String,
        @SerializedName("start_date") val startDate: String,
        @SerializedName("end_date") val endDate: String,
        // Maps Date (String) -> Currency (String) -> Rate (Double)
        @SerializedName("rates") val rates: Map<String, Map<String, Double>>
    )

    // --- 2. Retrofit Interface ---

    interface FrankfurterApi {
        // Endpoint format: /v1/{startDate}..{endDate}
        @GET("v1/{startDate}..{endDate}")
        suspend fun getDailyRates(
            @Path("startDate") startDate: String,
            @Path("endDate") endDate: String,
            @Query("from") baseCurrency: String,
            @Query("to") targetCurrency: String
        ): FrankfurterResponse
    }

    @Disabled("Usage example only. Skip the test to avoid network requests.")
    @Test
    fun retrofit_example() {
        fun downloader() = runBlocking {
            val retrofit = Retrofit.Builder()
                .baseUrl("https://api.frankfurter.dev/") // Note the official API host
                .addConverterFactory(GsonConverterFactory.create())
                .build()

            val api = retrofit.create(FrankfurterApi::class.java)

            try {
                println("Starting download...")

                // Fetch data for the full year of 2024
                // 'from' = USD, 'to' = CZK
                val response = withContext(Dispatchers.IO) {
                    api.getDailyRates(
                        startDate = "2024-01-01",
                        endDate = "2024-01-31",
                        baseCurrency = "USD",
                        targetCurrency = "CZK"
                    )
                }

                // Sort by date (TreeMap automatically sorts keys)
                val sortedRates = TreeMap(response.rates)

                // Print results
                sortedRates.forEach { (date, currencyMap) ->
                    val rate = currencyMap["CZK"]
                    if (rate != null) {
                        println("Date: $date | 1 USD = $rate CZK")
                    }
                }

                println("Download complete. Total days: ${sortedRates.size}")

            } catch (e: Exception) {
                println("Error downloading rates $e")
            }
        }

        downloader()
    }
}