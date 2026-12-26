package com.enzonic.home.notifications

import com.enzonic.home.apps.PackageKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private val mail = PackageKey("mail", 0)
private val chat = PackageKey("chat", 0)
private val workChat = PackageKey("chat", 10)

private fun notice(
    key: String,
    pkg: PackageKey = mail,
    time: Long = 0,
    group: String = key,
    summary: Boolean = false,
    ongoing: Boolean = false,
    clearable: Boolean = !ongoing,
    badge: Boolean = true,
    number: Int = 0,
) = Notice(
    key = key, pkg = pkg, appName = pkg.pkg, title = "Title $key", text = "Text $key", time = time, group = group,
    isGroupSummary = summary, isOngoing = ongoing, isClearable = clearable, canShowBadge = badge, number = number,
    actions = listOf(NoticeAction("Reply", null)),
)

private fun show(
    all: List<Notice>,
    quiet: Set<PackageKey> = emptySet(),
    ignored: Set<PackageKey> = emptySet(),
    locked: Set<PackageKey> = emptySet(),
) = NoticeRules.visible(all, NoticeFilters(quiet, ignored, locked))

class NoticeRulesTest {
    @Test
    fun countsClearableNoticesPerAppAndProfile() {
        val all = listOf(notice("a"), notice("b"), notice("c", chat), notice("d", workChat))
        assertEquals(mapOf(mail to 2, chat to 1, workChat to 1), NoticeRules.counts(all))
    }

    @Test
    fun leavesOutOngoingUnclearableAndUnbadged() {
        val all = listOf(notice("a", ongoing = true), notice("b", clearable = false), notice("c", badge = false))
        assertEquals(emptyMap<PackageKey, Int>(), NoticeRules.counts(all))
    }

    @Test
    fun groupSummaryCountsOnlyWhenItIsAlone() {
        val withChildren = listOf(notice("s", group = "g", summary = true), notice("a", group = "g"), notice("b", group = "g"))
        assertEquals(mapOf(mail to 2), NoticeRules.counts(withChildren))
        assertEquals(mapOf(mail to 1), NoticeRules.counts(listOf(notice("s", group = "g", summary = true))))
    }

    @Test
    fun aSummaryWhoseChildrenAllSleepIsNeitherListedNorCounted() {
        val summary = notice("s", group = "g", summary = true)
        val asleep = listOf(notice("a", group = "g"), notice("b", group = "g"))
        val shown = NoticeRules.withoutEmptied(listOf(summary), asleep)
        assertEquals(emptyList<Notice>(), shown)
        assertEquals(emptyMap<PackageKey, Int>(), NoticeRules.counts(shown))
        // With one still awake the summary stays, covered as before. One with no sleepers stands for its group.
        val some = listOf(summary, asleep[0])
        assertEquals(some, NoticeRules.withoutEmptied(some, listOf(asleep[1])))
        assertEquals(listOf(summary), NoticeRules.withoutEmptied(listOf(summary), listOf(notice("c", group = "h"))))
    }

    @Test
    fun usesTheAppsNumberOnlyForASingleNotice() {
        assertEquals(mapOf(mail to 7), NoticeRules.counts(listOf(notice("a", number = 7))))
        assertEquals(mapOf(mail to 1), NoticeRules.counts(listOf(notice("a", number = 0))))
        assertEquals(mapOf(mail to 2), NoticeRules.counts(listOf(notice("a", number = 7), notice("b"))))
    }

    @Test
    fun groupsNewestFirstWithOngoingLast() {
        val all = listOf(
            notice("player", PackageKey("music", 0), time = 100, ongoing = true),
            notice("m1", mail, time = 10),
            notice("c1", chat, time = 20),
            notice("m2", mail, time = 30),
            notice("m3", mail, time = 90, ongoing = true),
        )
        val groups = NoticeRules.grouped(all)
        assertEquals(listOf("mail", "chat", "music"), groups.map { it.pkg.pkg })
        assertEquals(listOf("m2", "m1", "m3"), groups.first().notices.map { it.key })
    }

    @Test
    fun hidesASummaryThatHasChildren() {
        val all = listOf(notice("s", group = "g", summary = true), notice("a", group = "g"))
        assertEquals(listOf("a"), NoticeRules.grouped(all).single().notices.map { it.key })
    }

    @Test
    fun masksLockedAppsButKeepsThemCounted() {
        val shown = show(listOf(notice("a"), notice("c", chat)), locked = setOf(mail))
        val masked = shown.first { it.pkg == mail }
        assertTrue(masked.masked)
        assertEquals("", masked.title)
        assertEquals("", masked.text)
        assertTrue(masked.actions.isEmpty())
        assertEquals("mail", masked.appName)
        assertEquals("Title c", shown.first { it.pkg == chat }.title)
        assertEquals(mapOf(mail to 1, chat to 1), NoticeRules.counts(shown))
    }

    @Test
    fun leavesOutQuietAndIgnoredAppsForThatProfileOnly() {
        val all = listOf(notice("a"), notice("c", chat), notice("w", workChat))
        assertEquals(listOf("w"), show(all, quiet = setOf(mail), ignored = setOf(chat)).map { it.key })
    }

    @Test
    fun dismissingTheLastChildTakesItsSummaryToo() {
        val all = listOf(notice("s", group = "g", summary = true), notice("a", group = "g"), notice("b", group = "g"))
        assertEquals(listOf("a"), NoticeRules.dismissKeys(all, listOf("a")))
        assertEquals(listOf("a", "b", "s"), NoticeRules.dismissKeys(all, listOf("a", "b")))
    }

    @Test
    fun neverDismissesWhatCannotBeCleared() {
        val all = listOf(notice("a", ongoing = true), notice("b"))
        assertEquals(listOf("b"), NoticeRules.dismissKeys(all, listOf("a", "b", "gone")))
    }
}

class MediaRulesTest {
    @Test
    fun picksThePlayingSessionElseTheFirst() {
        assertEquals("b", MediaRules.pick(listOf("a", "b")) { it == "b" })
        assertEquals("a", MediaRules.pick(listOf("a", "b")) { false })
        assertNull(MediaRules.pick(emptyList<String>()) { true })
    }

    @Test
    fun movesThePositionOnWhilePlaying() {
        assertEquals(15_000, MediaRules.position(10_000, updatedAt = 1000, speed = 1f, now = 6000, duration = 60_000, playing = true))
        assertEquals(20_000, MediaRules.position(10_000, updatedAt = 1000, speed = 2f, now = 6000, duration = 60_000, playing = true))
        assertEquals(10_000, MediaRules.position(10_000, updatedAt = 1000, speed = 1f, now = 6000, duration = 60_000, playing = false))
    }

    @Test
    fun keepsThePositionInsideTheTrack() {
        assertEquals(60_000, MediaRules.position(59_000, updatedAt = 1000, speed = 1f, now = 30_000, duration = 60_000, playing = true))
        assertEquals(0, MediaRules.position(-5, updatedAt = 0, speed = 1f, now = 0, duration = 60_000, playing = false))
        // A player that never says when it measured the position.
        assertEquals(10_000, MediaRules.position(10_000, updatedAt = 0, speed = 1f, now = 90_000, duration = 60_000, playing = true))
    }

    @Test
    fun hasNoProgressWithoutADuration() {
        assertNull(MediaRules.fraction(1000, 0))
        assertNull(MediaRules.fraction(1000, -1))
        assertEquals(0.25f, MediaRules.fraction(15_000, 60_000)!!, 0.0001f)
    }
}
