package com.enzonic.home.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CalculatorTest {
    private fun check(expected: String, input: String) = assertEquals(input, expected, Calculator.answer(input))

    @Test fun `precedence and brackets`() {
        check("14", "2+3*4")
        check("20", "(2+3)*4")
        check("5", "10-2-3")
        check("2", "12/3/2")
        check("12", "3×4")
        check("2.5", "5÷2")
        check("3", "7 − 4")
        check("7", "1 + 2 * 3 =")
    }

    @Test fun `powers and minus signs`() {
        check("-4", "-2^2")
        check("4", "(-2)^2")
        check("512", "2^3^2")
        check("0.5", "2^-1")
        check("5", "2--3")
        check("-6", "2*-3")
    }

    @Test fun `percent and remainder`() {
        check("1", "10%3")
        check("20", "200*10%")
        check("0.5", "50%")
        check("0.07", "10%-3%")
    }

    @Test fun `percent of what it is added to`() {
        check("220", "200+10%")
        check("80", "100-20%")
        check("242", "200+10%+10%")
        check("220", "200+(5+5)%")
        check("200.2", "200+10%*2")
        check("200.1", "200+(10%)")
    }

    @Test fun `commas`() {
        check("3.5", "1,5+2")
        check("1001", "1,000+1")
        check("1000001", "1,000,000+1")
        check("1235.5", "1,234.5+1")
        check("0.25", "0,125*2")
        assertEquals("3,5", Calculator.answer("1,5+2", ','))
        assertEquals("2,5", Calculator.answer("1,500+1", ','))
        assertEquals("2,5", Calculator.answer("1.5+1", ','))
        assertEquals("1501", Calculator.answer("1.500+1", ','))
        assertEquals("2,5", Calculator.answer("1.500+1", ',', ' '))
        assertEquals("1235,5", Calculator.answer("1.234,5+1", ','))
        listOf("1,2,3+1", "1,5.5+1", "1+,").forEach { assertNull(it, Calculator.answer(it)) }
    }

    @Test fun `roots`() {
        check("3", "sqrt(9)")
        check("3", "sqrt 9")
        check("5", "√16+1")
        check("2", "sqrt(2)^2")
    }

    @Test fun `clean decimals`() {
        check("0.3", "0.1+0.2")
        check("0", "0.3-0.1-0.2")
        check("0.333333333333", "1/3")
        check("1", "1/3*3")
        check("0.01", "100-99.99")
        check("123456789013", "123456789012+1")
        check("1E+20", "10^20")
        check("1", ".5+.5")
        check("1", "1000000000001-1000000000000")
    }

    @Test fun `no answer`() {
        listOf(
            "", "5", "-5", "(5)", "5.", "3.14", "2+", "(2+3", "2+3)", "*2", "1 2+3", "hello", "maps", "sqrt",
            "sqrt()", "5/0", "5%0", "0^-1", "sqrt(-1)", "9^9^9", "1..2+1", "e+1", "(".repeat(5000) + "1+1",
        ).forEach { assertNull(it.take(20), Calculator.answer(it)) }
    }
}
