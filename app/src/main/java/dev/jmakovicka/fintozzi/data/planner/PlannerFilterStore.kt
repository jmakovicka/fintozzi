package dev.jmakovicka.fintozzi.data.planner

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

internal object PlannerPeriodCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Serializable
    private data class Payload(
        val preset: PlannerPeriodPreset = PlannerPeriodPreset.THIS_MONTH,
        val startDate: String? = null,
        val endDate: String? = null,
    )

    fun encode(period: PlannerPeriod): String {
        val payload = when (period) {
            is PlannerPeriod.Preset -> Payload(preset = period.preset)
            is PlannerPeriod.Custom -> Payload(
                preset = PlannerPeriodPreset.CUSTOM,
                startDate = period.startDate.toString(),
                endDate = period.endDate.toString(),
            )
        }
        return json.encodeToString(Payload.serializer(), payload)
    }

    fun decode(raw: String?): PlannerPeriod {
        if (raw.isNullOrBlank()) return PlannerPeriod.DEFAULT
        return try {
            val payload = json.decodeFromString(Payload.serializer(), raw)
            if (payload.preset == PlannerPeriodPreset.CUSTOM) {
                val start = payload.startDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                val end = payload.endDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                if (start != null && end != null) {
                    PlannerPeriod.Custom(startDate = start, endDate = end)
                } else {
                    PlannerPeriod.DEFAULT
                }
            } else {
                PlannerPeriod.Preset(payload.preset)
            }
        } catch (_: SerializationException) {
            PlannerPeriod.DEFAULT
        } catch (_: IllegalArgumentException) {
            PlannerPeriod.DEFAULT
        }
    }
}

@Singleton
class PlannerFilterStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val prefs: SharedPreferences by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    @Volatile
    private var cachedPeriod: PlannerPeriod? = null

    fun peek(): PlannerPeriod? = cachedPeriod

    suspend fun load(): PlannerPeriod {
        cachedPeriod?.let { return it }
        return withContext(Dispatchers.IO) {
            val loaded = PlannerPeriodCodec.decode(prefs.getString(KEY_PERIOD, null))
            cachedPeriod = loaded
            loaded
        }
    }

    fun save(period: PlannerPeriod) {
        cachedPeriod = period
        val encoded = PlannerPeriodCodec.encode(period)
        prefs.edit {
            putString(KEY_PERIOD, encoded)
        }
    }

    private companion object {
        const val PREFS_NAME = "planner_filters"
        const val KEY_PERIOD = "planner_period"
    }
}
