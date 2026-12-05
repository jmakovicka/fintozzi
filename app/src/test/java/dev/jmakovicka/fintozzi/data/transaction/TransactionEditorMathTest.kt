package dev.jmakovicka.fintozzi.data.transaction

import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Attribute
import dev.jmakovicka.fintozzi.db.entities.AttributeId
import dev.jmakovicka.fintozzi.db.entities.AttributeType
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryAttribute
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Money
import dev.jmakovicka.fintozzi.db.entities.sumAmounts
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class TransactionEditorMathTest {

    @Test
    fun `adjustEvenly distributes exact and remainder minor units to trailing splits`() {
        assertEquals(
            listOf(Amount(-333L), Amount(-333L), Amount(-334L)),
            SplitAdjuster.adjustEvenly(listOf(Amount.ZERO, Amount.ZERO, Amount.ZERO), Amount(-1000L)),
        )
        assertEquals(
            listOf(Amount(103L), Amount(103L), Amount(104L)),
            SplitAdjuster.adjustEvenly(listOf(Amount(100L), Amount(100L), Amount(100L)), Amount(10L)),
        )
        assertEquals(
            emptyList<Amount>(),
            SplitAdjuster.adjustEvenly(emptyList(), Amount(-500L)),
        )
    }

    @Test
    fun `adjustLast adds full unsplit amount to final split`() {
        assertEquals(
            listOf(Amount(-400L), Amount(-600L)),
            SplitAdjuster.adjustLast(listOf(Amount(-400L), Amount(-500L)), Amount(-100L)),
        )
    }

    @Test
    fun `exchange rate math calculates, parses, and formats rates`() {
        val rate = ExchangeRateMath.calculateRate(fromAmount = Amount(-100_00L), toAmount = Amount(92_50L))
        assertEquals(0.925, rate!!, 1e-9)
        assertEquals("0.925", ExchangeRateMath.formatRateForInput(rate))
        assertEquals("0.92500", ExchangeRateMath.formatRateFixed(rate))
        assertEquals(Amount(-92_50L), ExchangeRateMath.calculateTargetAmount(Amount(-100_00L), rate, targetSign = -1))
        assertEquals(Amount(92_50L), ExchangeRateMath.calculateTargetAmount(Amount(-100_00L), rate, targetSign = 1))

        assertEquals(1.25, ExchangeRateMath.parseRate("1,25")!!, 1e-9)
        assertNull(ExchangeRateMath.parseRate("0"))
        assertNull(ExchangeRateMath.parseRate("-2.5"))
        assertNull(ExchangeRateMath.parseRate("abc"))
    }

    @Test
    fun `distributeMultiCurrencySplitAmounts strictly preserves parent account sum`() {
        // 3 equal splits of -333, -333, -334 EUR (= -1000 EUR) converted to -1100 USD
        val splitOriginal = listOf(Amount(-333L), Amount(-333L), Amount(-334L))
        val converted = ExchangeRateMath.distributeMultiCurrencySplitAmounts(
            parentOriginalAmount = Amount(-1000L),
            parentAccountAmount = Amount(-1100L),
            splitOriginalAmounts = splitOriginal,
        )
        assertEquals(Amount(-1100L), converted.sumAmounts())
        assertEquals(3, converted.size)
    }

    @Test
    fun `exchange rate math converts and derives major-unit rates across differing decimal scales`() {
        // USD (2 decimals, $10.00 = 1000) <-> KWD (3 decimals, 3.070 KWD = 3070), rate = 0.307
        assertEquals(
            Amount(3_070L),
            ExchangeRateMath.convertAmount(Amount(10_00L), rate = 0.307, fromDecimals = 2, toDecimals = 3),
        )
        assertEquals(
            Amount(-3_070L),
            ExchangeRateMath.convertAmount(Amount(-10_00L), rate = 0.307, fromDecimals = 2, toDecimals = 3),
        )
        assertEquals(
            Amount(10_00L),
            ExchangeRateMath.convertAmount(Amount(3_070L), rate = 1.0 / 0.307, fromDecimals = 3, toDecimals = 2),
        )
        assertEquals(
            0.307,
            ExchangeRateMath.calculateRate(Amount(-10_00L), Amount(3_070L), fromDecimals = 2, toDecimals = 3)!!,
            1e-9,
        )

        // USD (2 decimals, $10.00 = 1000) <-> JPY (0 decimals, ¥1500 = 1500), rate = 150.0
        assertEquals(
            Amount(1_500L),
            ExchangeRateMath.convertAmount(Amount(10_00L), rate = 150.0, fromDecimals = 2, toDecimals = 0),
        )
        assertEquals(
            Amount(10_00L),
            ExchangeRateMath.convertAmount(Amount(1_500L), rate = 1.0 / 150.0, fromDecimals = 0, toDecimals = 2),
        )
        assertEquals(
            150.0,
            ExchangeRateMath.calculateRate(Amount(-10_00L), Amount(1_500L), fromDecimals = 2, toDecimals = 0)!!,
            1e-9,
        )

        // USD (2 decimals, $900.00 = 90_000) <-> BTC (8 decimals, 0.01000000 BTC = 1_000_000), rate = 1 / 90_000
        assertEquals(
            Amount(1_000_000L),
            ExchangeRateMath.convertAmount(Amount(90_000L), rate = 1.0 / 90_000.0, fromDecimals = 2, toDecimals = 8),
        )
        assertEquals(
            Amount(90_000L),
            ExchangeRateMath.convertAmount(Amount(1_000_000L), rate = 90_000.0, fromDecimals = 8, toDecimals = 2),
        )
        assertEquals(
            90_000.0,
            ExchangeRateMath.calculateRate(Amount(-1_000_000L), Amount(90_000L), fromDecimals = 8, toDecimals = 2)!!,
            1e-6,
        )

        // calculateTargetAmount respects targetSign across scales
        assertEquals(
            Amount(-3_070L),
            ExchangeRateMath.calculateTargetAmount(
                fromAmount = Amount(10_00L),
                rate = 0.307,
                targetSign = -1,
                fromDecimals = 2,
                toDecimals = 3,
            ),
        )
        assertEquals(
            Amount(3_070L),
            ExchangeRateMath.calculateTargetAmount(
                fromAmount = Amount(-10_00L),
                rate = 0.307,
                targetSign = 1,
                fromDecimals = 2,
                toDecimals = 3,
            ),
        )

        // Multi-currency splits across scales (USD 2-dec splits -> KWD 3-dec account) preserve exact sum
        val usdSplits = listOf(Amount(-6_00L), Amount(-4_00L))
        val kwdSplits = ExchangeRateMath.distributeMultiCurrencySplitAmounts(
            parentOriginalAmount = Amount(-10_00L),
            parentAccountAmount = Amount(-3_070L),
            splitOriginalAmounts = usdSplits,
        )
        assertEquals(listOf(Amount(-1_842L), Amount(-1_228L)), kwdSplits)
        assertEquals(Amount(-3_070L), kwdSplits.sumAmounts())
    }

    @Test
    fun `category attribute resolver collects ancestor attributes and resists cycles`() {
        val root = Category(id = CategoryId(1), title = "Transport")
        val child = Category(id = CategoryId(2), title = "Car", parentId = CategoryId(1))
        val grandChild = Category(id = CategoryId(3), title = "Fuel", parentId = CategoryId(2))

        val attrRoot = Attribute(id = AttributeId(10), type = AttributeType.TEXT, title = "Vehicle")
        val attrChild = Attribute(id = AttributeId(11), type = AttributeType.NUMBER, title = "Odometer")

        val resolved = CategoryAttributeResolver.attributesForCategory(
            categoryId = grandChild.id,
            categories = listOf(root, child, grandChild),
            categoryAttributes = listOf(
                CategoryAttribute(root.id, attrRoot.id),
                CategoryAttribute(child.id, attrChild.id),
                CategoryAttribute(grandChild.id, attrRoot.id), // duplicate across levels
            ),
            attributes = listOf(attrChild, attrRoot),
        )
        assertEquals(listOf(attrChild, attrRoot), resolved)

        // Cycle safety
        val cyclicA = Category(id = CategoryId(20), title = "A", parentId = CategoryId(21))
        val cyclicB = Category(id = CategoryId(21), title = "B", parentId = CategoryId(20))
        val cyclicResolved = CategoryAttributeResolver.attributesForCategory(
            categoryId = cyclicA.id,
            categories = listOf(cyclicA, cyclicB),
            categoryAttributes = listOf(CategoryAttribute(cyclicB.id, attrRoot.id)),
            attributes = listOf(attrRoot),
        )
        assertEquals(listOf(attrRoot), cyclicResolved)
    }

    @Test
    fun `Money exchange rate helpers convert and derive rates across decimal scales`() {
        val usd = Currency(id = CurrencyId(1), name = "USD", title = "US Dollar", symbol = "$", decimals = 2)
        val kwd = Currency(id = CurrencyId(2), name = "KWD", title = "Kuwaiti Dinar", symbol = "KD", decimals = 3)
        val jpy = Currency(id = CurrencyId(3), name = "JPY", title = "Japanese Yen", symbol = "¥", decimals = 0)

        val tenUsd = Money(Amount(10_00L), usd)
        val kwdConverted = ExchangeRateMath.convert(tenUsd, kwd, rate = 0.307)
        assertEquals(Money(Amount(3_070L), kwd), kwdConverted)
        assertEquals(0.307, ExchangeRateMath.calculateRate(tenUsd, kwdConverted)!!, 1e-6)

        val negJpy = ExchangeRateMath.calculateTarget(tenUsd, jpy, rate = 150.0, targetSign = -1)
        assertEquals(Money(Amount(-1_500L), jpy), negJpy)
    }
}
