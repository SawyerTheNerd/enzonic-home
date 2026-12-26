package com.enzonic.home.focus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BreakRulesTest {
    private val minute = 60_000L

    private fun on(at: Long, pkg: String, cls: String = "main") = UsageEvent(at * minute, UsageKind.RESUMED, pkg, cls)

    private fun off(at: Long, pkg: String, cls: String = "main", kind: UsageKind = UsageKind.PAUSED) =
        UsageEvent(at * minute, kind, pkg, cls)

    private fun stretch(vararg events: UsageEvent, now: Long = 100) = BreakRules.currentStretch(events.toList(), now * minute)

    @Test
    fun movingBetweenScreensKeepsTheStretch() {
        assertEquals(
            Stretch("maps", 1 * minute),
            stretch(on(1, "maps"), off(5, "maps"), on(5, "maps", "detail"), off(6, "maps", kind = UsageKind.STOPPED)),
        )
    }

    @Test
    fun aLateStopDoesNotCloseAScreenThatCameBack() {
        assertEquals(
            Stretch("maps", 1 * minute),
            stretch(on(1, "maps"), off(2, "maps"), on(2, "maps"), off(3, "maps", kind = UsageKind.STOPPED)),
        )
    }

    @Test
    fun anotherAppOrTheScreenGoingOffStartsAfresh() {
        assertEquals(Stretch("maps", 20 * minute), stretch(on(1, "maps"), off(10, "maps"), on(10, "mail"), off(20, "mail"), on(20, "maps")))
        assertEquals(Stretch("maps", 30 * minute), stretch(on(1, "maps"), off(10, "", kind = UsageKind.SCREEN_OFF), on(30, "maps")))
        assertNull(stretch(on(1, "maps"), off(10, "maps")))
        assertNull(stretch(on(1, "maps"), off(10, "", kind = UsageKind.SCREEN_OFF)))
    }

    private fun step(start: Long?, now: Long, reminded: Long = 0, excluded: Boolean = false, blocked: Boolean = false) =
        BreakRules.step(start?.let { Stretch("maps", it * minute) }, now * minute, 30, reminded * minute, excluded, blocked)

    @Test
    fun remindsOnceAfterTheLimit() {
        assertEquals(BreakStep(null, 40 * minute), step(start = 10, now = 25))
        assertEquals(BreakStep(Stretch("maps", 10 * minute), 70 * minute), step(start = 10, now = 40))
        assertEquals(BreakStep(null, 100 * minute), step(start = 10, now = 70, reminded = 10))
    }

    @Test
    fun nothingToRemindAboutLooksAgainAfterTheLimit() {
        assertEquals(BreakStep(null, 80 * minute), step(start = null, now = 50))
        assertEquals(BreakStep(null, 80 * minute), step(start = 10, now = 50, excluded = true))
    }

    @Test
    fun aCallOrFocusModeOnlyDelaysIt() {
        assertEquals(BreakStep(null, 50 * minute + BreakRules.RETRY), step(start = 10, now = 50, blocked = true))
        assertEquals(BreakStep(null, 40 * minute), step(start = 10, now = 25, blocked = true))
    }
}
