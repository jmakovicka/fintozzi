package dev.jmakovicka.fintozzi.data.rates

import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException

class ExchangeRateRemoteClientTest {

    private val eur = Currency(id = CurrencyId(1L), name = "EUR", title = "Euro", symbol = "€")
    private val czk = Currency(id = CurrencyId(2L), name = "CZK", title = "Czech koruna", symbol = "Kč")
    private val usd = Currency(id = CurrencyId(3L), name = "USD", title = "US dollar", symbol = "$")
    private val unknown = Currency(id = CurrencyId(4L), name = "XXX", title = "Unknown", symbol = "X")

    private val today = LocalDate(2026, 11, 24)
    private val pastDate = LocalDate(2025, 1, 15)

    // region FreeCurrencyRemoteClient

    @Test
    fun freeCurrencyFetchRateParsesNumericAndStringValues() = runBlocking {
        val calls = mutableListOf<Pair<String, String>>()
        val api = object : FreeCurrencyApi {
            override suspend fun getRates(
                toCodes: String,
                fromCode: String,
                source: String,
                value: Int,
                action: String,
            ): JsonObject {
                calls += fromCode to toCodes
                return buildJsonObject {
                    put("updated", JsonPrimitive("1795542302"))
                    put("CZK", JsonPrimitive(24.43286))
                    put("usd", JsonPrimitive("1.09503"))
                }
            }
        }
        val client = FreeCurrencyRemoteClient(api)

        val lowerEur = eur.copy(name = " eur ")
        val czkRate = client.fetchRate(lowerEur, czk, date = pastDate, today = today)
        assertTrue(czkRate.isSuccess)
        assertEquals(24.43286, czkRate.rate!!, 1e-9)
        assertEquals(today, czkRate.rateDate)

        val usdRate = client.fetchRate(eur, usd, date = today, today = today)
        assertTrue(usdRate.isSuccess)
        assertEquals(1.09503, usdRate.rate!!, 1e-9)

        assertEquals(listOf("EUR" to "CZK", "EUR" to "USD"), calls)
    }

    @Test
    fun freeCurrencyFetchRateRejectsMissingOrZeroRate() = runBlocking {
        val api = object : FreeCurrencyApi {
            override suspend fun getRates(
                toCodes: String,
                fromCode: String,
                source: String,
                value: Int,
                action: String,
            ): JsonObject = buildJsonObject {
                put("CZK", JsonPrimitive(0.0))
            }
        }
        val client = FreeCurrencyRemoteClient(api)

        val zeroResult = client.fetchRate(eur, czk, date = today, today = today)
        assertFalse(zeroResult.isSuccess)
        assertNull(zeroResult.rate)
        assertEquals("Currency CZK is not supported", zeroResult.errorMessage)

        val missingResult = client.fetchRate(eur, usd, date = today, today = today)
        assertFalse(missingResult.isSuccess)
        assertEquals("Currency USD is not supported", missingResult.errorMessage)
    }

    @Test
    fun freeCurrencyFetchRateFormatsHttpErrorBodyAndIoException() = runBlocking {
        val httpApi = object : FreeCurrencyApi {
            override suspend fun getRates(
                toCodes: String,
                fromCode: String,
                source: String,
                value: Int,
                action: String,
            ): JsonObject {
                throw httpException(440, "Unknown currency: XXX")
            }
        }
        val httpResult = FreeCurrencyRemoteClient(httpApi).fetchRate(eur, unknown, today, today)
        assertFalse(httpResult.isSuccess)
        assertEquals("Unknown currency: XXX", httpResult.errorMessage)

        val ioApi = object : FreeCurrencyApi {
            override suspend fun getRates(
                toCodes: String,
                fromCode: String,
                source: String,
                value: Int,
                action: String,
            ): JsonObject {
                throw IOException("Network unreachable")
            }
        }
        val ioResult = FreeCurrencyRemoteClient(ioApi).fetchRate(eur, czk, today, today)
        assertFalse(ioResult.isSuccess)
        assertEquals("Network unreachable", ioResult.errorMessage)
    }

    @Test
    fun freeCurrencyFetchRateRethrowsCancellationException() {
        val api = object : FreeCurrencyApi {
            override suspend fun getRates(
                toCodes: String,
                fromCode: String,
                source: String,
                value: Int,
                action: String,
            ): JsonObject {
                throw CancellationException("Cancelled")
            }
        }
        assertThrows(CancellationException::class.java) {
            runBlocking {
                FreeCurrencyRemoteClient(api).fetchRate(eur, czk, today, today)
            }
        }
    }

    @Test
    fun freeCurrencyFetchAllRatesBatchesTargetsPerBase() = runBlocking {
        val calls = mutableListOf<Pair<String, String>>()
        val api = object : FreeCurrencyApi {
            override suspend fun getRates(
                toCodes: String,
                fromCode: String,
                source: String,
                value: Int,
                action: String,
            ): JsonObject {
                calls += fromCode to toCodes
                return when (fromCode to toCodes) {
                    "EUR" to "CZK-USD" -> buildJsonObject {
                        put("CZK", JsonPrimitive(24.43))
                        put("USD", JsonPrimitive(1.095))
                    }
                    "CZK" to "USD" -> buildJsonObject {
                        put("USD", JsonPrimitive(0.0448))
                    }
                    else -> error("Unexpected call: $fromCode -> $toCodes")
                }
            }
        }

        val results = FreeCurrencyRemoteClient(api).fetchAllRates(listOf(eur, czk, usd), today)
        assertEquals(3, results.size)
        assertTrue(results.all { it.isSuccess })
        assertEquals(24.43, results[0].rate!!, 1e-9)
        assertEquals(1.095, results[1].rate!!, 1e-9)
        assertEquals(0.0448, results[2].rate!!, 1e-9)
        assertEquals(listOf("EUR" to "CZK-USD", "CZK" to "USD"), calls)
    }

    @Test
    fun freeCurrencyFetchAllRatesFallsBackPerPairOnHttp440() = runBlocking {
        val calls = mutableListOf<Pair<String, String>>()
        val api = object : FreeCurrencyApi {
            override suspend fun getRates(
                toCodes: String,
                fromCode: String,
                source: String,
                value: Int,
                action: String,
            ): JsonObject {
                calls += fromCode to toCodes
                if (toCodes.contains("XXX")) {
                    throw httpException(440, "Unknown currency: XXX")
                }
                return when (fromCode to toCodes) {
                    "EUR" to "CZK" -> buildJsonObject { put("CZK", JsonPrimitive(24.5)) }
                    else -> error("Unexpected call: $fromCode -> $toCodes")
                }
            }
        }

        val results = FreeCurrencyRemoteClient(api).fetchAllRates(listOf(eur, czk, unknown), today)
        assertEquals(3, results.size)

        // EUR -> CZK succeeded via per-pair fallback
        assertEquals(eur.id, results[0].fromCurrency.id)
        assertEquals(czk.id, results[0].toCurrency.id)
        assertTrue(results[0].isSuccess)
        assertEquals(24.5, results[0].rate!!, 1e-9)

        // EUR -> XXX failed cleanly
        assertEquals(eur.id, results[1].fromCurrency.id)
        assertEquals(unknown.id, results[1].toCurrency.id)
        assertFalse(results[1].isSuccess)
        assertEquals("Unknown currency: XXX", results[1].errorMessage)

        // CZK -> XXX failed cleanly
        assertEquals(czk.id, results[2].fromCurrency.id)
        assertEquals(unknown.id, results[2].toCurrency.id)
        assertFalse(results[2].isSuccess)
        assertEquals("Unknown currency: XXX", results[2].errorMessage)

        assertEquals(
            listOf(
                "EUR" to "CZK-XXX",
                "EUR" to "CZK",
                "EUR" to "XXX",
                "CZK" to "XXX",
            ),
            calls,
        )
    }

    // endregion

    // region FrankfurterRemoteClient

    @Test
    fun frankfurterFetchRateRoutesLatestVsHistoricalAndUsesResponseDate() = runBlocking {
        val latestCalls = mutableListOf<Pair<String, String>>()
        val historicalCalls = mutableListOf<Triple<String, String, String>>()
        val api = object : FrankfurterApi {
            override suspend fun getLatestRates(base: String, symbols: String): FrankfurterRatesResponse {
                latestCalls += base to symbols
                return FrankfurterRatesResponse(
                    amount = 1.0,
                    base = base,
                    date = "2026-11-23",
                    rates = mapOf("CZK" to 24.428),
                )
            }

            override suspend fun getHistoricalRates(
                dateIso: String,
                base: String,
                symbols: String,
            ): FrankfurterRatesResponse {
                historicalCalls += Triple(dateIso, base, symbols)
                return FrankfurterRatesResponse(
                    amount = 1.0,
                    base = base,
                    date = "2025-01-15",
                    rates = mapOf("CZK" to 25.218),
                )
            }
        }

        val client = FrankfurterRemoteClient(api)

        val latest = client.fetchRate(eur, czk, date = today, today = today)
        assertTrue(latest.isSuccess)
        assertEquals(24.428, latest.rate!!, 1e-9)
        assertEquals(LocalDate(2026, 11, 23), latest.rateDate)

        val historical = client.fetchRate(eur, czk, date = pastDate, today = today)
        assertTrue(historical.isSuccess)
        assertEquals(25.218, historical.rate!!, 1e-9)
        assertEquals(LocalDate(2025, 1, 15), historical.rateDate)

        assertEquals(listOf("EUR" to "CZK"), latestCalls)
        assertEquals(listOf(Triple("2025-01-15", "EUR", "CZK")), historicalCalls)
    }

    @Test
    fun frankfurterFetchRateHandlesHttp404AndOmittedTarget() = runBlocking {
        val api = object : FrankfurterApi {
            override suspend fun getLatestRates(base: String, symbols: String): FrankfurterRatesResponse {
                if (base == "XXX") {
                    throw httpException(404, """{"message":"not found"}""")
                }
                return FrankfurterRatesResponse(
                    amount = 1.0,
                    base = base,
                    date = "2026-11-24",
                    rates = emptyMap(),
                )
            }

            override suspend fun getHistoricalRates(
                dateIso: String,
                base: String,
                symbols: String,
            ): FrankfurterRatesResponse = error("Not expected")
        }

        val client = FrankfurterRemoteClient(api)

        val unsupportedBase = client.fetchRate(unknown, eur, today, today)
        assertFalse(unsupportedBase.isSuccess)
        assertEquals("Currency XXX is not supported", unsupportedBase.errorMessage)

        val unsupportedTarget = client.fetchRate(eur, unknown, today, today)
        assertFalse(unsupportedTarget.isSuccess)
        assertEquals("Currency XXX is not supported", unsupportedTarget.errorMessage)
    }

    @Test
    fun frankfurterFetchRateRethrowsCancellationException() {
        val api = object : FrankfurterApi {
            override suspend fun getLatestRates(base: String, symbols: String): FrankfurterRatesResponse {
                throw CancellationException("Cancelled")
            }

            override suspend fun getHistoricalRates(
                dateIso: String,
                base: String,
                symbols: String,
            ): FrankfurterRatesResponse = error("Not expected")
        }

        assertThrows(CancellationException::class.java) {
            runBlocking {
                FrankfurterRemoteClient(api).fetchRate(eur, czk, today, today)
            }
        }
    }

    @Test
    fun frankfurterFetchAllRatesBatchesSymbolsAndMarksOmittedAsUnsupported() = runBlocking {
        val calls = mutableListOf<Pair<String, String>>()
        val api = object : FrankfurterApi {
            override suspend fun getLatestRates(base: String, symbols: String): FrankfurterRatesResponse {
                calls += base to symbols
                return when (base) {
                    "EUR" -> FrankfurterRatesResponse(
                        amount = 1.0,
                        base = "EUR",
                        date = "2026-11-24",
                        rates = mapOf("CZK" to 24.428),
                    )
                    "CZK" -> FrankfurterRatesResponse(
                        amount = 1.0,
                        base = "CZK",
                        date = "2026-11-24",
                        rates = emptyMap(),
                    )
                    else -> error("Unexpected base $base")
                }
            }

            override suspend fun getHistoricalRates(
                dateIso: String,
                base: String,
                symbols: String,
            ): FrankfurterRatesResponse = error("Not expected")
        }

        val results = FrankfurterRemoteClient(api).fetchAllRates(listOf(eur, czk, unknown), today)
        assertEquals(3, results.size)

        assertTrue(results[0].isSuccess)
        assertEquals(24.428, results[0].rate!!, 1e-9)

        assertFalse(results[1].isSuccess)
        assertEquals("Currency XXX is not supported", results[1].errorMessage)

        assertFalse(results[2].isSuccess)
        assertEquals("Currency XXX is not supported", results[2].errorMessage)

        assertEquals(listOf("EUR" to "CZK,XXX", "CZK" to "XXX"), calls)
    }

    @Test
    fun frankfurterFetchAllRatesFallsBackPerTargetOnBatchHttp404() = runBlocking {
        val calls = mutableListOf<Pair<String, String>>()
        val api = object : FrankfurterApi {
            override suspend fun getLatestRates(base: String, symbols: String): FrankfurterRatesResponse {
                calls += base to symbols
                if ("XXX" in symbols.split(",")) {
                    throw httpException(404, """{"message":"not found"}""")
                }
                return FrankfurterRatesResponse(
                    amount = 1.0,
                    base = base,
                    date = "2026-11-24",
                    rates = mapOf("CZK" to 24.428),
                )
            }

            override suspend fun getHistoricalRates(
                dateIso: String,
                base: String,
                symbols: String,
            ): FrankfurterRatesResponse = error("Not expected")
        }

        val results = FrankfurterRemoteClient(api).fetchAllRates(listOf(eur, czk, unknown), today)
        assertEquals(3, results.size)

        assertTrue(results[0].isSuccess)
        assertEquals(24.428, results[0].rate!!, 1e-9)

        assertFalse(results[1].isSuccess)
        assertFalse(results[2].isSuccess)

        assertEquals(
            listOf(
                "EUR" to "CZK,XXX",
                "EUR" to "CZK",
                "EUR" to "XXX",
                "CZK" to "XXX",
            ),
            calls,
        )
    }

    @Test
    fun frankfurterResponseDeserializesLiveApiPayload() {
        val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }
        val payload = """{"amount":1.0,"base":"EUR","date":"2026-11-24","rates":{"CZK":24.428,"USD":1.0963}}"""
        val decoded = json.decodeFromString<FrankfurterRatesResponse>(payload)
        assertEquals(1.0, decoded.amount, 0.0)
        assertEquals("EUR", decoded.base)
        assertEquals("2026-11-24", decoded.date)
        assertEquals(24.428, decoded.rates["CZK"]!!, 0.0)
        assertEquals(1.0963, decoded.rates["USD"]!!, 0.0)
    }

    // endregion

    private fun httpException(code: Int, body: String): HttpException =
        HttpException(Response.error<Any>(code, body.toResponseBody("text/plain".toMediaType())))
}
