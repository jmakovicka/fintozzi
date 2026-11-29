package dev.jmakovicka.fintozzi.db.entities

import kotlin.math.abs as kotlinAbs

/**
 * Monetary amount stored as scaled integer minor units in the currency's storage scale.
 *
 * Intentionally omits floating-point multiplication/division operators (`times(Double)` /
 * `div(Double)`) so cross-currency exchange-rate conversions are always routed through
 * scale-aware math helpers rather than raw `Long * Double`.
 */
@JvmInline
value class Amount(val value: Long) : Comparable<Amount> {
    val isZero: Boolean get() = value == 0L
    val isPositive: Boolean get() = value > 0L
    val isNegative: Boolean get() = value < 0L
    val sign: Int
        get() = when {
            value > 0L -> 1
            value < 0L -> -1
            else -> 0
        }

    operator fun plus(other: Amount): Amount = Amount(value + other.value)

    operator fun minus(other: Amount): Amount = Amount(value - other.value)

    operator fun unaryMinus(): Amount = Amount(-value)

    operator fun unaryPlus(): Amount = this

    fun abs(): Amount = Amount(kotlinAbs(value))

    override fun compareTo(other: Amount): Int = value.compareTo(other.value)

    companion object {
        val ZERO: Amount = Amount(0L)
    }
}

inline fun <T> Iterable<T>.sumOfAmount(selector: (T) -> Amount): Amount {
    var sum = 0L
    for (element in this) {
        sum += selector(element).value
    }
    return Amount(sum)
}

fun Iterable<Amount>.sumAmounts(): Amount {
    var sum = 0L
    for (element in this) {
        sum += element.value
    }
    return Amount(sum)
}
