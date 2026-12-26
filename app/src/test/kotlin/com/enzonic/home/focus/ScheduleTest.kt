package com.enzonic.home.focus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

class ScheduleTest {
    private val zone = ZoneId.of("Europe/Oslo")

    /** 2026-12-21 is a Monday. */
    private fun at(text: String): ZonedDateTime = LocalDateTime.parse(text).atZone(zone)

    private fun mode(id: String, schedule: Schedule?) = FocusMode(id, id, schedule = schedule)
    private fun config(vararg modes: FocusMode) = FocusConfig(modes = modes.toList())
    private val night = Schedule(start = 22 * 60 + 30, end = 7 * 60)
    private val office = Schedule(days = setOf(1, 2, 3, 4, 5), start = 9 * 60, end = 17 * 60)

    private fun active(config: FocusConfig, time: String) = activeMode(config, at(time))?.mode?.id

    @Test fun presetsAreThereAndNoneIsOn() {
        assertEquals(listOf("work", "sleep", "personal"), FocusConfig().modes.map { it.id })
        assertEquals(false, FocusConfig().modes[1].schedule!!.enabled)
        assertNull(activeMode(FocusConfig(), at("2026-12-21T23:00")))
    }

    @Test fun windowCrossesMidnight() {
        val c = config(mode("sleep", night))
        assertNull(active(c, "2026-12-21T22:29"))
        assertEquals("sleep", active(c, "2026-12-21T22:30"))
        assertEquals("sleep", active(c, "2026-12-22T06:59"))
        assertNull(active(c, "2026-12-22T07:00"))
        assertEquals(at("2026-12-22T07:00").toInstant(), activeMode(c, at("2026-12-21T23:00"))!!.until)
    }

    @Test fun daysNameTheDayTheWindowStarts() {
        val c = config(mode("sleep", night.copy(days = setOf(1))))
        assertEquals("sleep", active(c, "2026-12-22T01:00"))
        assertNull(active(c, "2026-12-21T01:00"))
        assertNull(active(c, "2026-12-22T23:00"))
        val work = config(mode("work", office))
        assertEquals("work", active(work, "2026-12-21T10:00"))
        assertNull(active(work, "2026-12-26T10:00"))
    }

    @Test fun sameStartAndEndMeansAWholeDay() {
        val c = config(mode("a", Schedule(days = setOf(1), start = 60, end = 60)))
        assertEquals("a", active(c, "2026-12-22T00:59"))
        assertNull(active(c, "2026-12-22T01:00"))
    }

    @Test fun switchedOffScheduleDoesNothing() {
        assertNull(active(config(mode("a", night.copy(enabled = false))), "2026-12-21T23:00"))
    }

    @Test fun byHandUntilTurnedOffOrForAWhile() {
        val c = config(mode("a", null))
        val forever = turnOn(c, "a", null, at("2026-12-21T10:00"))
        assertEquals("a", active(forever, "2027-01-30T10:00"))
        val half = turnOn(c, "a", 30, at("2026-12-21T10:00"))
        assertEquals("a", active(half, "2026-12-21T10:29"))
        assertNull(active(half, "2026-12-21T10:30"))
        assertNull(active(turnOff(forever, at("2026-12-21T11:00")), "2026-12-21T11:00"))
    }

    @Test fun byHandWinsOverScheduleUntilItRunsOut() {
        val c = turnOn(config(mode("work", office), mode("b", null)), "b", 60, at("2026-12-21T10:00"))
        assertEquals("b", active(c, "2026-12-21T10:30"))
        assertEquals("work", active(c, "2026-12-21T11:00"))
    }

    @Test fun turningOffInAWindowLastsUntilThatWindowEnds() {
        val c = turnOff(config(mode("sleep", night)), at("2026-12-21T23:00"))
        assertNull(active(c, "2026-12-22T06:00"))
        assertEquals("sleep", active(c, "2026-12-22T22:30"))
    }

    @Test fun turningOffAHandStartedModeAlsoStopsItsWindow() {
        val on = turnOn(config(mode("work", office)), "work", null, at("2026-12-21T10:00"))
        assertNull(active(turnOff(on, at("2026-12-21T11:00")), "2026-12-21T12:00"))
    }

    @Test fun startingByHandUndoesTheEarlierOff() {
        val off = turnOff(config(mode("work", office)), at("2026-12-21T10:00"))
        val on = turnOn(off, "work", 30, at("2026-12-21T10:05"))
        assertEquals("work", active(on, "2026-12-21T11:00"))
    }

    @Test fun summerTimeKeepsWallClockEnds() {
        val c = config(mode("sleep", night))
        // Clocks go forward on 2026-03-29 and back on 2026-10-25.
        assertEquals("sleep", active(c, "2026-03-29T06:59"))
        assertNull(active(c, "2026-03-29T07:00"))
        assertEquals("sleep", active(c, "2026-10-25T06:59"))
        assertNull(active(c, "2026-10-25T07:00"))
        // A start inside the skipped hour still happens, an hour later on the clock.
        val gap = config(mode("a", Schedule(start = 2 * 60 + 30, end = 5 * 60)))
        assertEquals("a", active(gap, "2026-03-29T03:30"))
    }

    @Test fun nextChangeIsTheNearestBoundary() {
        val c = config(mode("work", office), mode("sleep", night))
        assertEquals(at("2026-12-21T17:00").toInstant(), nextChange(c, at("2026-12-21T10:00")))
        assertEquals(at("2026-12-21T22:30").toInstant(), nextChange(c, at("2026-12-21T17:00")))
        val half = turnOn(c, "work", 30, at("2026-12-21T18:00"))
        assertEquals(at("2026-12-21T18:30").toInstant(), nextChange(half, at("2026-12-21T18:00")))
        assertNull(nextChange(config(mode("a", null)), at("2026-12-21T10:00")))
    }
}
