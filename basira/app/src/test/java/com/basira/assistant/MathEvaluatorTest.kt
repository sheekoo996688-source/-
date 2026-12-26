package com.basira.assistant

import com.basira.assistant.commands.MathEvaluator
import org.junit.Assert.assertEquals
import org.junit.Test

class MathEvaluatorTest {
    @Test
    fun respectsOperatorPrecedence() {
        assertEquals(14.0, MathEvaluator.evaluate("2+3*4"), 0.0001)
        assertEquals(20.0, MathEvaluator.evaluate("(2+3)*4"), 0.0001)
    }

    @Test
    fun acceptsArabicDigits() {
        assertEquals(8.0, MathEvaluator.evaluate("٢+٣+٣"), 0.0001)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsDivisionByZero() {
        MathEvaluator.evaluate("5/0")
    }
}
