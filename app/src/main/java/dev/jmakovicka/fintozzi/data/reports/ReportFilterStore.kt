package dev.jmakovicka.fintozzi.data.reports

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterCriteria
import dev.jmakovicka.fintozzi.data.blotter.SerializedBlotterFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

data class SavedReportFilterState(
    val filter: BlotterFilterCriteria = BlotterFilterCriteria.EMPTY,
    val mode: ReportIncomeExpenseMode = ReportIncomeExpenseMode.BOTH,
)

internal object ReportFilterCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Serializable
    private data class Payload(
        val mode: ReportIncomeExpenseMode = ReportIncomeExpenseMode.BOTH,
        val filter: SerializedBlotterFilter? = null,
    )

    fun encode(state: SavedReportFilterState): String {
        val payload = Payload(
            mode = state.mode,
            filter = SerializedBlotterFilter.from(state.filter),
        )
        return json.encodeToString(Payload.serializer(), payload)
    }

    fun decode(raw: String?): SavedReportFilterState {
        if (raw.isNullOrBlank()) return SavedReportFilterState()
        return try {
            val payload = json.decodeFromString(Payload.serializer(), raw)
            // Fall back to decoding a legacy flat payload if `filter` was not nested.
            val serializedFilter = payload.filter
                ?: json.decodeFromString(SerializedBlotterFilter.serializer(), raw)
            SavedReportFilterState(
                filter = serializedFilter.toFilterCriteria(),
                mode = payload.mode,
            )
        } catch (_: SerializationException) {
            SavedReportFilterState()
        } catch (_: IllegalArgumentException) {
            SavedReportFilterState()
        }
    }
}

@Singleton
class ReportFilterStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val cache = ConcurrentHashMap<BarReportKind, SavedReportFilterState>()
    private val prefs: SharedPreferences by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun peek(kind: BarReportKind): SavedReportFilterState? = cache[kind]

    suspend fun load(kind: BarReportKind): SavedReportFilterState {
        cache[kind]?.let { return it }
        return withContext(Dispatchers.IO) {
            val loaded = ReportFilterCodec.decode(prefs.getString(keyFor(kind), null))
            val sanitized = sanitize(kind, loaded)
            cache.putIfAbsent(kind, sanitized) ?: sanitized
        }
    }

    fun save(kind: BarReportKind, state: SavedReportFilterState) {
        val sanitized = sanitize(kind, state)
        cache[kind] = sanitized
        val encoded = ReportFilterCodec.encode(sanitized)
        prefs.edit {
            putString(keyFor(kind), encoded)
        }
    }

    @Volatile
    private var cachedTotalsRange: TotalsTimeRange? = null

    fun peekTotalsRange(): TotalsTimeRange? = cachedTotalsRange

    suspend fun loadTotalsRange(): TotalsTimeRange {
        cachedTotalsRange?.let { return it }
        return withContext(Dispatchers.IO) {
            val raw = prefs.getString(KEY_TOTALS_RANGE, null)
            val parsed = raw?.let { name ->
                TotalsTimeRange.entries.firstOrNull { it.name == name }
            } ?: TotalsTimeRange.ONE_YEAR
            cachedTotalsRange = parsed
            parsed
        }
    }

    fun saveTotalsRange(range: TotalsTimeRange) {
        cachedTotalsRange = range
        prefs.edit {
            putString(KEY_TOTALS_RANGE, range.name)
        }
    }

    private fun sanitize(
        kind: BarReportKind,
        state: SavedReportFilterState,
    ): SavedReportFilterState = if (kind == BarReportKind.BY_PERIOD) {
        state.copy(filter = state.filter.copy(period = null))
    } else {
        state
    }

    private fun keyFor(kind: BarReportKind): String = "bar_report_${kind.name}"

    private companion object {
        const val PREFS_NAME = "report_filters"
        const val KEY_TOTALS_RANGE = "totals_time_range"
    }
}
