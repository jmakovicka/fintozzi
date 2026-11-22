package dev.jmakovicka.fintozzi.data.transaction

import dev.jmakovicka.fintozzi.db.entities.Attribute
import dev.jmakovicka.fintozzi.db.entities.AttributeId
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryAttribute
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs
import kotlin.math.roundToLong

object SplitAdjuster {

    /**
     * Distributes [unsplitAmount] evenly across [amounts], placing any remainder minor units
     * (1 minor unit each) on the trailing splits, matching Financisto's `SplitAdjuster.adjustEvenly`.
     */
    fun adjustEvenly(amounts: List<Long>, unsplitAmount: Long): List<Long> {
        if (amounts.isEmpty() || unsplitAmount == 0L) return amounts
        val count = amounts.size
        val share = unsplitAmount / count
        val result = amounts.mapTo(ArrayList(count)) { it + share }
        val extra = unsplitAmount - share * count
        if (extra != 0L) {
            val sign = if (extra > 0L) 1L else -1L
            val remainderCount = abs(extra).toInt()
            for (i in count - 1 downTo count - remainderCount) {
                result[i] += sign
            }
        }
        return result
    }

    /**
     * Adds [unsplitAmount] to the last split, matching Financisto's `SplitAdjuster.adjustLast`.
     */
    fun adjustLast(amounts: List<Long>, unsplitAmount: Long): List<Long> {
        if (amounts.isEmpty() || unsplitAmount == 0L) return amounts
        val result = amounts.toMutableList()
        result[result.lastIndex] += unsplitAmount
        return result
    }
}

object ExchangeRateMath {

    private const val RATE_SCALE = 5

    fun calculateRate(fromAmount: Long, toAmount: Long): Double? {
        val absFrom = abs(fromAmount)
        val absTo = abs(toAmount)
        if (absFrom == 0L || absTo == 0L) return null
        val rate = absTo.toDouble() / absFrom.toDouble()
        return rate.takeIf { it.isFinite() && it > 0.0 }
    }

    fun calculateTargetAmount(fromAmount: Long, rate: Double, targetSign: Int): Long {
        if (fromAmount == 0L || !rate.isFinite() || rate <= 0.0) return 0L
        val magnitude = (abs(fromAmount).toDouble() * rate).roundToLong()
        return if (targetSign < 0) -magnitude else magnitude
    }

    fun parseRate(raw: String): Double? {
        val normalized = raw.trim().replace(',', '.')
        if (normalized.isEmpty()) return null
        val value = normalized.toDoubleOrNull() ?: return null
        return value.takeIf { it.isFinite() && it > 0.0 }
    }

    fun formatRateForInput(rate: Double): String {
        if (!rate.isFinite() || rate <= 0.0) return ""
        return BigDecimal.valueOf(rate)
            .setScale(RATE_SCALE, RoundingMode.HALF_UP)
            .stripTrailingZeros()
            .toPlainString()
    }

    fun formatRateFixed(rate: Double): String {
        if (!rate.isFinite() || rate <= 0.0) return "0.00000"
        return BigDecimal.valueOf(rate)
            .setScale(RATE_SCALE, RoundingMode.HALF_UP)
            .toPlainString()
    }

    /**
     * Converts per-split amounts in the parent's original currency into the parent's account
     * currency, adjusting the final split by any rounding remainder so the resulting list sums
     * strictly to [parentAccountAmount] (required by `TransactionDao.checkSplits`).
     */
    fun distributeMultiCurrencySplitAmounts(
        parentOriginalAmount: Long,
        parentAccountAmount: Long,
        splitOriginalAmounts: List<Long>,
    ): List<Long> {
        if (splitOriginalAmounts.isEmpty()) return emptyList()
        if (parentOriginalAmount == 0L) {
            val zeros = MutableList(splitOriginalAmounts.size) { 0L }
            zeros[zeros.lastIndex] = parentAccountAmount
            return zeros
        }
        val rate = abs(parentAccountAmount.toDouble() / parentOriginalAmount.toDouble())
        val converted = splitOriginalAmounts.mapTo(ArrayList(splitOriginalAmounts.size)) { splitOriginal ->
            (rate * splitOriginal.toDouble()).roundToLong()
        }
        val diff = parentAccountAmount - converted.sum()
        if (diff != 0L) {
            converted[converted.lastIndex] += diff
        }
        return converted
    }
}

object CategoryAttributeResolver {

    /**
     * Returns all active [Attribute]s assigned to [categoryId] or any of its ancestor categories,
     * deduplicated and sorted by `sortOrder` then `title`, mirroring Financisto's
     * `DatabaseAdapter.getAllAttributesForCategory`.
     */
    fun attributesForCategory(
        categoryId: CategoryId?,
        categories: List<Category>,
        categoryAttributes: List<CategoryAttribute>,
        attributes: List<Attribute>,
    ): List<Attribute> {
        if (categoryId == null) return emptyList()

        val categoryById = categories.associateBy { it.id }
        val ancestorIds = LinkedHashSet<CategoryId>()
        var current: CategoryId? = categoryId
        while (current != null && ancestorIds.add(current)) {
            current = categoryById[current]?.parentId
        }

        val attributeIds = LinkedHashSet<AttributeId>()
        for (link in categoryAttributes) {
            if (link.categoryId in ancestorIds) {
                attributeIds.add(link.attributeId)
            }
        }
        if (attributeIds.isEmpty()) return emptyList()

        val attributeById = attributes.associateBy { it.id }
        return attributeIds.mapNotNull { id -> attributeById[id]?.takeIf { it.isActive } }
            .sortedWith(
                compareBy<Attribute> { it.sortOrder }
                    .thenBy { it.title.orEmpty().lowercase() },
            )
    }
}
