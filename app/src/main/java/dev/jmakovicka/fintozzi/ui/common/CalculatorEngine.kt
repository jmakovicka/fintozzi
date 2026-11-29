package dev.jmakovicka.fintozzi.ui.common

import dev.jmakovicka.fintozzi.db.entities.Currency
import java.math.BigDecimal
import java.math.RoundingMode

enum class CalculatorOp(val symbol: String) {
    ADD("+"),
    SUBTRACT("−"),
    MULTIPLY("×"),
    DIVIDE("÷"),
}

/**
 * Pure, immutable state machine for a simple immediate-execution calculator
 * (no stack or operator precedence, e.g., `2 + 3 × 4 = 20`).
 */
data class CalculatorState(
    val display: String = "0",
    val accumulator: BigDecimal? = null,
    val pendingOp: CalculatorOp? = null,
    val resetOnNextDigit: Boolean = true,
    val awaitingOperand: Boolean = false,
    val lastOp: CalculatorOp? = null,
    val lastOperand: BigDecimal? = null,
    val hasError: Boolean = false,
    val maxDecimals: Int = Currency.DEFAULT_DECIMALS,
) {
    private val divisionScale: Int
        get() = maxOf(maxDecimals, Currency.DEFAULT_DECIMALS)

    val expressionText: String
        get() = if (accumulator != null && pendingOp != null) {
            "${formatBigDecimal(accumulator)} ${pendingOp.symbol}"
        } else {
            ""
        }

    fun pressDigit(digit: Char): CalculatorState {
        require(digit in '0'..'9') { "Expected ASCII digit, got '$digit'" }
        if (hasError) {
            return CalculatorState(
                display = digit.toString(),
                resetOnNextDigit = false,
                awaitingOperand = false,
                maxDecimals = maxDecimals,
            )
        }
        if (resetOnNextDigit) {
            return copy(
                display = digit.toString(),
                resetOnNextDigit = false,
                awaitingOperand = false,
                lastOp = if (pendingOp == null) null else lastOp,
                lastOperand = if (pendingOp == null) null else lastOperand,
            )
        }
        val nextDisplay = when (display) {
            "0" -> digit.toString()
            "-0" -> "-$digit"
            else -> {
                if (display.count(Char::isDigit) >= MAX_INPUT_DIGITS) {
                    return this
                }
                display + digit
            }
        }
        return copy(
            display = nextDisplay,
            awaitingOperand = false,
        )
    }

    fun pressDecimal(): CalculatorState {
        if (hasError) {
            return CalculatorState(
                display = "0.",
                resetOnNextDigit = false,
                awaitingOperand = false,
                maxDecimals = maxDecimals,
            )
        }
        if (resetOnNextDigit) {
            return copy(
                display = "0.",
                resetOnNextDigit = false,
                awaitingOperand = false,
                lastOp = if (pendingOp == null) null else lastOp,
                lastOperand = if (pendingOp == null) null else lastOperand,
            )
        }
        if ('.' in display) return this
        return copy(
            display = "$display.",
            awaitingOperand = false,
        )
    }

    fun pressOperator(op: CalculatorOp): CalculatorState {
        if (hasError) {
            return CalculatorState(maxDecimals = maxDecimals).pressOperator(op)
        }
        // Pressing another operator immediately after an operator replaces it.
        if (pendingOp != null && awaitingOperand) {
            return copy(pendingOp = op)
        }
        val current = parseDisplay(display)
        if (pendingOp != null && accumulator != null) {
            val evaluated = applyOperation(accumulator, pendingOp, current)
                ?: return errorState()
            return copy(
                display = formatBigDecimal(evaluated),
                accumulator = evaluated,
                pendingOp = op,
                resetOnNextDigit = true,
                awaitingOperand = true,
                lastOp = null,
                lastOperand = null,
            )
        }
        return copy(
            display = formatBigDecimal(current),
            accumulator = current,
            pendingOp = op,
            resetOnNextDigit = true,
            awaitingOperand = true,
            lastOp = null,
            lastOperand = null,
        )
    }

    fun pressEquals(): CalculatorState {
        if (hasError) return pressClear()
        val current = parseDisplay(display)
        if (pendingOp != null && accumulator != null) {
            val evaluated = applyOperation(accumulator, pendingOp, current)
                ?: return errorState()
            return copy(
                display = formatBigDecimal(evaluated),
                accumulator = null,
                pendingOp = null,
                resetOnNextDigit = true,
                awaitingOperand = false,
                lastOp = pendingOp,
                lastOperand = current,
            )
        }
        if (lastOp != null && lastOperand != null) {
            val evaluated = applyOperation(current, lastOp, lastOperand)
                ?: return errorState()
            return copy(
                display = formatBigDecimal(evaluated),
                resetOnNextDigit = true,
                awaitingOperand = false,
            )
        }
        return copy(
            display = formatBigDecimal(current),
            resetOnNextDigit = true,
            awaitingOperand = false,
        )
    }

    fun pressPercent(): CalculatorState {
        if (hasError) return pressClear()
        val current = parseDisplay(display)
        val computed = when {
            accumulator != null && (pendingOp == CalculatorOp.ADD || pendingOp == CalculatorOp.SUBTRACT) -> {
                accumulator.multiply(current)
                    .divide(HUNDRED, divisionScale, RoundingMode.HALF_UP)
            }
            else -> {
                current.divide(HUNDRED, maxOf(divisionScale, PERCENT_MIN_SCALE), RoundingMode.HALF_UP)
            }
        }
        return copy(
            display = formatBigDecimal(computed),
            resetOnNextDigit = true,
            awaitingOperand = false,
        )
    }

    fun pressToggleSign(): CalculatorState {
        if (hasError) return pressClear()
        val parsed = parseDisplay(display)
        if (parsed.compareTo(BigDecimal.ZERO) == 0) {
            return copy(display = "0", awaitingOperand = false)
        }
        val toggled = if (display.startsWith("-")) {
            display.removePrefix("-")
        } else {
            "-$display"
        }
        return copy(
            display = toggled,
            awaitingOperand = false,
        )
    }

    fun pressBackspace(): CalculatorState {
        if (hasError) return pressClear()
        if (awaitingOperand) return this
        val shortened = if (display.length > 1) display.dropLast(1) else "0"
        val normalized = if (shortened.isEmpty() || shortened == "-") "0" else shortened
        return copy(
            display = normalized,
            resetOnNextDigit = false,
        )
    }

    fun pressClear(): CalculatorState = CalculatorState(maxDecimals = maxDecimals)

    /**
     * Resolves any pending operation (when a second operand has been entered) and returns
     * the final value rounded to [maxDecimals], or `null` if the calculator is in an error state.
     */
    fun evaluateForConfirm(): BigDecimal? {
        if (hasError) return null
        val resolved = if (pendingOp != null && !awaitingOperand) {
            pressEquals()
        } else {
            this
        }
        if (resolved.hasError) return null
        val value = parseDisplay(resolved.display)
        val scaled = value.setScale(maxDecimals, RoundingMode.HALF_UP)
        return if (scaled.compareTo(BigDecimal.ZERO) == 0) {
            BigDecimal.ZERO
        } else {
            scaled
        }
    }

    private fun applyOperation(
        lhs: BigDecimal,
        op: CalculatorOp,
        rhs: BigDecimal,
    ): BigDecimal? = try {
        val result = when (op) {
            CalculatorOp.ADD -> lhs.add(rhs)
            CalculatorOp.SUBTRACT -> lhs.subtract(rhs)
            CalculatorOp.MULTIPLY -> lhs.multiply(rhs)
            CalculatorOp.DIVIDE -> {
                if (rhs.compareTo(BigDecimal.ZERO) == 0) return null
                lhs.divide(rhs, divisionScale, RoundingMode.HALF_UP)
            }
        }
        if (result.precision() - result.scale() > MAX_INTEGER_DIGITS) {
            null
        } else {
            result
        }
    } catch (_: ArithmeticException) {
        null
    }

    private fun errorState(): CalculatorState = CalculatorState(
        display = "0",
        hasError = true,
        maxDecimals = maxDecimals,
    )

    companion object {
        private const val MAX_INPUT_DIGITS = 15
        private const val MAX_INTEGER_DIGITS = 18
        private const val PERCENT_MIN_SCALE = 4
        private val HUNDRED = BigDecimal("100")

        fun fromInitialValue(
            initialValue: String,
            maxDecimals: Int = Currency.DEFAULT_DECIMALS,
        ): CalculatorState {
            val normalized = initialValue.trim()
                .replace(',', '.')
                .replace('\u2212', '-')
            val parsed = normalized.toBigDecimalOrNull()
            val display = parsed?.let(::formatBigDecimal) ?: "0"
            return CalculatorState(
                display = display,
                resetOnNextDigit = true,
                maxDecimals = maxDecimals,
            )
        }

        internal fun parseDisplay(display: String): BigDecimal {
            val cleaned = display.trim().trimEnd('.')
            if (cleaned.isEmpty() || cleaned == "-") return BigDecimal.ZERO
            return cleaned.toBigDecimalOrNull() ?: BigDecimal.ZERO
        }

        internal fun formatBigDecimal(value: BigDecimal): String {
            if (value.compareTo(BigDecimal.ZERO) == 0) return "0"
            return value.stripTrailingZeros().toPlainString()
        }
    }
}
