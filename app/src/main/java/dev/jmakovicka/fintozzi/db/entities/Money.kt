package dev.jmakovicka.fintozzi.db.entities

/**
 * Monetary value binding an [Amount] (in minor units at [currency]'s storage scale) to its
 * [Currency].
 *
 * Arithmetic and comparison operators require both operands to represent the same currency and
 * storage scale, preventing accidental cross-currency or cross-scale calculations. Use
 * `ExchangeRateMath.convert` to convert between currencies.
 */
data class Money(
    val amount: Amount,
    val currency: Currency,
) : Comparable<Money> {
    val isZero: Boolean get() = amount.isZero
    val isPositive: Boolean get() = amount.isPositive
    val isNegative: Boolean get() = amount.isNegative
    val sign: Int get() = amount.sign

    /**
     * Returns `true` when [other] represents the same currency and storage scale as [currency].
     *
     * Persisted currencies (`id != 0`) are matched by [Currency.id] and [Currency.storageDecimals]
     * so transient metadata differences (such as `updateDatetime` or display formatting) do not
     * reject compatible values. Unsaved currencies (`id == 0`) fall back to case-insensitive
     * [Currency.name] and [Currency.storageDecimals].
     */
    fun isSameCurrency(other: Currency): Boolean {
        if (currency.storageDecimals != other.storageDecimals) return false
        return when {
            currency.id.value != 0L && other.id.value != 0L -> currency.id == other.id
            currency.id.value == 0L && other.id.value == 0L ->
                currency.name.equals(other.name, ignoreCase = true)
            else -> false
        }
    }

    fun isSameCurrency(other: Money): Boolean = isSameCurrency(other.currency)

    private fun requireSameCurrency(other: Money) {
        require(isSameCurrency(other)) {
            "Currency mismatch: ${currency.name} (id=${currency.id.value}, decimals=${currency.storageDecimals}) " +
                "vs ${other.currency.name} (id=${other.currency.id.value}, decimals=${other.currency.storageDecimals})"
        }
    }

    operator fun plus(other: Money): Money {
        requireSameCurrency(other)
        return Money(amount + other.amount, currency)
    }

    operator fun minus(other: Money): Money {
        requireSameCurrency(other)
        return Money(amount - other.amount, currency)
    }

    operator fun unaryMinus(): Money = Money(-amount, currency)

    operator fun unaryPlus(): Money = this

    fun abs(): Money = Money(amount.abs(), currency)

    override fun compareTo(other: Money): Int {
        requireSameCurrency(other)
        return amount.compareTo(other.amount)
    }

    companion object {
        fun zero(currency: Currency): Money = Money(Amount.ZERO, currency)
    }
}

fun Iterable<Money>.sumMoney(currency: Currency): Money {
    var sum = 0L
    for (element in this) {
        require(element.isSameCurrency(currency)) {
            "Currency mismatch: expected ${currency.name} (id=${currency.id.value}, decimals=${currency.storageDecimals}), " +
                "got ${element.currency.name} (id=${element.currency.id.value}, decimals=${element.currency.storageDecimals})"
        }
        sum += element.amount.value
    }
    return Money(Amount(sum), currency)
}

inline fun <T> Iterable<T>.sumOfMoney(currency: Currency, selector: (T) -> Money): Money {
    var sum = 0L
    for (element in this) {
        val money = selector(element)
        require(money.isSameCurrency(currency)) {
            "Currency mismatch: expected ${currency.name} (id=${currency.id.value}, decimals=${currency.storageDecimals}), " +
                "got ${money.currency.name} (id=${money.currency.id.value}, decimals=${money.currency.storageDecimals})"
        }
        sum += money.amount.value
    }
    return Money(Amount(sum), currency)
}
