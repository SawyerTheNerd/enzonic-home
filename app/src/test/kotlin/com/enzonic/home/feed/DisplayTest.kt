package com.enzonic.home.feed

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DisplayTest {
    private val today = LocalDate.of(2026, 12, 24)

    private fun words(first: LocalDate, last: LocalDate, allDay: Boolean = false) = eventWhen(
        AgendaEvent(RawEvent(1, "x", 10, 20, allDay, null, 0), maxOf(first, today), first, last),
        { "D${it.dayOfMonth}" },
        { "${it.dayOfMonth} Dec" },
        { "T$it" },
    )

    @Test
    fun aTimedEventSaysWhenItStarts() = assertEquals("D24, T10", words(today, today))

    @Test
    fun anEventFromAnEarlierDaySaysWhenItEnds() {
        assertEquals("D24, until T20", words(today.minusDays(1), today))
        assertEquals("D24, until 26 Dec", words(today.minusDays(1), today.plusDays(2)))
    }

    @Test
    fun allDayEventsNameTheirLastDay() {
        assertEquals("D24, all day", words(today, today, allDay = true))
        assertEquals("D24, all day until 26 Dec", words(today.minusDays(3), today.plusDays(2), allDay = true))
    }

    @Test
    fun onlyWholeRowsAreCounted() {
        assertEquals(2, fitCount(listOf(48, 48, 48), 100))
        assertEquals(0, fitCount(listOf(48), 40))
        assertEquals(3, fitCount(listOf(1, 1, 1), Int.MAX_VALUE))
    }

    @Test
    fun agesUseTheLargestUsefulUnit() {
        assertEquals("0 min ago", agoText(-5_000))
        assertEquals("59 min ago", agoText(59 * 60_000L))
        assertEquals("47 h ago", agoText(47 * 3_600_000L))
        assertEquals("2 days ago", agoText(48 * 3_600_000L))
    }

    @Test
    fun aForecastThatHasRunOutIsNotShownAsNow() {
        val points = listOf(WeatherPoint(0, 1.0), WeatherPoint(3_600_000, 2.0))
        assertEquals(2.0, currentPoint(points, 4 * 3_600_000L)!!.temp, 0.0)
        assertNull(currentPoint(points, 9 * 3_600_000L))
    }
}
