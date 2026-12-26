package com.enzonic.home.notifications

import com.enzonic.home.apps.PackageKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

class SnoozeTest {
    private val zone = ZoneId.of("Europe/London")

    private fun at(text: String) = ZonedDateTime.of(LocalDateTime.parse(text), zone)

    private fun millis(text: String) = at(text).toInstant().toEpochMilli()

    private fun notice(key: String, group: String = key, summary: Boolean = false, masked: Boolean = false) =
        Notice(key, PackageKey("mail", 0), "Mail", "title $key", "", 0, group, isGroupSummary = summary, masked = masked)

    @Test
    fun choicesGiveTheirTimes() {
        val now = at("2026-03-02T22:50")
        assertEquals(millis("2026-03-02T23:05"), SnoozeChoice.QUARTER.until(now))
        assertEquals(millis("2026-03-02T23:50"), SnoozeChoice.HOUR.until(now))
        assertEquals(millis("2026-03-03T01:50"), SnoozeChoice.THREE_HOURS.until(now))
        assertEquals(millis("2026-03-03T08:00"), SnoozeChoice.MORNING.until(now))
    }

    @Test
    fun runningAndFixedOnesCannotBeSnoozed() {
        assertTrue(HeldRules.snoozable(notice("a")))
        assertFalse(HeldRules.snoozable(notice("a").copy(isOngoing = true)))
        assertFalse(HeldRules.snoozable(notice("a").copy(isClearable = false)))
    }

    @Test
    fun soonestFirstAndUnknownTimesLast() {
        val due = mapOf("late" to 20L, "soon" to 10L)
        val rows = HeldRules.rows(listOf(notice("unknown"), notice("late"), notice("soon"))) { due[it] }
        assertEquals(listOf("title soon", "title late", "title unknown"), rows.map { it.title })
        assertNull(rows.last().due)
    }

    @Test
    fun aLockedAppGetsOneLineWithNoTitle() {
        val due = mapOf("a" to 20L, "b" to 10L)
        val rows = HeldRules.rows(listOf(notice("a", masked = true), notice("b", masked = true))) { due[it] }
        assertEquals(1, rows.size)
        assertNull(rows[0].title)
        assertEquals(10L, rows[0].due)
        assertEquals(listOf("a", "b"), rows[0].keys)
    }

    @Test
    fun aCoveredSummaryNeitherShowsNorWakesWithItsChildren() {
        val all = listOf(notice("s", group = "g", summary = true), notice("a", group = "g"), notice("b", group = "g"))
        assertEquals(listOf(listOf("a"), listOf("b")), HeldRules.rows(all) { null }.map { it.keys })
    }

    @Test
    fun aSummaryIsNotSnoozedWhileOneOfItsGroupSleeps() {
        val summary = notice("s", group = "g", summary = true)
        val child = notice("a", group = "g")
        assertEquals(listOf(child), HeldRules.safeToSnooze(listOf(summary, child), setOf("g")))
        assertEquals(listOf(summary, child), HeldRules.safeToSnooze(listOf(summary, child), setOf("other")))
    }

    @Test
    fun aWaitThatRanOutIsNotListed() {
        val due = mapOf("gone" to 1_000L, "now" to 100_000L)
        val all = listOf(notice("gone"), notice("now"), notice("unknown"))
        val rows = HeldRules.rows(all, now = 100_000L + HeldRules.LATE) { due[it] }
        assertEquals(listOf("title now", "title unknown"), rows.map { it.title })
    }
}
