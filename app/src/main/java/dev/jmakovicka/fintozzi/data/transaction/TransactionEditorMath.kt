package dev.jmakovicka.fintozzi.data.transaction

import dev.jmakovicka.fintozzi.data.category.CategoryTreeHelper
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Attribute
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryAttribute
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.sumAmounts
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs
import kotlin.math.roundToLong

object SplitAdjuster {

    /**
     * Distributes [unsplitAmount] evenly across [amounts], placing any remainder minor units
     * (1 minor unit each) on the trailing splits, matching Financisto's `SplitAdjuster.adjustEvenly`.
     */
    fun adjustEvenly(amounts: List<Amount>, unsplitAmount: Amount): List<Amount> {
        if (amounts.isEmpty() || unsplitAmount.isZero) return amounts
        val count = amounts.size
        val share = Amount(unsplitAmount.value / count)
        val result = amounts.mapTo(ArrayList(count)) { it + share }
        val extra = unsplitAmount.value - share.value * count
        if (extra != 0L) {
            val step = Amount(if (extra > 0L) 1L else -1L)
            val remainderCount = abs(extra).toInt()
            for (i in count - 1 downTo count - remainderCount) {
                result[i] += step
            }
        }
        return result
    }

    /**
     * Adds [unsplitAmount] to the last split, matching Financisto's `SplitAdjuster.adjustLast`.
     */
    fun adjustLast(amounts: List<Amount>, unsplitAmount: Amount): List<Amount> {
        if (amounts.isEmpty() || unsplitAmount.isZero) return amounts
        val result = amounts.toMutableList()
        result[result.lastIndex] += unsplitAmount
        return result
    }
}

object ExchangeRateMath {

    const val RATE_SCALE = 5

    fun calculateRate(fromAmount: Amount, toAmount: Amount): Double? {
        val absFrom = abs(fromAmount.value)
        val absTo = abs(toAmount.value)
        if (absFrom == 0L || absTo == 0L) return null
        val rate = absTo.toDouble() / absFrom.toDouble()
        return rate.takeIf { it.isFinite() && it > 0.0 }
    }

    fun convertAmount(fromAmount: Amount, rate: Double): Amount {
        if (fromAmount.isZero || !rate.isFinite() || rate <= 0.0) return Amount.ZERO
        return Amount((fromAmount.value.toDouble() * rate).roundToLong())
    }

    fun calculateTargetAmount(fromAmount: Amount, rate: Double, targetSign: Int): Amount {
        if (fromAmount.isZero || !rate.isFinite() || rate <= 0.0) return Amount.ZERO
        val magnitude = (abs(fromAmount.value).toDouble() * rate).roundToLong()
        return Amount(if (targetSign < 0) -magnitude else magnitude)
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
        parentOriginalAmount: Amount,
        parentAccountAmount: Amount,
        splitOriginalAmounts: List<Amount>,
    ): List<Amount> {
        if (splitOriginalAmounts.isEmpty()) return emptyList()
        if (parentOriginalAmount.isZero) {
            val zeros = MutableList(splitOriginalAmounts.size) { Amount.ZERO }
            zeros[zeros.lastIndex] = parentAccountAmount
            return zeros
        }
        val rate = abs(parentAccountAmount.value.toDouble() / parentOriginalAmount.value.toDouble())
        val converted = splitOriginalAmounts.mapTo(ArrayList(splitOriginalAmounts.size)) { splitOriginal ->
            Amount((rate * splitOriginal.value.toDouble()).roundToLong())
        }
        val diff = parentAccountAmount - converted.sumAmounts()
        if (!diff.isZero) {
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
    ): List<Attribute> = CategoryTreeHelper.inheritedAttributes(
        parentId = categoryId,
        categories = categories,
        categoryAttributes = categoryAttributes,
        attributes = attributes,
    )
}
