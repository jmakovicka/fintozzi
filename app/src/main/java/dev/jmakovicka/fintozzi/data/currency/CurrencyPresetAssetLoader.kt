package dev.jmakovicka.fintozzi.data.currency

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStreamReader
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CurrencyPresetAssetLoader @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    @Volatile
    private var cached: List<CurrencyPreset>? = null

    suspend fun loadPresets(): List<CurrencyPreset> {
        cached?.let { return it }
        return withContext(Dispatchers.IO) {
            cached?.let { return@withContext it }
            val loaded = context.assets.open(ASSET_FILE_NAME).use { stream ->
                InputStreamReader(stream, Charsets.UTF_8).use(CurrencyPresetParser::parse)
            }
            cached = loaded
            loaded
        }
    }

    companion object {
        const val ASSET_FILE_NAME: String = "currencies.csv"
    }
}
