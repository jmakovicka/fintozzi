package dev.jmakovicka.fintozzi.data.reports

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterCriteria
import dev.jmakovicka.fintozzi.data.blotter.BlotterPeriod
import dev.jmakovicka.fintozzi.data.blotter.PeriodPreset
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.LocationId
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.ProjectId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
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
        val periodPreset: PeriodPreset? = null,
        val customStartDateIso: String? = null,
        val customEndDateIso: String? = null,
        val accountId: Long? = null,
        val currencyId: Long? = null,
        val categoryIds: List<Long> = emptyList(),
        val payeeIds: List<Long> = emptyList(),
        val projectIds: List<Long> = emptyList(),
        val locationIds: List<Long> = emptyList(),
        val noteQuery: String? = null,
        val status: TransactionStatus? = null,
    )

    fun encode(state: SavedReportFilterState): String {
        val criteria = state.filter
        val preset = (criteria.period as? BlotterPeriod.Preset)?.preset
        val custom = criteria.period as? BlotterPeriod.Custom
        val payload = Payload(
            mode = state.mode,
            periodPreset = preset,
            customStartDateIso = custom?.startDate?.toString(),
            customEndDateIso = custom?.endDate?.toString(),
            accountId = criteria.accountId?.value,
            currencyId = criteria.currencyId?.value,
            categoryIds = criteria.categoryIds.map { it.value }.sorted(),
            payeeIds = criteria.payeeIds.map { it.value }.sorted(),
            projectIds = criteria.projectIds.map { it.value }.sorted(),
            locationIds = criteria.locationIds.map { it.value }.sorted(),
            noteQuery = criteria.normalizedNoteQuery,
            status = criteria.status,
        )
        return json.encodeToString(Payload.serializer(), payload)
    }

    fun decode(raw: String?): SavedReportFilterState {
        if (raw.isNullOrBlank()) return SavedReportFilterState()
        val payload = try {
            json.decodeFromString(Payload.serializer(), raw)
        } catch (_: SerializationException) {
            return SavedReportFilterState()
        } catch (_: IllegalArgumentException) {
            return SavedReportFilterState()
        }

        val period = when {
            payload.periodPreset != null && payload.periodPreset != PeriodPreset.CUSTOM -> {
                BlotterPeriod.Preset(payload.periodPreset)
            }
            payload.customStartDateIso != null && payload.customEndDateIso != null -> {
                try {
                    BlotterPeriod.Custom(
                        startDate = LocalDate.parse(payload.customStartDateIso),
                        endDate = LocalDate.parse(payload.customEndDateIso),
                    )
                } catch (_: IllegalArgumentException) {
                    null
                }
            }
            else -> null
        }

        return SavedReportFilterState(
            filter = BlotterFilterCriteria(
                period = period,
                accountId = payload.accountId?.let(::AccountId),
                currencyId = payload.currencyId?.let(::CurrencyId),
                categoryIds = payload.categoryIds.map(::CategoryId).toSet(),
                payeeIds = payload.payeeIds.map(::PayeeId).toSet(),
                projectIds = payload.projectIds.map(::ProjectId).toSet(),
                locationIds = payload.locationIds.map(::LocationId).toSet(),
                noteQuery = payload.noteQuery,
                status = payload.status,
            ),
            mode = payload.mode,
        )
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
