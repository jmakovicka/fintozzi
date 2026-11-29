package dev.jmakovicka.fintozzi.db.entities

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AmountTest {

    @Test
    fun `arithmetic operators add, subtract, and negate amounts`() {
        val a = Amount(12_50L)
        val b = Amount(3_25L)

        assertEquals(Amount(15_75L), a + b)
        assertEquals(Amount(9_25L), a - b)
        assertEquals(Amount(-12_50L), -a)
        assertEquals(a, +a)
        assertEquals(Amount.ZERO, a + (-a))
    }

    @Test
    fun `sign, abs, and predicates classify positive, negative, and zero amounts`() {
        assertTrue(Amount.ZERO.isZero)
        assertFalse(Amount.ZERO.isPositive)
        assertFalse(Amount.ZERO.isNegative)
        assertEquals(0, Amount.ZERO.sign)
        assertEquals(Amount.ZERO, Amount.ZERO.abs())

        val pos = Amount(500L)
        assertFalse(pos.isZero)
        assertTrue(pos.isPositive)
        assertFalse(pos.isNegative)
        assertEquals(1, pos.sign)
        assertEquals(Amount(500L), pos.abs())

        val neg = Amount(-500L)
        assertFalse(neg.isZero)
        assertFalse(neg.isPositive)
        assertTrue(neg.isNegative)
        assertEquals(-1, neg.sign)
        assertEquals(Amount(500L), neg.abs())
    }

    @Test
    fun `comparable ordering and collection sum helpers work across empty and mixed inputs`() {
        assertTrue(Amount(-100L) < Amount.ZERO)
        assertTrue(Amount.ZERO < Amount(100L))
        assertEquals(0, Amount(42L).compareTo(Amount(42L)))

        assertEquals(Amount.ZERO, emptyList<Amount>().sumAmounts())
        assertEquals(Amount(150L), listOf(Amount(100L), Amount(-25L), Amount(75L)).sumAmounts())

        val items = listOf("a" to Amount(-40L), "b" to Amount(190L))
        assertEquals(Amount(150L), items.sumOfAmount { it.second })
        assertEquals(Amount.ZERO, emptyList<Pair<String, Amount>>().sumOfAmount { it.second })
    }
}
