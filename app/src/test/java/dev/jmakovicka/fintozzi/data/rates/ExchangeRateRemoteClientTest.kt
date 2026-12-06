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
    private val dop = Currency(id = CurrencyId(4L), name = "DOP", title = "Dominican peso", symbol = "RD$")
    private val unknown = Currency(id = CurrencyId(5L), name = "XXX", title = "Unknown", symbol = "X")

    private val today = LocalDate(2026, 11, 24)
    private val pastDate = LocalDate(2025, 1, 15)

    // region FreeCurrencyRemoteClient

    @Test
    fun `FreeCurrency fetch rate parses numeric and string values`() = runBlocking {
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
    fun `FreeCurrency fetch rate rejects missing or zero rate`() = runBlocking {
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
    fun `FreeCurrency fetch rate formats HTTP error body and IOException`() = runBlocking {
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
    fun `FreeCurrency fetch rate rethrows CancellationException`() {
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
    fun `FreeCurrency fetch all rates batches targets per base`() = runBlocking {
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
    fun `FreeCurrency fetch all rates falls back per pair on HTTP 440`() = runBlocking {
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
    fun `Frankfurter fetch rate routes latest vs historical and uses response date`() = runBlocking {
        val calls = mutableListOf<Triple<String, String, String?>>()
        val api = object : FrankfurterApi {
            override suspend fun getRate(base: String, quote: String, date: String?): FrankfurterRate {
                calls += Triple(base, quote, date)
                return when (Triple(base, quote, date)) {
                    Triple("DOP", "CZK", null) -> FrankfurterRate(
                        date = "2026-11-23",
                        base = "DOP",
                        quote = "CZK",
                        rate = 0.3674,
                    )
                    Triple("DOP", "CZK", "2025-01-15") -> FrankfurterRate(
                        date = "2025-01-15",
                        base = "DOP",
                        quote = "CZK",
                        rate = 0.39767,
                    )
                    else -> error("Unexpected call: $base/$quote date=$date")
                }
            }

            override suspend fun getRates(
                base: String,
                quotes: String?,
                date: String?,
            ): List<FrankfurterRate> = error("Not expected")
        }

        val client = FrankfurterRemoteClient(api)

        val latest = client.fetchRate(dop, czk, date = today, today = today)
        assertTrue(latest.isSuccess)
        assertEquals(0.3674, latest.rate!!, 1e-9)
        assertEquals(LocalDate(2026, 11, 23), latest.rateDate)

        val historical = client.fetchRate(dop, czk, date = pastDate, today = today)
        assertTrue(historical.isSuccess)
        assertEquals(0.39767, historical.rate!!, 1e-9)
        assertEquals(LocalDate(2025, 1, 15), historical.rateDate)

        assertEquals(
            listOf(
                Triple("DOP", "CZK", null),
                Triple("DOP", "CZK", "2025-01-15"),
            ),
            calls,
        )
    }

    @Test
    fun `Frankfurter fetch rate handles HTTP 422 invalid currency and HTTP 404 not found`() = runBlocking {
        val api = object : FrankfurterApi {
            override suspend fun getRate(base: String, quote: String, date: String?): FrankfurterRate {
                if (base == "XXX") {
                    throw httpException(422, """{"status":422,"message":"invalid currency: XXX"}""")
                }
                if (quote == "XXX") {
                    throw httpException(422, """{"status":422,"message":"invalid currency: XXX"}""")
                }
                throw httpException(404, """{"status":404,"message":"not found"}""")
            }

            override suspend fun getRates(
                base: String,
                quotes: String?,
                date: String?,
            ): List<FrankfurterRate> = error("Not expected")
        }

        val client = FrankfurterRemoteClient(api)

        val unsupportedBase = client.fetchRate(unknown, eur, today, today)
        assertFalse(unsupportedBase.isSuccess)
        assertEquals("Currency XXX is not supported", unsupportedBase.errorMessage)

        val unsupportedTarget = client.fetchRate(eur, unknown, today, today)
        assertFalse(unsupportedTarget.isSuccess)
        assertEquals("Currency XXX is not supported", unsupportedTarget.errorMessage)

        val unavailablePair = client.fetchRate(dop, czk, pastDate, today)
        assertFalse(unavailablePair.isSuccess)
        assertEquals("No rate available for DOP/CZK", unavailablePair.errorMessage)
    }

    @Test
    fun `Frankfurter fetch rate rethrows CancellationException`() {
        val api = object : FrankfurterApi {
            override suspend fun getRate(base: String, quote: String, date: String?): FrankfurterRate {
                throw CancellationException("Cancelled")
            }

            override suspend fun getRates(
                base: String,
                quotes: String?,
                date: String?,
            ): List<FrankfurterRate> = error("Not expected")
        }

        assertThrows(CancellationException::class.java) {
            runBlocking {
                FrankfurterRemoteClient(api).fetchRate(eur, czk, today, today)
            }
        }
    }

    @Test
    fun `Frankfurter fetch all rates batches quotes and marks omitted as unavailable`() = runBlocking {
        val batchCalls = mutableListOf<Pair<String, String?>>()
        val singleCalls = mutableListOf<Pair<String, String>>()
        val api = object : FrankfurterApi {
            override suspend fun getRate(base: String, quote: String, date: String?): FrankfurterRate {
                singleCalls += base to quote
                return FrankfurterRate(
                    date = "2026-11-24",
                    base = base,
                    quote = quote,
                    rate = 0.3674,
                )
            }

            override suspend fun getRates(
                base: String,
                quotes: String?,
                date: String?,
            ): List<FrankfurterRate> {
                batchCalls += base to quotes
                return when (base) {
                    "EUR" -> listOf(
                        FrankfurterRate(date = "2026-11-24", base = "EUR", quote = "CZK", rate = 24.45),
                        FrankfurterRate(date = "2026-11-23", base = "EUR", quote = "DOP", rate = 66.55),
                    )
                    "CZK" -> listOf(
                        FrankfurterRate(date = "2026-11-24", base = "CZK", quote = "DOP", rate = 2.7218),
                    )
                    else -> error("Unexpected base $base")
                }
            }
        }

        val results = FrankfurterRemoteClient(api).fetchAllRates(listOf(eur, czk, dop, unknown), today)
        assertEquals(6, results.size)

        // EUR -> CZK
        assertTrue(results[0].isSuccess)
        assertEquals(24.45, results[0].rate!!, 1e-9)
        assertEquals(LocalDate(2026, 11, 24), results[0].rateDate)

        // EUR -> DOP (with its own per-record date)
        assertTrue(results[1].isSuccess)
        assertEquals(66.55, results[1].rate!!, 1e-9)
        assertEquals(LocalDate(2026, 11, 23), results[1].rateDate)

        // EUR -> XXX (omitted from batch response)
        assertFalse(results[2].isSuccess)
        assertEquals("No rate available for EUR/XXX", results[2].errorMessage)

        // CZK -> DOP
        assertTrue(results[3].isSuccess)
        assertEquals(2.7218, results[3].rate!!, 1e-9)

        // CZK -> XXX (omitted from batch response)
        assertFalse(results[4].isSuccess)
        assertEquals("No rate available for CZK/XXX", results[4].errorMessage)

        // DOP -> XXX (single-target call)
        assertTrue(results[5].isSuccess)

        assertEquals(
            listOf(
                "EUR" to "CZK,DOP,XXX",
                "CZK" to "DOP,XXX",
            ),
            batchCalls,
        )
        assertEquals(listOf("DOP" to "XXX"), singleCalls)
    }

    @Test
    fun `Frankfurter fetch all rates falls back per target on batch HTTP 422`() = runBlocking {
        val batchCalls = mutableListOf<Pair<String, String?>>()
        val singleCalls = mutableListOf<Pair<String, String>>()
        val api = object : FrankfurterApi {
            override suspend fun getRate(base: String, quote: String, date: String?): FrankfurterRate {
                singleCalls += base to quote
                if (quote == "XXX") {
                    throw httpException(422, """{"status":422,"message":"invalid currency: XXX"}""")
                }
                return FrankfurterRate(
                    date = "2026-11-24",
                    base = base,
                    quote = quote,
                    rate = 24.45,
                )
            }

            override suspend fun getRates(
                base: String,
                quotes: String?,
                date: String?,
            ): List<FrankfurterRate> {
                batchCalls += base to quotes
                if (quotes != null && "XXX" in quotes.split(",")) {
                    throw httpException(422, """{"status":422,"message":"invalid currency: XXX"}""")
                }
                error("Unexpected batch call: $base -> $quotes")
            }
        }

        val results = FrankfurterRemoteClient(api).fetchAllRates(listOf(eur, czk, unknown), today)
        assertEquals(3, results.size)

        assertTrue(results[0].isSuccess)
        assertEquals(24.45, results[0].rate!!, 1e-9)

        assertFalse(results[1].isSuccess)
        assertEquals("Currency XXX is not supported", results[1].errorMessage)

        assertFalse(results[2].isSuccess)
        assertEquals("Currency XXX is not supported", results[2].errorMessage)

        assertEquals(listOf("EUR" to "CZK,XXX"), batchCalls)
        assertEquals(
            listOf(
                "EUR" to "CZK",
                "EUR" to "XXX",
                "CZK" to "XXX",
            ),
            singleCalls,
        )
    }

    @Test
    fun `Frankfurter v2 responses deserialize live API payloads`() {
        val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }
        val singlePayload = """{"date":"2026-11-27","base":"DOP","quote":"CZK","rate":0.3674}"""
        val single = json.decodeFromString<FrankfurterRate>(singlePayload)
        assertEquals("2026-11-27", single.date)
        assertEquals("DOP", single.base)
        assertEquals("CZK", single.quote)
        assertEquals(0.3674, single.rate, 0.0)

        val listPayload =
            """[{"date":"2026-11-27","base":"EUR","quote":"CZK","rate":24.45},{"date":"2026-11-27","base":"EUR","quote":"DOP","rate":66.55}]"""
        val list = json.decodeFromString<List<FrankfurterRate>>(listPayload)
        assertEquals(2, list.size)
        assertEquals("CZK", list[0].quote)
        assertEquals(24.45, list[0].rate, 0.0)
        assertEquals("DOP", list[1].quote)
        assertEquals(66.55, list[1].rate, 0.0)
    }

    // endregion

    // region FloatRatesRemoteClient

    @Test
    fun `FloatRates fetch rate computes USD and cross-currency rates`() = runBlocking {
        val feed = mapOf(
            "eur" to FloatRatesEntry(code = "EUR", rate = 0.91324, inverseRate = 1.09500),
            "czk" to FloatRatesEntry(code = "CZK", rate = 22.3125, inverseRate = 0.044818),
        )
        val api = object : FloatRatesApi {
            override suspend fun getDailyUsdRates(): Map<String, FloatRatesEntry> = feed
        }
        val client = FloatRatesRemoteClient(api)

        val usdToEur = client.fetchRate(usd, eur, date = pastDate, today = today)
        assertTrue(usdToEur.isSuccess)
        assertEquals(0.91324, usdToEur.rate!!, 1e-9)
        assertEquals(today, usdToEur.rateDate)

        val eurToUsd = client.fetchRate(eur, usd, date = today, today = today)
        assertTrue(eurToUsd.isSuccess)
        assertEquals(1.09500, eurToUsd.rate!!, 1e-9)

        val eurToCzk = client.fetchRate(eur, czk, date = today, today = today)
        assertTrue(eurToCzk.isSuccess)
        assertEquals(1.09500 * 22.3125, eurToCzk.rate!!, 1e-9)
    }

    @Test
    fun `FloatRates fetch all rates uses single request and handles unsupported currencies`() = runBlocking {
        var callCount = 0
        val feed = mapOf(
            "eur" to FloatRatesEntry(code = "EUR", rate = 0.9, inverseRate = 1.111111),
            "czk" to FloatRatesEntry(code = "CZK", rate = 22.5, inverseRate = 0.044444),
        )
        val api = object : FloatRatesApi {
            override suspend fun getDailyUsdRates(): Map<String, FloatRatesEntry> {
                callCount++
                return feed
            }
        }

        val results = FloatRatesRemoteClient(api).fetchAllRates(listOf(usd, eur, czk, unknown), today)
        assertEquals(1, callCount)
        assertEquals(6, results.size)

        // USD -> EUR, USD -> CZK, EUR -> CZK succeed; pairs with XXX fail
        assertTrue(results[0].isSuccess)
        assertEquals(0.9, results[0].rate!!, 1e-9)
        assertTrue(results[1].isSuccess)
        assertEquals(22.5, results[1].rate!!, 1e-9)
        assertFalse(results[2].isSuccess)
        assertEquals("Currency XXX is not supported", results[2].errorMessage)
        assertTrue(results[3].isSuccess)
        assertEquals(1.111111 * 22.5, results[3].rate!!, 1e-9)
        assertFalse(results[4].isSuccess)
        assertEquals("Currency XXX is not supported", results[4].errorMessage)
        assertFalse(results[5].isSuccess)
        assertEquals("Currency XXX is not supported", results[5].errorMessage)
    }

    @Test
    fun `FloatRates propagates cancellation and formats errors`() {
        val cancelApi = object : FloatRatesApi {
            override suspend fun getDailyUsdRates(): Map<String, FloatRatesEntry> {
                throw CancellationException("cancelled")
            }
        }
        assertThrows(CancellationException::class.java) {
            runBlocking { FloatRatesRemoteClient(cancelApi).fetchRate(usd, eur, today, today) }
        }
        assertThrows(CancellationException::class.java) {
            runBlocking { FloatRatesRemoteClient(cancelApi).fetchAllRates(listOf(usd, eur), today) }
        }

        val ioApi = object : FloatRatesApi {
            override suspend fun getDailyUsdRates(): Map<String, FloatRatesEntry> {
                throw IOException("network unreachable")
            }
        }
        val ioResult = runBlocking { FloatRatesRemoteClient(ioApi).fetchRate(usd, eur, today, today) }
        assertFalse(ioResult.isSuccess)
        assertEquals("network unreachable", ioResult.errorMessage)
    }

    @Test
    fun `FloatRates response deserializes live API payload`() {
        val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }
        val payload = """
            {
              "eur": {
                "code": "EUR",
                "alphaCode": "EUR",
                "numericCode": "978",
                "name": "Euro",
                "rate": 0.91324,
                "date": "Sun, 9 Aug 2026 11:55:01 GMT",
                "inverseRate": 1.095
              }
            }
        """.trimIndent()
        val parsed = json.decodeFromString<Map<String, FloatRatesEntry>>(payload)
        assertEquals(1, parsed.size)
        val entry = parsed["eur"]!!
        assertEquals("EUR", entry.code)
        assertEquals(0.91324, entry.rate, 0.0)
        assertEquals(1.095, entry.inverseRate, 0.0)
    }

    // endregion

    private fun httpException(code: Int, body: String): HttpException =
        HttpException(Response.error<Any>(code, body.toResponseBody("text/plain".toMediaType())))
}
