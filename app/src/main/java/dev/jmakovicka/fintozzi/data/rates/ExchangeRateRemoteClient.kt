package dev.jmakovicka.fintozzi.data.rates

import dev.jmakovicka.fintozzi.data.currency.ExchangeRatePairHelper
import dev.jmakovicka.fintozzi.data.preferences.ExchangeRateProvider
import dev.jmakovicka.fintozzi.db.entities.Currency
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import retrofit2.HttpException
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

data class DownloadedRate(
    val fromCurrency: Currency,
    val toCurrency: Currency,
    val rateDate: LocalDate,
    val rate: Double?,
    val errorMessage: String? = null,
) {
    val isSuccess: Boolean
        get() = rate != null && errorMessage == null
}

data class RatesDownloadSummary(
    val provider: ExchangeRateProvider,
    val results: List<DownloadedRate>,
) {
    val succeededCount: Int
        get() = results.count { it.isSuccess }

    val failedCount: Int
        get() = results.count { !it.isSuccess }
}

interface ExchangeRateRemoteClient {
    suspend fun fetchRate(
        fromCurrency: Currency,
        toCurrency: Currency,
        date: LocalDate,
        today: LocalDate,
    ): DownloadedRate

    suspend fun fetchAllRates(
        currencies: List<Currency>,
        today: LocalDate,
    ): List<DownloadedRate>
}

@Singleton
class FreeCurrencyRemoteClient @Inject constructor(
    private val api: FreeCurrencyApi,
) : ExchangeRateRemoteClient {

    override suspend fun fetchRate(
        fromCurrency: Currency,
        toCurrency: Currency,
        date: LocalDate,
        today: LocalDate,
    ): DownloadedRate {
        val fromCode = normalizeCode(fromCurrency.name)
        val toCode = normalizeCode(toCurrency.name)
        if (fromCode.isEmpty() || toCode.isEmpty()) {
            return failure(fromCurrency, toCurrency, today, "Invalid currency code")
        }

        return try {
            val response = api.getRates(toCodes = toCode, fromCode = fromCode)
            parseTargetRate(response, fromCurrency, toCurrency, toCode, today)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            failure(fromCurrency, toCurrency, today, formatError(e))
        }
    }

    override suspend fun fetchAllRates(
        currencies: List<Currency>,
        today: LocalDate,
    ): List<DownloadedRate> {
        if (currencies.size < 2) return emptyList()
        val results = ArrayList<DownloadedRate>()

        for (i in 0 until currencies.lastIndex) {
            val from = currencies[i]
            val targets = currencies.subList(i + 1, currencies.size)
            val fromCode = normalizeCode(from.name)
            if (fromCode.isEmpty()) {
                targets.forEach { target ->
                    results += failure(from, target, today, "Invalid currency code")
                }
                continue
            }

            if (targets.size == 1) {
                results += fetchRate(from, targets.first(), today, today)
                continue
            }

            val targetCodes = targets.map { normalizeCode(it.name) }
            if (targetCodes.any { it.isEmpty() }) {
                targets.forEach { target ->
                    results += fetchRate(from, target, today, today)
                }
                continue
            }

            // Try a single batched call (iso=CZK-USD); if any target is unknown FreeCurrency
            // returns HTTP 440, in which case we fall back to individual requests so valid pairs
            // still succeed.
            try {
                val response = api.getRates(
                    toCodes = targetCodes.joinToString("-"),
                    fromCode = fromCode,
                )
                targets.forEachIndexed { index, target ->
                    results += parseTargetRate(response, from, target, targetCodes[index], today)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: HttpException) {
                targets.forEach { target ->
                    results += fetchRate(from, target, today, today)
                }
            } catch (e: Exception) {
                val message = formatError(e)
                targets.forEach { target ->
                    results += failure(from, target, today, message)
                }
            }
        }

        return results
    }

    private fun parseTargetRate(
        response: JsonObject,
        fromCurrency: Currency,
        toCurrency: Currency,
        toCode: String,
        rateDate: LocalDate,
    ): DownloadedRate {
        val rawElement = response[toCode]
            ?: response.entries.firstOrNull { it.key.equals(toCode, ignoreCase = true) }?.value
        val parsed = (rawElement as? JsonPrimitive)?.content?.toDoubleOrNull()
        return if (parsed != null && ExchangeRatePairHelper.isValidRate(parsed)) {
            DownloadedRate(
                fromCurrency = fromCurrency,
                toCurrency = toCurrency,
                rateDate = rateDate,
                rate = parsed,
            )
        } else {
            failure(fromCurrency, toCurrency, rateDate, "Currency $toCode is not supported")
        }
    }

    private fun formatError(e: Exception): String = when (e) {
        is HttpException -> {
            val body = runCatching { e.response()?.errorBody()?.string()?.trim() }
                .getOrNull()
                ?.takeIf { it.isNotEmpty() && it.length <= 120 }
            body ?: "HTTP ${e.code()}"
        }
        else -> e.message?.takeIf { it.isNotBlank() } ?: e::class.simpleName.orEmpty()
    }
}

@Singleton
class FrankfurterRemoteClient @Inject constructor(
    private val api: FrankfurterApi,
) : ExchangeRateRemoteClient {

    override suspend fun fetchRate(
        fromCurrency: Currency,
        toCurrency: Currency,
        date: LocalDate,
        today: LocalDate,
    ): DownloadedRate {
        val fromCode = normalizeCode(fromCurrency.name)
        val toCode = normalizeCode(toCurrency.name)
        if (fromCode.isEmpty() || toCode.isEmpty()) {
            return failure(fromCurrency, toCurrency, date, "Invalid currency code")
        }

        return try {
            val response = api.getRate(
                base = fromCode,
                quote = toCode,
                date = if (date < today) date.toString() else null,
            )
            extractSingleRate(response, fromCurrency, toCurrency, fromCode, toCode, date)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            failure(fromCurrency, toCurrency, date, formatError(e, fromCode, toCode))
        }
    }

    override suspend fun fetchAllRates(
        currencies: List<Currency>,
        today: LocalDate,
    ): List<DownloadedRate> {
        if (currencies.size < 2) return emptyList()
        val results = ArrayList<DownloadedRate>()

        for (i in 0 until currencies.lastIndex) {
            val from = currencies[i]
            val targets = currencies.subList(i + 1, currencies.size)
            val fromCode = normalizeCode(from.name)
            if (fromCode.isEmpty()) {
                targets.forEach { target ->
                    results += failure(from, target, today, "Invalid currency code")
                }
                continue
            }

            if (targets.size == 1) {
                results += fetchRate(from, targets.first(), today, today)
                continue
            }

            val validTargets = targets.map { it to normalizeCode(it.name) }
            val queryQuotes = validTargets
                .map { it.second }
                .filter { it.isNotEmpty() }
                .distinct()
                .joinToString(",")

            if (queryQuotes.isEmpty()) {
                targets.forEach { target ->
                    results += failure(from, target, today, "Invalid currency code")
                }
                continue
            }

            // Try a single batched call (quotes=CZK,DOP); if any target is unsupported and the
            // API returns an HTTP error (e.g. 422 or 404), fall back to per-pair calls so valid
            // pairs still succeed.
            try {
                val rates = api.getRates(base = fromCode, quotes = queryQuotes)
                for ((target, targetCode) in validTargets) {
                    if (targetCode.isEmpty()) {
                        results += failure(from, target, today, "Invalid currency code")
                    } else {
                        results += extractTargetRate(rates, from, target, fromCode, targetCode, today)
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: HttpException) {
                targets.forEach { target ->
                    results += fetchRate(from, target, today, today)
                }
            } catch (e: Exception) {
                targets.forEach { target ->
                    val targetCode = normalizeCode(target.name)
                    results += failure(from, target, today, formatError(e, fromCode, targetCode))
                }
            }
        }

        return results
    }

    private fun extractSingleRate(
        rateRecord: FrankfurterRate,
        fromCurrency: Currency,
        toCurrency: Currency,
        fromCode: String,
        toCode: String,
        fallbackDate: LocalDate,
    ): DownloadedRate {
        val effectiveDate = parseResponseDate(rateRecord.date, fallback = fallbackDate)
        return if (ExchangeRatePairHelper.isValidRate(rateRecord.rate)) {
            DownloadedRate(
                fromCurrency = fromCurrency,
                toCurrency = toCurrency,
                rateDate = effectiveDate,
                rate = rateRecord.rate,
            )
        } else {
            failure(fromCurrency, toCurrency, effectiveDate, "No rate available for $fromCode/$toCode")
        }
    }

    private fun extractTargetRate(
        rates: List<FrankfurterRate>,
        fromCurrency: Currency,
        toCurrency: Currency,
        fromCode: String,
        toCode: String,
        fallbackDate: LocalDate,
    ): DownloadedRate {
        val matching = rates.firstOrNull {
            it.quote.equals(toCode, ignoreCase = true) &&
                (it.base.isEmpty() || it.base.equals(fromCode, ignoreCase = true))
        }
        return matching?.let {
            extractSingleRate(it, fromCurrency, toCurrency, fromCode, toCode, fallbackDate)
        } ?: failure(fromCurrency, toCurrency, fallbackDate, "No rate available for $fromCode/$toCode")
    }

    private fun parseResponseDate(raw: String, fallback: LocalDate): LocalDate =
        runCatching { LocalDate.parse(raw.trim()) }.getOrDefault(fallback)

    private fun formatError(
        e: Exception,
        fromCode: String,
        toCode: String,
    ): String = when (e) {
        is HttpException -> {
            val apiMessage = extractApiErrorMessage(e)
            when {
                apiMessage != null -> formatApiMessage(apiMessage, e.code(), fromCode, toCode)
                e.code() == 404 -> "No rate available for $fromCode/$toCode"
                else -> "HTTP ${e.code()}"
            }
        }
        else -> e.message?.takeIf { it.isNotBlank() } ?: e::class.simpleName.orEmpty()
    }

    private fun extractApiErrorMessage(e: HttpException): String? {
        val rawBody = runCatching { e.response()?.errorBody()?.string()?.trim() }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() }
            ?: return null
        val jsonMessage = runCatching {
            val obj = Json.parseToJsonElement(rawBody) as? JsonObject
            (obj?.get("message") as? JsonPrimitive)?.content?.trim()
        }.getOrNull()?.takeIf { it.isNotEmpty() }
        return jsonMessage ?: rawBody.takeIf { it.length <= 120 && !it.startsWith("<") }
    }

    private fun formatApiMessage(
        apiMessage: String,
        httpCode: Int,
        fromCode: String,
        toCode: String,
    ): String {
        if (apiMessage.startsWith("invalid currency:", ignoreCase = true)) {
            val codes = apiMessage.substringAfter(':').trim()
            if (codes.isNotEmpty()) {
                return if (',' !in codes) {
                    "Currency $codes is not supported"
                } else {
                    "Currencies $codes are not supported"
                }
            }
        }
        if (httpCode == 404 && apiMessage.equals("not found", ignoreCase = true)) {
            return "No rate available for $fromCode/$toCode"
        }
        return apiMessage.takeIf { it.length <= 120 } ?: "HTTP $httpCode"
    }
}

@Singleton
class FloatRatesRemoteClient @Inject constructor(
    private val api: FloatRatesApi,
) : ExchangeRateRemoteClient {

    override suspend fun fetchRate(
        fromCurrency: Currency,
        toCurrency: Currency,
        date: LocalDate,
        today: LocalDate,
    ): DownloadedRate {
        val fromCode = normalizeCode(fromCurrency.name)
        val toCode = normalizeCode(toCurrency.name)
        if (fromCode.isEmpty() || toCode.isEmpty()) {
            return failure(fromCurrency, toCurrency, today, "Invalid currency code")
        }

        return try {
            val feed = api.getDailyUsdRates()
            resolvePairRate(feed, fromCurrency, toCurrency, fromCode, toCode, today)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            failure(fromCurrency, toCurrency, today, formatError(e))
        }
    }

    override suspend fun fetchAllRates(
        currencies: List<Currency>,
        today: LocalDate,
    ): List<DownloadedRate> {
        if (currencies.size < 2) return emptyList()

        val feed = try {
            api.getDailyUsdRates()
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            val message = formatError(e)
            return buildList {
                for (i in 0 until currencies.lastIndex) {
                    val from = currencies[i]
                    for (j in i + 1 until currencies.size) {
                        add(failure(from, currencies[j], today, message))
                    }
                }
            }
        }

        return buildList {
            for (i in 0 until currencies.lastIndex) {
                val from = currencies[i]
                val fromCode = normalizeCode(from.name)
                for (j in i + 1 until currencies.size) {
                    val target = currencies[j]
                    val toCode = normalizeCode(target.name)
                    if (fromCode.isEmpty() || toCode.isEmpty()) {
                        add(failure(from, target, today, "Invalid currency code"))
                    } else {
                        add(resolvePairRate(feed, from, target, fromCode, toCode, today))
                    }
                }
            }
        }
    }

    private fun resolvePairRate(
        feed: Map<String, FloatRatesEntry>,
        fromCurrency: Currency,
        toCurrency: Currency,
        fromCode: String,
        toCode: String,
        rateDate: LocalDate,
    ): DownloadedRate {
        if (fromCode == toCode) {
            return DownloadedRate(
                fromCurrency = fromCurrency,
                toCurrency = toCurrency,
                rateDate = rateDate,
                rate = 1.0,
            )
        }

        val fromToUsd = if (fromCode == USD_CODE) {
            1.0
        } else {
            val entry = findEntry(feed, fromCode)
            val value = entry?.let {
                when {
                    ExchangeRatePairHelper.isValidRate(it.inverseRate) -> it.inverseRate
                    ExchangeRatePairHelper.isValidRate(it.rate) -> 1.0 / it.rate
                    else -> null
                }
            }
            value ?: return failure(fromCurrency, toCurrency, rateDate, "Currency $fromCode is not supported")
        }

        val usdToTarget = if (toCode == USD_CODE) {
            1.0
        } else {
            val entry = findEntry(feed, toCode)
            val value = entry?.let {
                when {
                    ExchangeRatePairHelper.isValidRate(it.rate) -> it.rate
                    ExchangeRatePairHelper.isValidRate(it.inverseRate) -> 1.0 / it.inverseRate
                    else -> null
                }
            }
            value ?: return failure(fromCurrency, toCurrency, rateDate, "Currency $toCode is not supported")
        }

        val combined = fromToUsd * usdToTarget
        return if (ExchangeRatePairHelper.isValidRate(combined)) {
            DownloadedRate(
                fromCurrency = fromCurrency,
                toCurrency = toCurrency,
                rateDate = rateDate,
                rate = combined,
            )
        } else {
            failure(fromCurrency, toCurrency, rateDate, "No rate available for $fromCode/$toCode")
        }
    }

    private fun findEntry(
        feed: Map<String, FloatRatesEntry>,
        upperCode: String,
    ): FloatRatesEntry? =
        feed[upperCode.lowercase(Locale.ROOT)]
            ?: feed.entries.firstOrNull { (key, entry) ->
                key.equals(upperCode, ignoreCase = true) ||
                    entry.code.equals(upperCode, ignoreCase = true)
            }?.value

    private fun formatError(e: Exception): String = when (e) {
        is HttpException -> {
            val body = runCatching { e.response()?.errorBody()?.string()?.trim() }
                .getOrNull()
                ?.takeIf { it.isNotEmpty() && it.length <= 120 && !it.startsWith("<") }
            body ?: "HTTP ${e.code()}"
        }
        else -> e.message?.takeIf { it.isNotBlank() } ?: e::class.simpleName.orEmpty()
    }

    private companion object {
        const val USD_CODE = "USD"
    }
}

private fun normalizeCode(code: String): String = code.trim().uppercase(Locale.ROOT)

private fun failure(
    fromCurrency: Currency,
    toCurrency: Currency,
    rateDate: LocalDate,
    message: String,
): DownloadedRate = DownloadedRate(
    fromCurrency = fromCurrency,
    toCurrency = toCurrency,
    rateDate = rateDate,
    rate = null,
    errorMessage = message,
)
