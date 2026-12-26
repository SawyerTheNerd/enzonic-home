package com.enzonic.home.focus

import com.enzonic.home.focus.UsageKind.PAUSED
import com.enzonic.home.focus.UsageKind.RESUMED
import com.enzonic.home.focus.UsageKind.SCREEN_OFF
import com.enzonic.home.focus.UsageKind.STARTUP
import com.enzonic.home.focus.UsageKind.STOPPED
import org.junit.Assert.assertEquals
import org.junit.Test

class UsageTest {
    private fun e(time: Long, kind: UsageKind, pkg: String = "a", cls: String = "Main") = UsageEvent(time, kind, pkg, cls)

    @Test fun countsResumeToPause() {
        val events = listOf(e(10, RESUMED), e(30, PAUSED), e(31, STOPPED), e(40, RESUMED, "b"), e(45, PAUSED, "b"))
        assertEquals(mapOf("a" to 20L, "b" to 5L), foregroundTime(events, 0, 100))
    }

    @Test fun clipsSessionsThatStartedBeforeTheDayAndCountsTheOpenOne() {
        assertEquals(mapOf("a" to 20L), foregroundTime(listOf(e(10, RESUMED), e(120, PAUSED)), 100, 200))
        assertEquals(mapOf("a" to 50L), foregroundTime(listOf(e(150, RESUMED)), 100, 200))
    }

    @Test fun lateStopOfAnEarlierScreenDoesNotEndTheApp() {
        val events = listOf(e(0, RESUMED, cls = "A"), e(10, PAUSED, cls = "A"), e(10, RESUMED, cls = "B"), e(11, STOPPED, cls = "A"), e(30, PAUSED, cls = "B"))
        assertEquals(mapOf("a" to 30L), foregroundTime(events, 0, 100))
    }

    @Test fun lateStopAfterTheSameScreenReopenedIsIgnored() {
        val events = listOf(e(0, RESUMED), e(10, PAUSED), e(12, RESUMED), e(13, STOPPED), e(30, PAUSED))
        assertEquals(mapOf("a" to 28L), foregroundTime(events, 0, 100))
    }

    @Test fun screenOffEndsAndRestartForgets() {
        assertEquals(mapOf("a" to 10L), foregroundTime(listOf(e(0, RESUMED), e(10, SCREEN_OFF, "")), 0, 100))
        assertEquals(emptyMap<String, Long>(), foregroundTime(listOf(e(0, RESUMED), e(50, STARTUP, "")), 0, 100))
    }

    @Test fun rowsNameOnlyWhatMayBeNamed() {
        val used = mapOf("home" to 100L, "a" to 30L, "b" to 50L, "secret" to 20L, "sys" to 5L)
        val report = screenTime(used, labels = mapOf("a" to "Alpha", "b" to "Beta", "secret" to "Secret"), hidden = setOf("secret"), own = "home")
        assertEquals(105L, report.total)
        assertEquals(listOf("b", "a"), report.apps.map { it.pkg })
        assertEquals(25L, report.other)
    }
}
