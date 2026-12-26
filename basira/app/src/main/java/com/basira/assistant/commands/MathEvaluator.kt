package com.basira.assistant.commands

import com.basira.assistant.voice.ArabicText

object MathEvaluator {
    fun evaluate(input: String): Double {
        val expression = ArabicText.toWesternDigits(input)
            .replace('×', '*').replace('÷', '/').replace('−', '-')
        val parser = Parser(expression)
        val result = parser.expression()
        parser.requireEnd()
        return result
    }

    fun format(value: Double): String {
        if (value == value.toLong().toDouble()) return value.toLong().toString()
        return String.format(java.util.Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')
    }

    private class Parser(private val input: String) {
        private var index = 0

        fun expression(): Double {
            var value = term()
            while (index < input.length && (input[index] == '+' || input[index] == '-')) {
                val operator = input[index++]
                val right = term()
                value = if (operator == '+') value + right else value - right
            }
            return value
        }

        private fun term(): Double {
            var value = factor()
            while (index < input.length && (input[index] == '*' || input[index] == '/')) {
                val operator = input[index++]
                val right = factor()
                if (operator == '/' && right == 0.0) throw IllegalArgumentException("القسمة على صفر")
                value = if (operator == '*') value * right else value / right
            }
            return value
        }

        private fun factor(): Double {
            skipSpaces()
            if (index >= input.length) throw IllegalArgumentException("تعبير غير مكتمل")
            if (input[index] == '+') {
                index++
                return factor()
            }
            if (input[index] == '-') {
                index++
                return -factor()
            }
            if (input[index] == '(') {
                index++
                val value = expression()
                skipSpaces()
                if (index >= input.length || input[index] != ')') {
                    throw IllegalArgumentException("قوس غير مغلق")
                }
                index++
                return value
            }
            return number()
        }

        private fun number(): Double {
            skipSpaces()
            val start = index
            var dots = 0
            while (index < input.length && (input[index].isDigit() || input[index] == '.')) {
                if (input[index] == '.') dots++
                index++
            }
            if (start == index || dots > 1) throw IllegalArgumentException("رقم غير صالح")
            return input.substring(start, index).toDouble()
        }

        private fun skipSpaces() {
            while (index < input.length && input[index].isWhitespace()) index++
        }

        fun requireEnd() {
            skipSpaces()
            if (index != input.length) throw IllegalArgumentException("تعبير غير مدعوم")
        }
    }
}
