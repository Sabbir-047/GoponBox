package com.cactus.goponbox.security

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/**
 * Immutable display snapshot produced by [CalculatorEngine].
 */
data class CalculatorState(
    val expression: String = "",
    val display: String = "0",
    val isResultDisplayed: Boolean = false,
    val hasError: Boolean = false,
    val pinCandidateBuffer: String = ""
)

/**
 * Pure, stateful arithmetic engine backing the Calculator disguise lock screen.
 *
 * Supports chained `+`, `-`, `×`, `÷` expressions with standard operator precedence, decimal
 * entry, clear (`C`), backspace (`⌫`), and safe divide-by-zero handling.
 */
class CalculatorEngine {

    private var _state = CalculatorState()
    val state: CalculatorState
        get() = _state

    /**
     * Appends a numeric digit `'0'..'9'`, starting fresh after an evaluated result or error.
     */
    fun pressDigit(digit: Char) {
        require(digit in '0'..'9') { "Digit must be ASCII '0'..'9'" }

        if (_state.hasError || _state.isResultDisplayed) {
            val freshPin = digit.toString()
            _state = CalculatorState(
                expression = freshPin,
                display = freshPin,
                isResultDisplayed = false,
                hasError = false,
                pinCandidateBuffer = freshPin
            )
            return
        }

        val currentNumber = currentNumberToken(_state.expression)
        val updatedExpression = if (currentNumber == "0") {
            if (digit == '0') {
                _state.expression
            } else {
                _state.expression.dropLast(1) + digit
            }
        } else {
            _state.expression + digit
        }

        val updatedPinBuffer = if (containsOperatorOrDecimal(_state.expression)) {
            ""
        } else {
            _state.pinCandidateBuffer + digit
        }

        _state = _state.copy(
            expression = updatedExpression,
            display = updatedExpression.ifEmpty { "0" },
            pinCandidateBuffer = updatedPinBuffer
        )
    }

    /**
     * Appends a decimal point to the active operand if it does not already contain one.
     */
    fun pressDecimal() {
        if (_state.hasError || _state.isResultDisplayed) {
            _state = CalculatorState(
                expression = "0.",
                display = "0.",
                isResultDisplayed = false,
                hasError = false,
                pinCandidateBuffer = ""
            )
            return
        }

        val currentToken = currentNumberToken(_state.expression)
        if (currentToken.contains('.')) return

        val updated = when {
            _state.expression.isEmpty() || _state.expression.last().isOperatorChar() ->
                _state.expression + "0."
            else ->
                _state.expression + "."
        }
        _state = _state.copy(
            expression = updated,
            display = updated,
            pinCandidateBuffer = ""
        )
    }

    /**
     * Appends or replaces a trailing arithmetic operator (`+`, `-`, `×`, `÷`).
     */
    fun pressOperator(rawOperator: Char) {
        val op = normalizeOperator(rawOperator)
        if (_state.hasError) {
            clear()
            return
        }

        val baseExpression = when {
            _state.isResultDisplayed -> _state.display
            _state.expression.isEmpty() -> {
                if (op == '-') {
                    _state = CalculatorState(
                        expression = "-",
                        display = "-",
                        isResultDisplayed = false,
                        hasError = false,
                        pinCandidateBuffer = ""
                    )
                }
                return
            }
            else -> _state.expression
        }

        if (baseExpression == "-") return

        val updated = if (baseExpression.last().isOperatorChar()) {
            baseExpression.dropLast(1) + op
        } else {
            baseExpression + op
        }

        _state = CalculatorState(
            expression = updated,
            display = updated,
            isResultDisplayed = false,
            hasError = false,
            pinCandidateBuffer = ""
        )
    }

    /**
     * Deletes the last entered character, or clears error/result state cleanly.
     */
    fun pressBackspace() {
        if (_state.hasError || _state.isResultDisplayed) {
            clear()
            return
        }
        if (_state.expression.isEmpty()) return

        val updatedExpression = _state.expression.dropLast(1)
        val updatedPinBuffer = if (updatedExpression.isEmpty() || containsOperatorOrDecimal(updatedExpression)) {
            ""
        } else {
            _state.pinCandidateBuffer.dropLast(1)
        }

        _state = _state.copy(
            expression = updatedExpression,
            display = updatedExpression.ifEmpty { "0" },
            pinCandidateBuffer = updatedPinBuffer
        )
    }

    /**
     * Resets the calculator display and buffers to `"0"`.
     */
    fun clear() {
        _state = CalculatorState()
    }

    /**
     * Returns the raw entered digit string when no operators/decimals are present, else `null`.
     */
    fun currentPinCandidate(): String? {
        if (_state.hasError || _state.isResultDisplayed) return null
        val candidate = _state.pinCandidateBuffer
        return if (candidate.isNotEmpty() && candidate.all { it in '0'..'9' } && !containsOperatorOrDecimal(_state.expression)) {
            candidate
        } else {
            null
        }
    }

    /**
     * Evaluates the current expression safely and returns the formatted result string.
     */
    fun evaluate(): String {
        if (_state.hasError) return ERROR_DISPLAY
        val expr = _state.expression
        if (expr.isEmpty()) {
            _state = CalculatorState(display = "0", isResultDisplayed = false)
            return "0"
        }

        val cleaned = expr.trimEnd { it.isOperatorChar() || it == '.' }
        if (cleaned.isEmpty() || cleaned == "-") {
            _state = CalculatorState(display = "0", isResultDisplayed = true)
            return "0"
        }

        return try {
            val result = evaluateExpression(cleaned)
            val formatted = formatNumber(result)
            _state = CalculatorState(
                expression = formatted,
                display = formatted,
                isResultDisplayed = true,
                hasError = false,
                pinCandidateBuffer = ""
            )
            formatted
        } catch (_: ArithmeticException) {
            _state = CalculatorState(
                expression = "",
                display = ERROR_DISPLAY,
                isResultDisplayed = true,
                hasError = true,
                pinCandidateBuffer = ""
            )
            ERROR_DISPLAY
        } catch (_: IllegalArgumentException) {
            _state = CalculatorState(
                expression = "",
                display = ERROR_DISPLAY,
                isResultDisplayed = true,
                hasError = true,
                pinCandidateBuffer = ""
            )
            ERROR_DISPLAY
        }
    }

    private fun evaluateExpression(expr: String): BigDecimal {
        val numbers = mutableListOf<BigDecimal>()
        val operators = mutableListOf<Char>()

        var index = 0
        while (index < expr.length) {
            val tokenStart = index
            if (expr[index] == '-' && (index == 0 || expr[index - 1].isOperatorChar())) {
                index++
            }
            while (index < expr.length && (expr[index] in '0'..'9' || expr[index] == '.')) {
                index++
            }
            val token = expr.substring(tokenStart, index)
            if (token.isEmpty() || token == "-") {
                throw IllegalArgumentException("Malformed number token")
            }
            numbers.add(BigDecimal(token))

            if (index < expr.length) {
                val op = normalizeOperator(expr[index])
                if (!op.isOperatorChar()) {
                    throw IllegalArgumentException("Unexpected symbol: $op")
                }
                operators.add(op)
                index++
            }
        }

        // First pass: evaluate × and ÷ left-to-right.
        var opIndex = 0
        while (opIndex < operators.size) {
            val op = operators[opIndex]
            if (op == '×' || op == '÷') {
                val lhs = numbers[opIndex]
                val rhs = numbers[opIndex + 1]
                val computed = when (op) {
                    '×' -> lhs.multiply(rhs, CALC_MATH_CONTEXT)
                    '÷' -> {
                        if (rhs.compareTo(BigDecimal.ZERO) == 0) {
                            throw ArithmeticException("Division by zero")
                        }
                        lhs.divide(rhs, DIVISION_SCALE, RoundingMode.HALF_UP)
                    }
                    else -> error("Unreachable")
                }
                numbers[opIndex] = computed
                numbers.removeAt(opIndex + 1)
                operators.removeAt(opIndex)
            } else {
                opIndex++
            }
        }

        // Second pass: evaluate + and - left-to-right.
        var result = numbers[0]
        for (i in operators.indices) {
            val rhs = numbers[i + 1]
            result = when (operators[i]) {
                '+' -> result.add(rhs, CALC_MATH_CONTEXT)
                '-' -> result.subtract(rhs, CALC_MATH_CONTEXT)
                else -> result
            }
        }
        return result
    }

    private fun formatNumber(value: BigDecimal): String {
        if (value.compareTo(BigDecimal.ZERO) == 0) return "0"
        val normalized = value.round(CALC_MATH_CONTEXT).stripTrailingZeros()
        return if (normalized.compareTo(BigDecimal.ZERO) == 0) {
            "0"
        } else {
            normalized.toPlainString()
        }
    }

    private fun currentNumberToken(expression: String): String {
        val lastOpIndex = expression.indexOfLast { it.isOperatorChar() }
        return if (lastOpIndex == -1) expression else expression.substring(lastOpIndex + 1)
    }

    private fun containsOperatorOrDecimal(expression: String): Boolean =
        expression.any { it.isOperatorChar() || it == '.' }

    private fun normalizeOperator(ch: Char): Char = when (ch) {
        '*' -> '×'
        '/' -> '÷'
        '−' -> '-'
        else -> ch
    }

    private fun Char.isOperatorChar(): Boolean =
        this == '+' || this == '-' || this == '×' || this == '÷'

    companion object {
        const val ERROR_DISPLAY = "Error"
        private const val DIVISION_SCALE = 10
        private val CALC_MATH_CONTEXT = MathContext(12, RoundingMode.HALF_UP)
    }
}
