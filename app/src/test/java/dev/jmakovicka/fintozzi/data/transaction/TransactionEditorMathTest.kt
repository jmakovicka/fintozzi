package dev.jmakovicka.fintozzi.data.transaction

import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Attribute
import dev.jmakovicka.fintozzi.db.entities.AttributeId
import dev.jmakovicka.fintozzi.db.entities.AttributeType
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryAttribute
import dev.jmakovicka.fintozzi.db.entities.CategoryId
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
    fun `category attribute resolver collects ancestor attributes, skips inactive, and resists cycles`() {
        val root = Category(id = CategoryId(1), title = "Transport")
        val child = Category(id = CategoryId(2), title = "Car", parentId = CategoryId(1))
        val grandChild = Category(id = CategoryId(3), title = "Fuel", parentId = CategoryId(2))

        val attrRoot = Attribute(id = AttributeId(10), type = AttributeType.TEXT, title = "Vehicle", sortOrder = 1)
        val attrChild = Attribute(id = AttributeId(11), type = AttributeType.NUMBER, title = "Odometer", sortOrder = 2)
        val attrInactive = Attribute(id = AttributeId(12), type = AttributeType.TEXT, title = "Legacy", isActive = false)

        val resolved = CategoryAttributeResolver.attributesForCategory(
            categoryId = grandChild.id,
            categories = listOf(root, child, grandChild),
            categoryAttributes = listOf(
                CategoryAttribute(root.id, attrRoot.id),
                CategoryAttribute(child.id, attrChild.id),
                CategoryAttribute(grandChild.id, attrRoot.id), // duplicate across levels
                CategoryAttribute(grandChild.id, attrInactive.id),
            ),
            attributes = listOf(attrChild, attrRoot, attrInactive),
        )
        assertEquals(listOf(attrRoot, attrChild), resolved)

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
}
