package dev.jmakovicka.fintozzi.data.transaction

import dev.jmakovicka.fintozzi.data.category.CategoryTreeHelper
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Attribute
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryAttribute
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.Money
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

    /**
     * Derives the major-unit exchange rate (`1 fromCurrency = rate toCurrency`) from minor-unit
     * amounts stored at [fromDecimals] and [toDecimals].
     */
    fun calculateRate(
        fromAmount: Amount,
        toAmount: Amount,
        fromDecimals: Int = Currency.DEFAULT_DECIMALS,
        toDecimals: Int = Currency.DEFAULT_DECIMALS,
    ): Double? {
        val absFrom = abs(fromAmount.value)
        val absTo = abs(toAmount.value)
        if (absFrom == 0L || absTo == 0L) return null
        val rawRatio = absTo.toDouble() / absFrom.toDouble()
        val rate = Currency.scaleDoubleByPowerOfTen(rawRatio, fromDecimals - toDecimals)
        return rate.takeIf { it.isFinite() && it > 0.0 }
    }

    fun calculateRate(
        fromAmount: Amount,
        toAmount: Amount,
        fromCurrency: Currency?,
        toCurrency: Currency?,
    ): Double? = calculateRate(
        fromAmount = fromAmount,
        toAmount = toAmount,
        fromDecimals = Currency.storageDecimalsOf(fromCurrency),
        toDecimals = Currency.storageDecimalsOf(toCurrency),
    )

    fun calculateRate(from: Money, to: Money): Double? = calculateRate(
        fromAmount = from.amount,
        toAmount = to.amount,
        fromCurrency = from.currency,
        toCurrency = to.currency,
    )

    /**
     * Converts [fromAmount] (stored at [fromDecimals]) into minor units at [toDecimals] using
     * major-unit exchange [rate] (`1 fromCurrency = rate toCurrency`), preserving sign.
     */
    fun convertAmount(
        fromAmount: Amount,
        rate: Double,
        fromDecimals: Int = Currency.DEFAULT_DECIMALS,
        toDecimals: Int = Currency.DEFAULT_DECIMALS,
    ): Amount {
        if (fromAmount.isZero || !rate.isFinite() || rate <= 0.0) return Amount.ZERO
        val scaled = Currency.scaleDoubleByPowerOfTen(
            value = fromAmount.value.toDouble() * rate,
            powerOfTen = toDecimals - fromDecimals,
        )
        if (!scaled.isFinite()) return Amount.ZERO
        return Amount(scaled.roundToLong())
    }

    fun convertAmount(
        fromAmount: Amount,
        rate: Double,
        fromCurrency: Currency?,
        toCurrency: Currency?,
    ): Amount = convertAmount(
        fromAmount = fromAmount,
        rate = rate,
        fromDecimals = Currency.storageDecimalsOf(fromCurrency),
        toDecimals = Currency.storageDecimalsOf(toCurrency),
    )

    /**
     * Converts [from] into [toCurrency] using major-unit exchange [rate]
     * (`1 from.currency = rate toCurrency`), preserving sign.
     */
    fun convert(
        from: Money,
        toCurrency: Currency,
        rate: Double,
    ): Money = Money(
        amount = convertAmount(
            fromAmount = from.amount,
            rate = rate,
            fromCurrency = from.currency,
            toCurrency = toCurrency,
        ),
        currency = toCurrency,
    )

    /**
     * Converts [fromAmount] (stored at [fromDecimals]) into minor units at [toDecimals] using
     * major-unit exchange [rate], applying [targetSign] (`< 0` for negative, `>= 0` for positive).
     */
    fun calculateTargetAmount(
        fromAmount: Amount,
        rate: Double,
        targetSign: Int,
        fromDecimals: Int = Currency.DEFAULT_DECIMALS,
        toDecimals: Int = Currency.DEFAULT_DECIMALS,
    ): Amount {
        if (fromAmount.isZero || !rate.isFinite() || rate <= 0.0) return Amount.ZERO
        val scaled = Currency.scaleDoubleByPowerOfTen(
            value = abs(fromAmount.value.toDouble()) * rate,
            powerOfTen = toDecimals - fromDecimals,
        )
        if (!scaled.isFinite()) return Amount.ZERO
        val magnitude = scaled.roundToLong()
        return Amount(if (targetSign < 0) -magnitude else magnitude)
    }

    fun calculateTargetAmount(
        fromAmount: Amount,
        rate: Double,
        targetSign: Int,
        fromCurrency: Currency?,
        toCurrency: Currency?,
    ): Amount = calculateTargetAmount(
        fromAmount = fromAmount,
        rate = rate,
        targetSign = targetSign,
        fromDecimals = Currency.storageDecimalsOf(fromCurrency),
        toDecimals = Currency.storageDecimalsOf(toCurrency),
    )

    fun calculateTarget(
        from: Money,
        toCurrency: Currency,
        rate: Double,
        targetSign: Int,
    ): Money = Money(
        amount = calculateTargetAmount(
            fromAmount = from.amount,
            rate = rate,
            targetSign = targetSign,
            fromCurrency = from.currency,
            toCurrency = toCurrency,
        ),
        currency = toCurrency,
    )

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
     *
     * Note: Because [splitOriginalAmounts] share [parentOriginalAmount]'s storage scale and the
     * output shares [parentAccountAmount]'s storage scale, the minor-unit ratio
     * `|parentAccountAmount| / |parentOriginalAmount|` inherently embeds `10^(toDecimals - fromDecimals)`
     * and is scale-invariant across differing currency precisions.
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
        val minorUnitRatio = abs(parentAccountAmount.value.toDouble() / parentOriginalAmount.value.toDouble())
        val converted = splitOriginalAmounts.mapTo(ArrayList(splitOriginalAmounts.size)) { splitOriginal ->
            Amount((minorUnitRatio * splitOriginal.value.toDouble()).roundToLong())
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
     * Returns all [Attribute]s assigned to [categoryId] or any of its ancestor categories,
     * deduplicated and sorted by `title` then `id`.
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
