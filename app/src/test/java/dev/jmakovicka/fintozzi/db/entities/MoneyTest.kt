package dev.jmakovicka.fintozzi.db.entities

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Instant

class MoneyTest {

    private val eur = Currency(
        id = CurrencyId(1),
        name = "EUR",
        title = "Euro",
        symbol = "€",
        decimals = 2,
    )
    private val usd = Currency(
        id = CurrencyId(2),
        name = "USD",
        title = "US Dollar",
        symbol = "$",
        decimals = 2,
    )
    private val jpy = Currency(
        id = CurrencyId(3),
        name = "JPY",
        title = "Japanese Yen",
        symbol = "¥",
        decimals = 0,
    )

    @Test
    fun `arithmetic operators add, subtract, and negate same-currency money`() {
        val a = Money(Amount(12_50L), eur)
        val b = Money(Amount(3_25L), eur)

        assertEquals(Money(Amount(15_75L), eur), a + b)
        assertEquals(Money(Amount(9_25L), eur), a - b)
        assertEquals(Money(Amount(-12_50L), eur), -a)
        assertEquals(a, +a)
        assertEquals(Money.zero(eur), a + (-a))
    }

    @Test
    fun `sign, abs, and predicates classify positive, negative, and zero money`() {
        val zero = Money.zero(eur)
        assertTrue(zero.isZero)
        assertFalse(zero.isPositive)
        assertFalse(zero.isNegative)
        assertEquals(0, zero.sign)
        assertEquals(zero, zero.abs())

        val pos = Money(Amount(500L), eur)
        assertFalse(pos.isZero)
        assertTrue(pos.isPositive)
        assertFalse(pos.isNegative)
        assertEquals(1, pos.sign)
        assertEquals(pos, pos.abs())

        val neg = Money(Amount(-500L), eur)
        assertFalse(neg.isZero)
        assertFalse(neg.isPositive)
        assertTrue(neg.isNegative)
        assertEquals(-1, neg.sign)
        assertEquals(pos, neg.abs())
    }

    @Test
    fun `rejects cross-currency and mismatched-scale arithmetic and comparisons`() {
        val eurMoney = Money(Amount(10_00L), eur)
        val usdMoney = Money(Amount(10_00L), usd)
        val jpyMoney = Money(Amount(1_000L), jpy)
        val rescaledEur = Money(Amount(10_000L), eur.copy(decimals = 3))

        assertThrows(IllegalArgumentException::class.java) { eurMoney + usdMoney }
        assertThrows(IllegalArgumentException::class.java) { eurMoney - jpyMoney }
        assertThrows(IllegalArgumentException::class.java) { eurMoney.compareTo(usdMoney).let {} }
        assertThrows(IllegalArgumentException::class.java) { eurMoney + rescaledEur }
    }

    @Test
    fun `allows same persisted currency even when non-scale metadata differs`() {
        val eurUpdated = eur.copy(
            title = "Euro (Updated)",
            updateDatetime = Instant.fromEpochMilliseconds(1_700_000_000_000L),
        )
        val a = Money(Amount(10_00L), eur)
        val b = Money(Amount(5_00L), eurUpdated)

        assertTrue(a.isSameCurrency(b))
        assertEquals(Money(Amount(15_00L), eur), a + b)
        assertTrue(a > b)
    }

    @Test
    fun `matches unsaved currencies by case-insensitive name and scale`() {
        val unsavedEurA = Currency(name = "EUR", title = "Euro", symbol = "€", decimals = 2)
        val unsavedEurB = Currency(name = "eur", title = "Euro", symbol = "€", decimals = 2)
        val unsavedUsd = Currency(name = "USD", title = "US Dollar", symbol = "$", decimals = 2)

        assertTrue(Money(Amount(100L), unsavedEurA).isSameCurrency(unsavedEurB))
        assertFalse(Money(Amount(100L), unsavedEurA).isSameCurrency(unsavedUsd))
        assertFalse(Money(Amount(100L), unsavedEurA).isSameCurrency(eur))
    }

    @Test
    fun `comparable ordering and collection sum helpers validate currency`() {
        assertTrue(Money(Amount(-100L), eur) < Money.zero(eur))
        assertTrue(Money.zero(eur) < Money(Amount(100L), eur))
        assertEquals(0, Money(Amount(42L), eur).compareTo(Money(Amount(42L), eur)))

        assertEquals(Money.zero(eur), emptyList<Money>().sumMoney(eur))
        assertEquals(
            Money(Amount(150L), eur),
            listOf(
                Money(Amount(100L), eur),
                Money(Amount(-25L), eur),
                Money(Amount(75L), eur),
            ).sumMoney(eur),
        )

        val items = listOf("a" to Money(Amount(-40L), eur), "b" to Money(Amount(190L), eur))
        assertEquals(Money(Amount(150L), eur), items.sumOfMoney(eur) { it.second })
        assertEquals(Money.zero(eur), emptyList<Pair<String, Money>>().sumOfMoney(eur) { it.second })

        assertThrows(IllegalArgumentException::class.java) {
            listOf(Money(Amount(100L), eur), Money(Amount(50L), usd)).sumMoney(eur)
        }
        assertThrows(IllegalArgumentException::class.java) {
            listOf("a" to Money(Amount(50L), usd)).sumOfMoney(eur) { it.second }
        }
    }
}
