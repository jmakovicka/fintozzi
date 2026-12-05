package dev.jmakovicka.fintozzi.data.blotter

import dev.jmakovicka.fintozzi.data.category.CategoryTreeHelper
import dev.jmakovicka.fintozzi.data.preferences.FiscalYearStart
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateRange
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.time.Instant

enum class PeriodPreset {
    TODAY,
    YESTERDAY,
    THIS_WEEK,
    THIS_MONTH,
    THIS_YEAR,
    THIS_FISCAL_YEAR,
    LAST_WEEK,
    LAST_MONTH,
    LAST_YEAR,
    LAST_FISCAL_YEAR,
    THIS_AND_LAST_WEEK,
    THIS_AND_LAST_MONTH,
    THIS_AND_LAST_YEAR,
    THIS_AND_LAST_FISCAL_YEAR,
    CUSTOM,
}

sealed interface BlotterPeriod {
    data class Preset(val preset: PeriodPreset) : BlotterPeriod {
        init {
            require(preset != PeriodPreset.CUSTOM) { "Use BlotterPeriod.Custom for custom date ranges" }
        }
    }

    data class Custom(
        val startDate: LocalDate,
        val endDate: LocalDate,
    ) : BlotterPeriod

    fun toDateRange(
        today: LocalDate,
        firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
        fiscalYearStart: FiscalYearStart = FiscalYearStart.DEFAULT,
    ): LocalDateRange = when (this) {
        is Custom -> {
            if (startDate <= endDate) startDate..endDate else endDate..startDate
        }
        is Preset -> preset.resolveDateRange(
            today = today,
            firstDayOfWeek = firstDayOfWeek,
            fiscalYearStart = fiscalYearStart,
        )
    }
}

/**
 * Converts an inclusive calendar date range into half-open `[startInclusive, endExclusive)`
 * [Instant] bounds in [timeZone].
 */
fun LocalDateRange.toInstantBounds(
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
): Pair<Instant, Instant> =
    start.atStartOfDayIn(timeZone) to endInclusive.plus(1, DateTimeUnit.DAY).atStartOfDayIn(timeZone)

/**
 * Nullable convenience overload returning `(null, null)` when this range is `null`.
 */
fun LocalDateRange?.toNullableInstantBounds(
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
): Pair<Instant?, Instant?> = this?.toInstantBounds(timeZone) ?: (null to null)

fun PeriodPreset.resolveDateRange(
    today: LocalDate,
    firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
    fiscalYearStart: FiscalYearStart = FiscalYearStart.DEFAULT,
): LocalDateRange = when (this) {
    PeriodPreset.TODAY -> today..today
    PeriodPreset.YESTERDAY -> {
        val yesterday = today.minus(1, DateTimeUnit.DAY)
        yesterday..yesterday
    }
    PeriodPreset.THIS_WEEK -> {
        val weekStart = today.startOfWeek(firstDayOfWeek)
        weekStart..weekStart.plus(6, DateTimeUnit.DAY)
    }
    PeriodPreset.THIS_MONTH -> {
        val monthStart = LocalDate(today.year, today.month, 1)
        val monthEnd = monthStart.plus(1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY)
        monthStart..monthEnd
    }
    PeriodPreset.THIS_YEAR -> {
        LocalDate(today.year, 1, 1)..LocalDate(today.year, 12, 31)
    }
    PeriodPreset.THIS_FISCAL_YEAR -> fiscalYearStart.thisFiscalYearRange(today)
    PeriodPreset.LAST_WEEK -> {
        val lastWeekStart = today.startOfWeek(firstDayOfWeek).minus(7, DateTimeUnit.DAY)
        lastWeekStart..lastWeekStart.plus(6, DateTimeUnit.DAY)
    }
    PeriodPreset.LAST_MONTH -> {
        val lastMonthStart = LocalDate(today.year, today.month, 1).minus(1, DateTimeUnit.MONTH)
        val lastMonthEnd = lastMonthStart.plus(1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY)
        lastMonthStart..lastMonthEnd
    }
    PeriodPreset.LAST_YEAR -> {
        val lastYear = today.year - 1
        LocalDate(lastYear, 1, 1)..LocalDate(lastYear, 12, 31)
    }
    PeriodPreset.LAST_FISCAL_YEAR -> fiscalYearStart.lastFiscalYearRange(today)
    PeriodPreset.THIS_AND_LAST_WEEK -> {
        val weekStart = today.startOfWeek(firstDayOfWeek)
        val start = weekStart.minus(7, DateTimeUnit.DAY)
        val end = weekStart.plus(6, DateTimeUnit.DAY)
        start..end
    }
    PeriodPreset.THIS_AND_LAST_MONTH -> {
        val start = LocalDate(today.year, today.month, 1).minus(1, DateTimeUnit.MONTH)
        val end = LocalDate(today.year, today.month, 1)
            .plus(1, DateTimeUnit.MONTH)
            .minus(1, DateTimeUnit.DAY)
        start..end
    }
    PeriodPreset.THIS_AND_LAST_YEAR -> {
        LocalDate(today.year - 1, 1, 1)..LocalDate(today.year, 12, 31)
    }
    PeriodPreset.THIS_AND_LAST_FISCAL_YEAR -> fiscalYearStart.thisAndLastFiscalYearRange(today)
    PeriodPreset.CUSTOM -> today..today
}

fun LocalDate.startOfWeek(firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY): LocalDate {
    val daysSinceStart = (dayOfWeek.isoDayNumber - firstDayOfWeek.isoDayNumber + 7) % 7
    return minus(daysSinceStart, DateTimeUnit.DAY)
}

enum class BlotterSortOrder {
    NEWER_TO_OLDER,
    OLDER_TO_NEWER,
}

data class BlotterFilterCriteria(
    val period: BlotterPeriod? = null,
    val accountId: AccountId? = null,
    val currencyId: CurrencyId? = null,
    val categoryIds: Set<CategoryId> = emptySet(),
    val includeSubCategories: Boolean = true,
    val includeNoCategory: Boolean = false,
    val payeeIds: Set<PayeeId> = emptySet(),
    val includeNoPayee: Boolean = false,
    val tagIds: Set<TagId> = emptySet(),
    val noteQuery: String? = null,
    val statuses: Set<TransactionStatus> = emptySet(),
    val sortOrder: BlotterSortOrder = BlotterSortOrder.NEWER_TO_OLDER,
    /**
     * When `true` (set on blotter drill-downs opened from Reports), restricts results to the same
     * report account scope: transactions whose `fromAccount` has both `isIncludeIntoTotals` and
     * `isIncludeIntoReports` enabled, excluding transfers whose target account is also included
     * in reports (while keeping transfers into report-excluded accounts as expenses of the source
     * account).
     */
    val reportsOnly: Boolean = false,
) {
    val isSortAscending: Boolean
        get() = sortOrder == BlotterSortOrder.OLDER_TO_NEWER

    val normalizedNoteQuery: String?
        get() = noteQuery?.trim()?.takeIf(String::isNotEmpty)

    val hasCategoryFilter: Boolean
        get() = categoryIds.isNotEmpty() || includeNoCategory

    val hasPayeeFilter: Boolean
        get() = payeeIds.isNotEmpty() || includeNoPayee

    val activeCount: Int
        get() = listOf(
            period != null,
            accountId != null,
            currencyId != null,
            hasCategoryFilter,
            hasPayeeFilter,
            tagIds.isNotEmpty(),
            normalizedNoteQuery != null,
            statuses.isNotEmpty(),
        ).count { it }

    val isActive: Boolean
        get() = activeCount > 0

    /**
     * When filtering by category or tag, expand split transactions into their child items
     * because split parents do not carry per-split categories or tags.
     */
    val shouldExpandSplits: Boolean
        get() = hasCategoryFilter || tagIds.isNotEmpty()

    companion object {
        val EMPTY = BlotterFilterCriteria()
    }
}

data class CategoryTreeNode(
    val category: Category,
    val depth: Int,
    val displayTitle: String = category.title,
)

/**
 * Inclusive `[minScaled, maxScaled]` magnitude bounds for blotter quick-search amount matching,
 * normalized to [Currency.MAX_DECIMALS] (`10^3` milli-units) so currencies with different
 * decimal precisions (`0..3`) can be compared accurately with integer arithmetic in SQL.
 *
 * A `null` bound means unbounded on that side (e.g. `>100` or `>=100`).
 */
data class AmountSearchRange(
    val minScaled: Long?,
    val maxScaled: Long?,
)

object BlotterFilterUtils {

    private val whitespaceRegex = Regex("\\s+")
    private val amountSearchRegex = Regex(
        """^(<=|>=|<|>)?\s*(\d+(?:[.,]\d+)?)(?:\s*~\s*(\d+(?:[.,]\d+)?))?$""",
    )
    private val maxScaledAmountBigDecimal = BigDecimal.valueOf(Long.MAX_VALUE - 1L)

    /**
     * Builds a lowercase SQLite `LIKE` pattern (using `\` as the escape character) matching all
     * whitespace-separated tokens in order, mirroring Financisto's note filter.
     */
    fun buildNoteLikePattern(rawQuery: String?): String? {
        val trimmed = rawQuery?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val escapedTokens = trimmed.split(whitespaceRegex)
            .filter(String::isNotEmpty)
            .map { token ->
                token.lowercase()
                    .replace("\\", "\\\\")
                    .replace("%", "\\%")
                    .replace("_", "\\_")
            }
        if (escapedTokens.isEmpty()) return null
        return "%${escapedTokens.joinToString("%")}%"
    }

    /**
     * Builds a lowercase SQLite `LIKE` pattern (using `\` as the escape character) for blotter
     * quick search queries.
     */
    fun buildSearchLikePattern(rawQuery: String?): String? = buildNoteLikePattern(rawQuery)

    /**
     * Parses a blotter quick-search query into an inclusive magnitude range at
     * [Currency.MAX_DECIMALS] (`10^3`) scale, or returns `null` when [rawQuery] is not an amount
     * expression.
     *
     * Supported syntax (matching transaction amounts by magnitude):
     * - Exact: `123.45`, `123,45`, `100`, `0`
     * - Comparisons: `>100`, `>=100`, `<100`, `<=100`
     * - Inclusive range: `100~900`, `12.5~25.5` (reversed bounds are normalized)
     */
    fun parseSearchAmountRange(rawQuery: String?): AmountSearchRange? {
        val trimmed = rawQuery?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val match = amountSearchRegex.matchEntire(trimmed) ?: return null

        val operator = match.groupValues[1].takeIf(String::isNotEmpty)
        val firstRaw = match.groupValues[2].replace(',', '.')
        val secondRaw = match.groupValues[3].takeIf(String::isNotEmpty)?.replace(',', '.')

        if (operator != null && secondRaw != null) return null

        val firstDecimal = firstRaw.toBigDecimalOrNull() ?: return null
        val firstScaled = firstDecimal.movePointRight(Currency.MAX_DECIMALS)

        return when {
            secondRaw != null -> {
                val secondDecimal = secondRaw.toBigDecimalOrNull() ?: return null
                val secondScaled = secondDecimal.movePointRight(Currency.MAX_DECIMALS)
                val (low, high) = if (firstScaled <= secondScaled) {
                    firstScaled to secondScaled
                } else {
                    secondScaled to firstScaled
                }
                val min = low.toScaledLongOrNull(RoundingMode.CEILING) ?: return null
                val max = high.toScaledLongOrNull(RoundingMode.FLOOR) ?: return null
                if (min > max) null else AmountSearchRange(minScaled = min, maxScaled = max)
            }
            operator == null -> {
                val exact = try {
                    firstScaled.longValueExact()
                } catch (_: ArithmeticException) {
                    return null
                }
                if (exact < 0L) null else AmountSearchRange(minScaled = exact, maxScaled = exact)
            }
            operator == ">" -> {
                val floor = firstScaled.toScaledLongOrNull(RoundingMode.FLOOR) ?: return null
                AmountSearchRange(minScaled = floor + 1L, maxScaled = null)
            }
            operator == ">=" -> {
                val ceil = firstScaled.toScaledLongOrNull(RoundingMode.CEILING) ?: return null
                AmountSearchRange(minScaled = ceil, maxScaled = null)
            }
            operator == "<" -> {
                val ceil = firstScaled.toScaledLongOrNull(RoundingMode.CEILING) ?: return null
                val max = ceil - 1L
                if (max < 1L) null else AmountSearchRange(minScaled = 1L, maxScaled = max)
            }
            operator == "<=" -> {
                val floor = firstScaled.toScaledLongOrNull(RoundingMode.FLOOR) ?: return null
                if (floor == 0L) {
                    AmountSearchRange(minScaled = 0L, maxScaled = 0L)
                } else {
                    AmountSearchRange(minScaled = 1L, maxScaled = floor)
                }
            }
            else -> null
        }
    }

    private fun BigDecimal.toScaledLongOrNull(roundingMode: RoundingMode): Long? {
        val rounded = setScale(0, roundingMode)
        if (rounded.signum() < 0 || rounded > maxScaledAmountBigDecimal) return null
        return try {
            rounded.longValueExact()
        } catch (_: ArithmeticException) {
            null
        }
    }

    /**
     * Expands [selectedIds] to include every descendant category in [allCategories] when
     * [includeSubCategories] is `true`; otherwise returns [selectedIds] unchanged.
     */
    fun expandCategoryIds(
        selectedIds: Set<CategoryId>,
        allCategories: List<Category>,
        includeSubCategories: Boolean = true,
    ): Set<CategoryId> = if (includeSubCategories) {
        CategoryTreeHelper.collectSubtreeIds(selectedIds, allCategories)
    } else {
        selectedIds
    }

    /**
     * Flattens [categories] into pre-order tree depth order for hierarchical selection UIs.
     */
    fun flattenCategoryTree(categories: List<Category>): List<CategoryTreeNode> {
        if (categories.isEmpty()) return emptyList()

        val byId = categories.associateBy { it.id }
        val disambiguatedNames = CategoryTreeHelper.buildDisambiguatedNames(categories)
        val comparator = compareBy<Category> { it.type.ordinal }
            .thenBy { it.sortOrder }
            .thenBy { it.title.lowercase() }

        val childrenByParent = categories.groupBy { category ->
            val parentId = category.parentId
            if (parentId != null && parentId in byId && parentId != category.id) parentId else null
        }

        val result = ArrayList<CategoryTreeNode>(categories.size)
        val visited = HashSet<CategoryId>(categories.size)

        fun visit(parentId: CategoryId?, depth: Int) {
            val children = childrenByParent[parentId].orEmpty().sortedWith(comparator)
            for (child in children) {
                if (visited.add(child.id)) {
                    result.add(
                        CategoryTreeNode(
                            category = child,
                            depth = depth,
                            displayTitle = disambiguatedNames[child.id] ?: child.title,
                        ),
                    )
                    visit(child.id, depth + 1)
                }
            }
        }

        visit(parentId = null, depth = 0)

        // Append any categories stuck in a cycle so nothing is lost.
        categories.filter { it.id !in visited }
            .sortedWith(comparator)
            .forEach { orphan ->
                result.add(
                    CategoryTreeNode(
                        category = orphan,
                        depth = 0,
                        displayTitle = disambiguatedNames[orphan.id] ?: orphan.title,
                    ),
                )
            }

        return result
    }
}
