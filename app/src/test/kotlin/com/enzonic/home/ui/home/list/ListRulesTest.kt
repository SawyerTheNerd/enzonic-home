package com.enzonic.home.ui.home.list

import com.enzonic.home.apps.PackageKey
import com.enzonic.home.model.AppItem
import com.enzonic.home.model.AppKey
import com.enzonic.home.model.FolderItem
import com.enzonic.home.notifications.Notice
import com.enzonic.home.ui.AlphabetBend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ListRulesTest {
    private fun app(id: String) = AppItem(id, AppKey("p.$id", "c", 0))

    private fun notice(key: String, time: Long, masked: Boolean = false, summary: Boolean = false, ongoing: Boolean = false) = Notice(
        key, PackageKey("p.a", 0), "A", "T $key", "x", time, "g", isGroupSummary = summary, isOngoing = ongoing, masked = masked,
    )

    @Test
    fun appsGroupByFoldedLetterWithHashFirst() {
        val got = sections(listOf("Éclair", "1Password", "apple", "Echo", "Zoom")) { it }
        assertEquals(listOf("#", "A", "E", "Z"), got.map { it.letter })
        assertEquals(listOf("Éclair", "Echo"), got[2].entries)
    }

    @Test
    fun otherScriptsFollowTheAlphabet() {
        val marks = marksFor(listOf("Я", "A"))
        assertEquals(28, marks.size)
        assertEquals("Я", marks.last())
    }

    @Test
    fun aLetterWithoutAppsLeadsToTheNextOne() {
        val marks = marksFor(emptyList())
        val present = listOf("A", "M")
        assertEquals(0, sectionFor(present, marks, "#"))
        assertEquals(1, sectionFor(present, marks, "B"))
        assertEquals(1, sectionFor(present, marks, "Z"))
    }

    @Test
    fun aPopUpLosesTheNameOfItsHiddenApp() {
        val widget = com.enzonic.home.model.WidgetItem("w", "p/c", "W")
        val popUp = FolderItem("f", "Secret", listOf(app("b")), wide = listOf(widget), cover = true)
        assertEquals("Folder", (withoutHidden(popUp, setOf(AppKey("p.b", "c", 0))) as FolderItem).name)
        assertEquals("Secret", (withoutHidden(popUp, emptySet()) as FolderItem).name)
    }

    @Test
    fun aFolderWithOnlyWidgetsLeftStays() {
        val widget = com.enzonic.home.model.WidgetItem("w", "p/c", "W")
        val folder = FolderItem("f", "F", listOf(app("b")), wide = listOf(widget))
        val got = withoutHidden(folder, setOf(AppKey("p.b", "c", 0))) as FolderItem
        assertTrue(got.items.isEmpty())
        assertEquals(listOf(widget), got.wide)
    }

    @Test
    fun theNewestReadableNoticeIsShown() {
        val mine = setOf(PackageKey("p.a", 0))
        val all = listOf(notice("old", 1), notice("new", 5), notice("sum", 9, summary = true), notice("on", 10, ongoing = true))
        assertEquals("new", newestNotice(all, mine)?.key)
        assertNull(newestNotice(listOf(notice("m", 1, masked = true)), mine))
    }

    @Test
    fun foldersCountTheUseOfEverythingInside() {
        val folder = FolderItem("f", "F", listOf(app("b"), app("c")))
        val got = byUse(listOf(app("a"), folder, app("d")), mapOf("p.a" to 5L, "p.b" to 3L, "p.c" to 4L))
        assertEquals(listOf("f", "a", "d"), got.map { it.id })
    }

    @Test
    fun reorderCountsHiddenPlaces() {
        val full = listOf("a", "hidden", "b", "c")
        val visible = listOf("a", "b", "c")
        assertEquals(2, reorderSteps(full, visible, "a", 1))
        assertEquals(-3, reorderSteps(full, visible, "c", 0))
        assertEquals(0, reorderSteps(full, visible, "a", 7))
    }

    @Test
    fun aRowMovesPastTheMiddleOfItsNeighbour() {
        val heights = listOf(100, 100, 100)
        assertEquals(0, dropIndex(heights, 0, 49f))
        assertEquals(1, dropIndex(heights, 0, 51f))
        assertEquals(2, dropIndex(heights, 0, 500f))
        assertEquals(0, dropIndex(heights, 2, -260f))
    }

    @Test
    fun theAlphabetFitsInSixtyPercentOfTheHeight() {
        val bend = AlphabetBend.fit(27, 1000f, 100f)
        assertTrue(bend.height <= 600.01f)
        assertTrue(bend.top >= 0f && bend.top + bend.height <= 1000f)
        assertEquals(0, bend.indexAt(-50f))
        assertEquals(26, bend.indexAt(5000f))
        for (i in 0 until 27) assertEquals(i, bend.indexAt(bend.rest(i)))
    }

    @Test
    fun bentLettersKeepTheirOrderAndDoNotOverlapAtThePeak() {
        val bend = AlphabetBend.fit(27, 1000f, 100f)
        // Text is drawn at three quarters of a slot.
        val glyph = bend.pitch * 0.75f
        for (finger in listOf(bend.rest(0), bend.rest(13), bend.rest(26), 437f)) {
            for (i in 0 until 26) {
                val gap = bend.y(i + 1, finger, 1f) - bend.y(i, finger, 1f)
                assertTrue(gap > 0f)
                val need = glyph * (bend.scale(i, finger, 1f) + bend.scale(i + 1, finger, 1f)) / 2
                assertTrue("overlap at $i: $gap < $need", gap >= need * 0.95f)
            }
        }
        assertEquals(bend.rest(4), bend.y(4, 500f, 0f), 0.001f)
        assertEquals(1f, bend.out(13, bend.rest(13), 1f), 0.001f)
    }

    @Test
    fun tinySlotsWriteOnlySomeLetters() {
        val bend = AlphabetBend.fit(27, 200f, 40f)
        assertEquals(3, bend.labelStride(12f))
    }

    @Test
    fun hiddenAppsLeaveFoldersToo() {
        val hidden = setOf(AppKey("p.a", "c", 0))
        val folder = FolderItem("f", "F", listOf(app("a"), app("b")))
        assertEquals(listOf("b"), (withoutHidden(folder, hidden) as FolderItem).items.map { it.id })
        assertNull(withoutHidden(FolderItem("g", "G", listOf(app("a"))), hidden))
    }

    @Test
    fun aRenamedActivityStaysHidden() {
        val now = AppKey("p.a", "new", 0)
        assertNull(withoutHidden(app("a"), setOf(now)) { now })
    }

    @Test
    fun aDraggedRowScrollsTheListOnlyTowardsTheEdgeItIsNear() {
        assertEquals(0f, edgeScroll(400f, 50, 1000, -10f, 100f, 8f), 0.001f)
        assertEquals(-4f, edgeScroll(50f, 50, 1000, -10f, 100f, 8f), 0.001f)
        assertEquals(-8f, edgeScroll(-200f, 50, 1000, -10f, 100f, 8f), 0.001f)
        assertEquals(4f, edgeScroll(900f, 50, 1000, 10f, 100f, 8f), 0.001f)
        assertEquals(0f, edgeScroll(50f, 50, 1000, 10f, 100f, 8f), 0.001f)
    }
}
