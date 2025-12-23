Please give me a Kotlin code snippet, intended to use within an Android application, that downloads and prints daily USD/CZK exchange rates for year 2024 from https://frankfurter.dev/ . Use retrofit (https://square.github.io/retrofit/)

Here is the Kotlin code snippet to achieve this.

This solution uses **Retrofit** for networking and **Gson** for JSON parsing. Since the API returns dynamic keys (dates) in the `rates` object, a `Map<String, Map<String, Double>>` is the most robust way to parse the data without writing a custom deserializer.

### 1. Add Dependencies (build.gradle.kts)
Add these to your module-level `build.gradle.kts` file:

```kotlin
dependencies {
    // Retrofit & Gson Converter
    implementation("com.squareup.retrofit2:retrofit:2.9.0")
    implementation("com.squareup.retrofit2:converter-gson:2.9.0")
    
    // Coroutines (standard in modern Android projects)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.6.2")
}
```

### 2. Android Manifest
Ensure you have internet permission in `AndroidManifest.xml`:

```xml
<uses-permission android:name="android.permission.INTERNET" />
```

### 3. Kotlin Implementation
You can place this code in a separate file or directly in your Activity for testing.

```kotlin
//import android.os.Bundle
//import android.util.Log
//import androidx.appcompat.app.AppCompatActivity
//import androidx.lifecycle.lifecycleScope
//import com.google.gson.annotations.SerializedName
//import kotlinx.coroutines.Dispatchers
//import kotlinx.coroutines.launch
//import kotlinx.coroutines.withContext
//import retrofit2.Retrofit
//import retrofit2.converter.gson.GsonConverterFactory
//import retrofit2.http.GET
//import retrofit2.http.Path
//import retrofit2.http.Query
//import java.util.TreeMap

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

// --- 3. Usage Example (MainActivity) ---

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // setContentView(R.layout.activity_main)

        downloadAndPrintRates()
    }

    private fun downloadAndPrintRates() {
        // Create Retrofit instance
        val retrofit = Retrofit.Builder()
            .baseUrl("https://api.frankfurter.dev/") // Note the official API host
            .addConverterFactory(GsonConverterFactory.create())
            .build()

        val api = retrofit.create(FrankfurterApi::class.java)

        // Launch in a coroutine
        lifecycleScope.launch {
            try {
                Log.d("Frankfurter", "Starting download...")
                
                // Fetch data for the full year of 2024
                // 'from' = USD, 'to' = CZK
                val response = withContext(Dispatchers.IO) {
                    api.getDailyRates(
                        startDate = "2024-01-01", 
                        endDate = "2024-12-31", 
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
                        Log.i("Frankfurter", "Date: $date | 1 USD = $rate CZK")
                    }
                }
                
                Log.d("Frankfurter", "Download complete. Total days: ${sortedRates.size}")

            } catch (e: Exception) {
                Log.e("Frankfurter", "Error downloading rates", e)
            }
        }
    }
}
```

### Explanation of Key Parts
1.  **Base URL**: We use `https://api.frankfurter.dev/`.
2.  **Endpoint**: The `@GET("v1/{startDate}..{endDate}")` annotation matches the Frankfurter time-series syntax.
3.  **Dynamic Map**: The JSON response has dates as keys (e.g., `"2024-01-02": { "CZK": 22.5 }`). Using `Map<String, Map<String, Double>>` handles this dynamic structure perfectly.
4.  **TreeMap**: The `rates` map from Gson is not guaranteed to be ordered. Wrapping it in a `TreeMap` ensures the logs print in chronological order.
