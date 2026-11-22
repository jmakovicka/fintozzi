package dev.jmakovicka.fintozzi.ui.common

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal

class CalculatorEngineTest {

    private fun CalculatorState.enterDigits(text: String): CalculatorState =
        text.fold(this) { acc, ch ->
            when (ch) {
                '.' -> acc.pressDecimal()
                else -> acc.pressDigit(ch)
            }
        }

    @Test
    fun `immediate left-to-right execution with no operator precedence`() {
        val result = CalculatorState()
            .enterDigits("2")
            .pressOperator(CalculatorOp.ADD)
            .enterDigits("3")
            .pressOperator(CalculatorOp.MULTIPLY)
            .enterDigits("4")
            .pressEquals()

        assertEquals("20", result.display)
        assertEquals("", result.expressionText)
        assertFalse(result.hasError)
    }

    @Test
    fun `basic operations and chained expressions`() {
        val result = CalculatorState()
            .enterDigits("10")
            .pressOperator(CalculatorOp.ADD)
            .enterDigits("5")
            .pressOperator(CalculatorOp.SUBTRACT)
            .enterDigits("3")
            .pressOperator(CalculatorOp.MULTIPLY)
            .enterDigits("2")
            .pressOperator(CalculatorOp.DIVIDE)
            .enterDigits("4")
            .pressEquals()

        assertEquals("6", result.display)
    }

    @Test
    fun `replacing pending operator before entering second operand`() {
        val afterSecondOp = CalculatorState()
            .enterDigits("10")
            .pressOperator(CalculatorOp.ADD)
            .pressOperator(CalculatorOp.SUBTRACT)

        assertEquals("10", afterSecondOp.display)
        assertEquals("10 −", afterSecondOp.expressionText)

        val result = afterSecondOp.enterDigits("4").pressEquals()
        assertEquals("6", result.display)
    }

    @Test
    fun `repeating equals repeats last operation`() {
        val first = CalculatorState()
            .enterDigits("10")
            .pressOperator(CalculatorOp.ADD)
            .enterDigits("5")
            .pressEquals()
        assertEquals("15", first.display)

        val second = first.pressEquals()
        assertEquals("20", second.display)

        val third = second.pressEquals()
        assertEquals("25", third.display)
    }

    @Test
    fun `percent calculates percentage of base for add and subtract, fraction for multiply and standalone`() {
        val addPct = CalculatorState()
            .enterDigits("200")
            .pressOperator(CalculatorOp.ADD)
            .enterDigits("10")
            .pressPercent()
            .pressEquals()
        assertEquals("220", addPct.display)

        val subPct = CalculatorState()
            .enterDigits("200")
            .pressOperator(CalculatorOp.SUBTRACT)
            .enterDigits("15")
            .pressPercent()
            .pressEquals()
        assertEquals("170", subPct.display)

        val mulPct = CalculatorState()
            .enterDigits("200")
            .pressOperator(CalculatorOp.MULTIPLY)
            .enterDigits("10")
            .pressPercent()
            .pressEquals()
        assertEquals("20", mulPct.display)

        val standalonePct = CalculatorState()
            .enterDigits("50")
            .pressPercent()
        assertEquals("0.5", standalonePct.display)
    }

    @Test
    fun `division handles decimals and guards against divide by zero`() {
        val byFraction = CalculatorState()
            .enterDigits("10")
            .pressOperator(CalculatorOp.DIVIDE)
            .enterDigits("0.5")
            .pressEquals()
        assertEquals("20", byFraction.display)
        assertFalse(byFraction.hasError)

        val byZero = CalculatorState()
            .enterDigits("10")
            .pressOperator(CalculatorOp.DIVIDE)
            .enterDigits("0.00")
            .pressEquals()
        assertTrue(byZero.hasError)
        assertNull(byZero.evaluateForConfirm())

        val recovered = byZero.enterDigits("7")
        assertFalse(recovered.hasError)
        assertEquals("7", recovered.display)
    }

    @Test
    fun `decimal point, toggle sign, backspace, and clear`() {
        val leadingDot = CalculatorState().pressDecimal().enterDigits("25")
        assertEquals("0.25", leadingDot.display)

        val duplicateDot = leadingDot.pressDecimal().enterDigits("5")
        assertEquals("0.255", duplicateDot.display)

        val negated = duplicateDot.pressToggleSign()
        assertEquals("-0.255", negated.display)
        assertEquals("0.255", negated.pressToggleSign().display)

        // Zero never becomes -0
        assertEquals("0", CalculatorState().pressToggleSign().display)

        val backspaced = CalculatorState()
            .enterDigits("12")
            .pressBackspace()
        assertEquals("1", backspaced.display)
        assertEquals("0", backspaced.pressBackspace().display)

        val negSingleBackspaced = CalculatorState()
            .enterDigits("5")
            .pressToggleSign()
            .pressBackspace()
        assertEquals("0", negSingleBackspaced.display)

        val cleared = negated.pressOperator(CalculatorOp.ADD).pressClear()
        assertEquals("0", cleared.display)
        assertEquals("", cleared.expressionText)
    }

    @Test
    fun `fromInitialValue normalizes input and supports both replacement and continuation`() {
        val fromComma = CalculatorState.fromInitialValue("12,50")
        assertEquals("12.5", fromComma.display)

        // Pressing a digit replaces the initial value
        assertEquals("4", fromComma.pressDigit('4').display)

        // Pressing an operator continues from the initial value
        val continued = fromComma
            .pressOperator(CalculatorOp.ADD)
            .enterDigits("7.5")
            .pressEquals()
        assertEquals("20", continued.display)

        assertEquals("0", CalculatorState.fromInitialValue("").display)
        assertEquals("0", CalculatorState.fromInitialValue("invalid").display)
    }

    @Test
    fun `evaluateForConfirm resolves pending operation and respects maxDecimals`() {
        val pendingWithRhs = CalculatorState()
            .enterDigits("100")
            .pressOperator(CalculatorOp.DIVIDE)
            .enterDigits("3")
        assertEquals(BigDecimal("33.33"), pendingWithRhs.evaluateForConfirm())

        val pendingWithoutRhs = CalculatorState()
            .enterDigits("50")
            .pressOperator(CalculatorOp.ADD)
        assertEquals(BigDecimal("50.00"), pendingWithoutRhs.evaluateForConfirm())

        val rateCalc = CalculatorState.fromInitialValue("1", maxDecimals = 5)
            .pressOperator(CalculatorOp.DIVIDE)
            .enterDigits("1.08")
        assertEquals(BigDecimal("0.92593"), rateCalc.evaluateForConfirm())

        val zeroDecimalCalc = CalculatorState.fromInitialValue("10", maxDecimals = 0)
            .pressOperator(CalculatorOp.DIVIDE)
            .enterDigits("4")
            .pressOperator(CalculatorOp.MULTIPLY)
            .enterDigits("2")
        assertEquals(BigDecimal("5"), zeroDecimalCalc.evaluateForConfirm())
    }
}
