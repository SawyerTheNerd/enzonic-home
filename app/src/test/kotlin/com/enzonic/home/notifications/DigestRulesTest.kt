package com.enzonic.home.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class DigestRulesTest {
    private val mail = ChosenApp("mail")
    private val apps = setOf(mail)
    private val zone = ZoneId.of("Europe/London")

    private fun holds(facts: NoticeFacts) = DigestRules.holds(facts, apps, "home")

    private fun at(text: String) = ZonedDateTime.of(java.time.LocalDateTime.parse(text), zone)

    private fun millis(text: String) = at(text).toInstant().toEpochMilli()

    @Test
    fun holdsAnOrdinaryNoticeOfAChosenApp() {
        assertTrue(holds(NoticeFacts(mail)))
        assertTrue(holds(NoticeFacts(mail, category = "msg")))
        assertFalse(holds(NoticeFacts(ChosenApp("other"))))
        assertFalse(holds(NoticeFacts(ChosenApp("mail", user = 10))))
        assertFalse(DigestRules.holds(NoticeFacts(ChosenApp("home")), setOf(ChosenApp("home")), "home"))
    }

    @Test
    fun neverHoldsUrgentOrRunningOnes() {
        listOf("call", "missed_call", "alarm", "reminder", "event", "navigation", "transport", "stopwatch").forEach {
            assertFalse(it, holds(NoticeFacts(mail, category = it)))
        }
        assertFalse(holds(NoticeFacts(mail, ongoing = true)))
        assertFalse(holds(NoticeFacts(mail, clearable = false)))
        assertFalse(holds(NoticeFacts(mail, foregroundService = true)))
        assertFalse(holds(NoticeFacts(mail, media = true)))
        assertFalse(holds(NoticeFacts(mail, fullScreen = true)))
        assertFalse(holds(NoticeFacts(mail, importantConversation = true)))
        assertFalse(holds(NoticeFacts(mail, groupSummary = true)))
    }

    @Test
    fun aNoticeThatFinishedItsWaitPasses() {
        val held = Held(due = 1_000_000)
        assertTrue(DigestRules.passes(held, 1_000_000))
        assertTrue(DigestRules.passes(held, 1_000_000 - DigestRules.SLACK))
        assertFalse(DigestRules.passes(held, 1_000_000 - DigestRules.SLACK - 1))
        assertFalse(DigestRules.passes(null, 1_000_000))
    }

    @Test
    fun aRepostJustAfterWakingPassesAndALaterOneWaits() {
        val woken = Held(due = 1_000_000, passed = 1_000_000)
        assertTrue(DigestRules.passes(woken, 1_005_000))
        assertFalse(DigestRules.passes(woken, 1_000_000 + DigestRules.SLACK))
    }

    @Test
    fun nextSetTimeIsStrictlyLater() {
        val prefs = DigestPrefs(times = setOf(9 * 60, 18 * 60))
        assertEquals(millis("2026-03-02T09:00"), DigestRules.nextRelease(prefs, at("2026-03-02T08:00")))
        assertEquals(millis("2026-03-02T18:00"), DigestRules.nextRelease(prefs, at("2026-03-02T09:00")))
        assertEquals(millis("2026-03-03T09:00"), DigestRules.nextRelease(prefs, at("2026-03-02T23:00")))
        assertNull(DigestRules.nextRelease(DigestPrefs(times = emptySet()), at("2026-03-02T08:00")))
    }

    @Test
    fun everyFewHoursCountsFromMidnight() {
        val prefs = DigestPrefs(everyHours = 4)
        assertEquals(millis("2026-03-02T12:00"), DigestRules.nextRelease(prefs, at("2026-03-02T09:30")))
        assertEquals(millis("2026-03-03T00:00"), DigestRules.nextRelease(prefs, at("2026-03-02T21:00")))
    }

    @Test
    fun clockChangesStillGiveALaterTime() {
        // 01:30 does not exist on 29 March 2026, and happens twice on 25 October.
        val prefs = DigestPrefs(times = setOf(90))
        val spring = at("2026-03-29T00:00")
        assertTrue(DigestRules.nextRelease(prefs, spring)!! > spring.toInstant().toEpochMilli())
        val autumn = at("2026-10-25T01:45").withLaterOffsetAtOverlap()
        assertEquals(millis("2026-10-26T01:30"), DigestRules.nextRelease(prefs, autumn))
    }

    @Test
    fun releasesWhatTheSettingsNoLongerHold() {
        val now = at("2026-03-02T08:00")
        val on = DigestPrefs(enabled = true, apps = apps)
        val held = Held(due = 0, pkg = "mail")
        assertFalse(DigestRules.freed(held, on, now))
        assertTrue(DigestRules.freed(held, on.copy(enabled = false), now))
        assertTrue(DigestRules.freed(held, on.copy(apps = emptySet()), now))
        assertTrue(DigestRules.freed(held, on.copy(times = emptySet()), now))
        assertTrue(DigestRules.freed(held.copy(user = 10), on, now))
    }

    @Test
    fun oldWaitsAreForgotten() {
        val day = 24 * 60 * 60_000L
        val held = mapOf("old" to Held(0), "new" to Held(2 * day))
        assertEquals(setOf("new"), DigestRules.prune(held, 2 * day).keys)
    }

    @Test
    fun aPersonsSnoozeIsNotHomesToWakeOrHoldAgain() {
        val own = Held(due = 1_000_000)
        val theirs = own.copy(byPerson = true)
        assertTrue(DigestRules.ownWait(own))
        assertFalse(DigestRules.ownWait(theirs))
        assertFalse(DigestRules.ownWait(own.copy(passed = 5)))
        // A post that lands before Android has put it to sleep must not replace the person's time.
        assertTrue(DigestRules.asleepByPerson(theirs, 0))
        assertFalse(DigestRules.asleepByPerson(own, 0))
        assertFalse(DigestRules.asleepByPerson(null, 0))
        assertFalse(DigestRules.asleepByPerson(theirs, 1_000_000))
        assertTrue(DigestRules.passes(theirs, 1_000_000))
    }

    @Test
    fun hashHidesTheKey() {
        val hash = DigestRules.hash("0|mail|7|Alex|10001")
        assertEquals(16, hash.length)
        assertFalse("Alex" in hash)
        assertEquals(hash, DigestRules.hash("0|mail|7|Alex|10001"))
        assertNotEquals(hash, DigestRules.hash("0|mail|8|Alex|10001"))
    }
}
