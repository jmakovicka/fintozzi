package dev.jmakovicka.fintozzi.data.rates

import dev.jmakovicka.fintozzi.data.currency.ExchangeRateEntry
import dev.jmakovicka.fintozzi.data.preferences.AppPreferencesStore
import dev.jmakovicka.fintozzi.data.preferences.ExchangeRateProvider
import dev.jmakovicka.fintozzi.data.repository.CurrencyRepository
import dev.jmakovicka.fintozzi.data.repository.ExchangeRateRepository
import dev.jmakovicka.fintozzi.db.entities.Currency
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock

@Singleton
class ExchangeRateDownloadService @Inject constructor(
    private val appPreferencesStore: AppPreferencesStore,
    private val currencyRepository: CurrencyRepository,
    private val exchangeRateRepository: ExchangeRateRepository,
    private val freeCurrencyClient: FreeCurrencyRemoteClient,
    private val frankfurterClient: FrankfurterRemoteClient,
    private val floatRatesClient: FloatRatesRemoteClient,
) {
    private fun clientFor(provider: ExchangeRateProvider): ExchangeRateRemoteClient =
        when (provider) {
            ExchangeRateProvider.FREE_CURRENCY -> freeCurrencyClient
            ExchangeRateProvider.FRANKFURTER -> frankfurterClient
            ExchangeRateProvider.FLOAT_RATES -> floatRatesClient
        }

    /**
     * Fetches a single rate for [fromCurrency] -> [toCurrency] on [date] using the configured
     * [ExchangeRateProvider]. Does not persist to the database so the editor can present the
     * fetched value for review before saving.
     */
    suspend fun downloadSingleRate(
        fromCurrency: Currency,
        toCurrency: Currency,
        date: LocalDate,
    ): DownloadedRate {
        val provider = appPreferencesStore.loadExchangeRateProvider()
        val today = currentLocalDate()
        return withContext(Dispatchers.IO) {
            clientFor(provider).fetchRate(
                fromCurrency = fromCurrency,
                toCurrency = toCurrency,
                date = date,
                today = today,
            )
        }
    }

    /**
     * Downloads latest exchange rates for every currency pair in the database using the configured
     * [ExchangeRateProvider], persists all successful rates (both direct and reciprocal), and
     * returns a summary of every attempted pair.
     */
    suspend fun downloadAllRates(): RatesDownloadSummary {
        val provider = appPreferencesStore.loadExchangeRateProvider()
        val currencies = currencyRepository.observeAllOrdered().first()
        if (currencies.size < 2) {
            return RatesDownloadSummary(provider = provider, results = emptyList())
        }

        val today = currentLocalDate()
        val downloaded = withContext(Dispatchers.IO) {
            clientFor(provider).fetchAllRates(
                currencies = currencies,
                today = today,
            )
        }

        val now = Clock.System.now()
        val entriesToSave = downloaded.mapNotNull { item ->
            val rate = item.rate
            if (item.isSuccess && rate != null) {
                ExchangeRateEntry(
                    fromCurrencyId = item.fromCurrency.id,
                    toCurrencyId = item.toCurrency.id,
                    rateDate = item.rateDate,
                    rate = rate,
                )
            } else {
                null
            }
        }
        exchangeRateRepository.saveRates(entries = entriesToSave, now = now)

        return RatesDownloadSummary(provider = provider, results = downloaded)
    }

    private fun currentLocalDate(): LocalDate =
        Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
}
