package com.enzonic.home.search

import java.math.BigDecimal
import java.math.MathContext
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.math.truncate

/**
 * Sums typed into search. Doubles on purpose: exact arithmetic would let 9^9^9 freeze the home screen.
 * `%` is a remainder when a number follows it (10%3) and a percentage otherwise (200*10%).
 */
object Calculator {
    private const val LONGEST = 200

    private val commaGroups = Regex("""[1-9]\d{0,2}(,\d{3})+(\.\d*)?""")
    private val dotGroups = Regex("""[1-9]\d{0,2}(\.\d{3})+(,\d*)?""")

    /**
     * The answer as text, or null for anything that isn't a whole sum with a finite result.
     * [decimal] and [grouping] are the phone's separators. The answer is written with the first.
     */
    fun answer(input: String, decimal: Char = '.', grouping: Char = if (decimal == ',') '.' else ','): String? {
        if (input.length > LONGEST) return null
        val text = input.trim().removeSuffix("=").replace('×', '*').replace('÷', '/').replace('−', '-')
        val parser = Parser(text, decimal, grouping)
        val value = parser.sum() ?: return null
        // A plain number is not worth answering.
        if (!parser.atEnd() || !parser.worked || !value.isFinite()) return null
        return format(value).let { if (decimal == ',') it.replace('.', ',') else it }
    }

    /**
     * A typed number. A comma is a decimal point unless it can only be grouping thousands. "1,500" could be
     * either, so [decimal] settles it, and
     * "1.500" is only fifteen hundred where [grouping] is a dot.
     */
    internal fun number(token: String, decimal: Char, grouping: Char): Double? {
        val plain = when {
            decimal == ',' && dotGroups.matches(token) &&
                (grouping == '.' || ',' in token || token.count { it == '.' } > 1) ->
                token.replace(".", "").replace(',', '.')
            commaGroups.matches(token) && (decimal != ',' || '.' in token || token.count { it == ',' } > 1) ->
                token.replace(",", "")
            else -> token.replace(',', '.')
        }
        return plain.toDoubleOrNull()
    }

    private fun format(value: Double): String {
        if (value == 0.0) return "0"
        val size = abs(value)
        // Whole numbers keep every digit; fractions are rounded so that 0.1+0.2 reads 0.3.
        if (value == truncate(value) && size < 1e15) return value.toLong().toString()
        val rounded = BigDecimal.valueOf(value).round(MathContext(12)).stripTrailingZeros()
        return if (size >= 1e15 || size < 1e-9) rounded.toString() else rounded.toPlainString()
    }

    /** Recursive descent. Every step returns null when the text stops making sense. */
    private class Parser(private val text: String, private val decimal: Char, private val grouping: Char) {
        private var at = 0
        var worked = false

        /** Whether the term just read is nothing but a percentage, as in 200+10%. */
        private var percentOnly = false

        private fun peek(): Char? {
            while (at < text.length && text[at].isWhitespace()) at++
            return text.getOrNull(at)
        }

        private fun take(c: Char): Boolean = (peek() == c).also { if (it) at++ }

        fun atEnd() = peek() == null

        fun sum(): Double? {
            var value = product() ?: return null
            var percentages = percentOnly
            while (true) {
                val sign = if (take('+')) 1 else if (take('-')) -1 else return value
                val term = product() ?: return null
                // 200+10% adds a tenth of 200. Between two percentages, 10%-3% stays 7%.
                val next = if (percentOnly && !percentages) value * term else term
                percentages = percentages && percentOnly
                val result = value + sign * next
                // 0.3-0.1-0.2 is zero, not what is left over from binary fractions.
                value = if (abs(result) <= 4 * Math.ulp(maxOf(abs(value), abs(next)))) 0.0 else result
                worked = true
            }
        }

        private fun product(): Double? {
            var value = signed() ?: return null
            while (true) {
                val op = peek()
                if (op != '*' && op != '/' && op != '%') return value
                at++
                val next = signed() ?: return null
                percentOnly = false
                if (op != '*' && next == 0.0) return null
                value = when (op) {
                    '*' -> value * next
                    '/' -> value / next
                    else -> value % next
                }
                worked = true
            }
        }

        private fun signed(): Double? = when {
            take('-') -> signed()?.let { -it }
            take('+') -> signed()
            else -> power()
        }

        private fun power(): Double? {
            val base = percent() ?: return null
            if (!take('^')) return base
            val exponent = signed() ?: return null
            percentOnly = false
            worked = true
            return base.pow(exponent)
        }

        private fun percent(): Double? {
            var value = primary() ?: return null
            percentOnly = false
            while (peek() == '%' && !operandFollows(at + 1)) {
                at++
                value /= 100
                percentOnly = true
                worked = true
            }
            return value
        }

        private fun operandFollows(from: Int): Boolean {
            val rest = text.substring(from).trimStart()
            val c = rest.firstOrNull() ?: return false
            return c.isDigit() || c == '.' || c == ',' || c == '('|| c == '√' || rest.startsWith("sqrt", ignoreCase = true)
        }

        private fun primary(): Double? {
            val c = peek() ?: return null
            if (c == '(') {
                at++
                val value = sum() ?: return null
                return value.takeIf { take(')') }
            }
            val word = if (c == '√') 1 else if (text.startsWith("sqrt", at, ignoreCase = true)) 4 else 0
            if (word > 0) {
                at += word
                val value = primary() ?: return null
                worked = true
                return sqrt(value)
            }
            val start = at
            while (at < text.length && (text[at] in '0'..'9' || text[at] == '.' || text[at] == ',')) at++
            return number(text.substring(start, at), decimal, grouping)
        }
    }
}
