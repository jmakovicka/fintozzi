package dev.jmakovicka.fintozzi.data.rates

import dev.jmakovicka.fintozzi.data.currency.ExchangeRatePairHelper
import dev.jmakovicka.fintozzi.data.preferences.ExchangeRateProvider
import dev.jmakovicka.fintozzi.db.entities.Currency
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import retrofit2.HttpException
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
            val response = if (date < today) {
                api.getHistoricalRates(
                    dateIso = date.toString(),
                    base = fromCode,
                    symbols = toCode,
                )
            } else {
                api.getLatestRates(
                    base = fromCode,
                    symbols = toCode,
                )
            }
            val effectiveDate = parseResponseDate(response.date, fallback = date)
            extractTargetRate(response, fromCurrency, toCurrency, toCode, effectiveDate)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            failure(fromCurrency, toCurrency, date, formatError(e, fromCode))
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
            val querySymbols = validTargets
                .map { it.second }
                .filter { it.isNotEmpty() }
                .distinct()
                .joinToString(",")

            if (querySymbols.isEmpty()) {
                targets.forEach { target ->
                    results += failure(from, target, today, "Invalid currency code")
                }
                continue
            }

            // Try a single batched call (symbols=CZK,USD); if any target is unsupported and the
            // API returns an HTTP error (e.g. 404), fall back to per-pair calls so valid pairs
            // still succeed.
            try {
                val response = api.getLatestRates(base = fromCode, symbols = querySymbols)
                val effectiveDate = parseResponseDate(response.date, fallback = today)
                for ((target, targetCode) in validTargets) {
                    if (targetCode.isEmpty()) {
                        results += failure(from, target, effectiveDate, "Invalid currency code")
                    } else {
                        results += extractTargetRate(response, from, target, targetCode, effectiveDate)
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: HttpException) {
                targets.forEach { target ->
                    results += fetchRate(from, target, today, today)
                }
            } catch (e: Exception) {
                val message = formatError(e, fromCode)
                targets.forEach { target ->
                    results += failure(from, target, today, message)
                }
            }
        }

        return results
    }

    private fun extractTargetRate(
        response: FrankfurterRatesResponse,
        fromCurrency: Currency,
        toCurrency: Currency,
        toCode: String,
        rateDate: LocalDate,
    ): DownloadedRate {
        val rate = response.rates[toCode]
            ?: response.rates.entries.firstOrNull { it.key.equals(toCode, ignoreCase = true) }?.value
        return if (rate != null && ExchangeRatePairHelper.isValidRate(rate)) {
            DownloadedRate(
                fromCurrency = fromCurrency,
                toCurrency = toCurrency,
                rateDate = rateDate,
                rate = rate,
            )
        } else {
            failure(fromCurrency, toCurrency, rateDate, "Currency $toCode is not supported")
        }
    }

    private fun parseResponseDate(raw: String, fallback: LocalDate): LocalDate =
        runCatching { LocalDate.parse(raw.trim()) }.getOrDefault(fallback)

    private fun formatError(e: Exception, baseCode: String): String = when (e) {
        is HttpException -> if (e.code() == 404) {
            "Currency $baseCode is not supported"
        } else {
            "HTTP ${e.code()}"
        }
        else -> e.message?.takeIf { it.isNotBlank() } ?: e::class.simpleName.orEmpty()
    }
}

private fun normalizeCode(code: String): String = code.trim().uppercase()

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
