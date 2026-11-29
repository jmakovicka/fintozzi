package dev.jmakovicka.fintozzi.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.jmakovicka.fintozzi.data.preferences.ExchangeRateProvider
import dev.jmakovicka.fintozzi.data.rates.FloatRatesApi
import dev.jmakovicka.fintozzi.data.rates.FrankfurterApi
import dev.jmakovicka.fintozzi.data.rates.FreeCurrencyApi
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Named
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    private const val TIMEOUT_SECONDS = 15L
    private const val JSON_MEDIA_TYPE = "application/json; charset=UTF-8"

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient =
        OkHttpClient.Builder()
            .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()

    @Provides
    @Singleton
    @Named("networkJson")
    fun provideNetworkJson(): Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    @Provides
    @Singleton
    fun provideFreeCurrencyApi(
        okHttpClient: OkHttpClient,
        @Named("networkJson") json: Json,
    ): FreeCurrencyApi = Retrofit.Builder()
        .baseUrl(ExchangeRateProvider.FREE_CURRENCY.baseUrl)
        .client(okHttpClient)
        .addConverterFactory(json.asConverterFactory(JSON_MEDIA_TYPE.toMediaType()))
        .build()
        .create(FreeCurrencyApi::class.java)

    @Provides
    @Singleton
    fun provideFrankfurterApi(
        okHttpClient: OkHttpClient,
        @Named("networkJson") json: Json,
    ): FrankfurterApi = Retrofit.Builder()
        .baseUrl(ExchangeRateProvider.FRANKFURTER.baseUrl)
        .client(okHttpClient)
        .addConverterFactory(json.asConverterFactory(JSON_MEDIA_TYPE.toMediaType()))
        .build()
        .create(FrankfurterApi::class.java)

    @Provides
    @Singleton
    fun provideFloatRatesApi(
        okHttpClient: OkHttpClient,
        @Named("networkJson") json: Json,
    ): FloatRatesApi = Retrofit.Builder()
        .baseUrl(ExchangeRateProvider.FLOAT_RATES.baseUrl)
        .client(okHttpClient)
        .addConverterFactory(json.asConverterFactory(JSON_MEDIA_TYPE.toMediaType()))
        .build()
        .create(FloatRatesApi::class.java)
}
