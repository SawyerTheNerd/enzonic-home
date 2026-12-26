package com.enzonic.home.focus

import org.junit.Assert.assertEquals
import org.junit.Test

class ChartTest {
    private val minute = 60_000L

    @Test
    fun topIsARoundTimeAboveTheLongestDay() {
        assertEquals(30 * minute, chartTop(0))
        assertEquals(30 * minute, chartTop(30 * minute))
        assertEquals(60 * minute, chartTop(31 * minute))
        assertEquals(180 * minute, chartTop(121 * minute))
        assertEquals(120 * minute, chartTop(120 * minute))
    }

    @Test
    fun barsStayInsideTheChartAndSmallUseStaysVisible() {
        assertEquals(0f, barFraction(null, 60 * minute), 0f)
        assertEquals(0f, barFraction(0, 60 * minute), 0f)
        assertEquals(0.02f, barFraction(1, 60 * minute), 0f)
        assertEquals(0.5f, barFraction(30 * minute, 60 * minute), 0f)
        assertEquals(1f, barFraction(90 * minute, 60 * minute), 0f)
    }
}
