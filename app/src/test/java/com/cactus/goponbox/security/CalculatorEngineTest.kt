package com.cactus.goponbox.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalculatorEngineTest {

    @Test
    fun basicArithmeticOperationsComputeExpectedResults() {
        val engine = CalculatorEngine()

        enterNumber(engine, "42")
        engine.pressOperator('+')
        enterNumber(engine, "8")
        assertEquals("50", engine.evaluate())

        engine.clear()
        enterNumber(engine, "100")
        engine.pressOperator('-')
        enterNumber(engine, "37")
        assertEquals("63", engine.evaluate())

        engine.clear()
        enterNumber(engine, "12")
        engine.pressOperator('×')
        enterNumber(engine, "9")
        assertEquals("108", engine.evaluate())

        engine.clear()
        enterNumber(engine, "84")
        engine.pressOperator('÷')
        enterNumber(engine, "7")
        assertEquals("12", engine.evaluate())
    }

    @Test
    fun chainedExpressionsRespectPrecedenceAndCarryResultForward() {
        val engine = CalculatorEngine()

        // 2 + 3 × 4 = 14 (precedence)
        engine.pressDigit('2')
        engine.pressOperator('+')
        engine.pressDigit('3')
        engine.pressOperator('×')
        engine.pressDigit('4')
        assertEquals("14", engine.evaluate())
        assertTrue(engine.state.isResultDisplayed)

        // Continue chaining directly from evaluated result: 14 + 6 = 20
        engine.pressOperator('+')
        engine.pressDigit('6')
        assertEquals("20", engine.evaluate())

        // Operator replacement switches pending operator without error
        engine.pressOperator('+')
        engine.pressOperator('×')
        engine.pressDigit('2')
        assertEquals("40", engine.evaluate())
    }

    @Test
    fun decimalFormattingAvoidsBinaryFloatingPointArtifacts() {
        val engine = CalculatorEngine()

        enterNumber(engine, "0.1")
        engine.pressOperator('+')
        enterNumber(engine, "0.2")
        assertEquals("0.3", engine.evaluate())

        engine.clear()
        enterNumber(engine, "5")
        engine.pressOperator('÷')
        enterNumber(engine, "2")
        assertEquals("2.5", engine.evaluate())

        engine.clear()
        enterNumber(engine, "6")
        engine.pressOperator('÷')
        enterNumber(engine, "2")
        assertEquals("3", engine.evaluate())

        // Repeated decimals do not corrupt operand token
        engine.clear()
        engine.pressDigit('1')
        engine.pressDecimal()
        engine.pressDecimal()
        engine.pressDigit('5')
        assertEquals("1.5", engine.state.display)
    }

    @Test
    fun divideByZeroFailsSafelyAndRecoversOnNextDigitOrClear() {
        val engine = CalculatorEngine()

        enterNumber(engine, "15")
        engine.pressOperator('÷')
        engine.pressDigit('0')
        assertEquals(CalculatorEngine.ERROR_DISPLAY, engine.evaluate())
        assertTrue(engine.state.hasError)

        // Next digit starts a clean calculation automatically
        engine.pressDigit('9')
        assertFalse(engine.state.hasError)
        assertEquals("9", engine.state.display)
        engine.pressOperator('×')
        engine.pressDigit('3')
        assertEquals("27", engine.evaluate())
    }

    @Test
    fun pinCandidateOnlyExposedForPureDigitEntriesBeforeEvaluation() {
        val engine = CalculatorEngine()

        enterNumber(engine, "0451")
        assertEquals("0451", engine.currentPinCandidate())

        engine.pressBackspace()
        assertEquals("045", engine.currentPinCandidate())

        engine.pressOperator('+')
        engine.pressDigit('1')
        assertNull(engine.currentPinCandidate())

        // After evaluation, pressing digits freshly starts a clean PIN candidate
        assertEquals("46", engine.evaluate())
        assertNull(engine.currentPinCandidate())

        enterNumber(engine, "2580")
        assertEquals("2580", engine.currentPinCandidate())
        assertEquals("2580", engine.evaluate())
        assertNull(engine.currentPinCandidate())
    }

    private fun enterNumber(engine: CalculatorEngine, text: String) {
        for (ch in text) {
            if (ch == '.') {
                engine.pressDecimal()
            } else {
                engine.pressDigit(ch)
            }
        }
    }
}
