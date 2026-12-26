package com.enzonic.home.ui.home

import com.enzonic.home.model.PanelKind
import com.enzonic.home.model.PanelItem
import com.enzonic.home.model.FolderItem
import com.enzonic.home.apps.PackageKey
import com.enzonic.home.model.AppItem
import com.enzonic.home.model.AppKey
import com.enzonic.home.model.FolderPreview
import com.enzonic.home.model.OpenEffect
import com.enzonic.home.model.ShortcutItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderRulesTest {
    private fun key(name: String) = AppKey(name, "$name.Main", 0)
    private fun app(name: String) = AppItem(app = key(name))

    @Test
    fun previewsStayInsideTheFolderAndPutTheFirstAppOnTop() {
        for (preview in FolderPreview.entries) {
            for (count in 0..6) {
                val slots = previewSlots(preview, count)
                assertEquals(minOf(count, if (preview == FolderPreview.GRID) 4 else 3), slots.size)
                assertTrue(slots.all { it.item in 0 until count.coerceAtLeast(1) })
                assertTrue(slots.all { it.x - it.size / 2 >= 0f && it.x + it.size / 2 <= 1f })
                assertTrue(slots.all { it.y - it.size / 2 >= 0f && it.y + it.size / 2 <= 1f })
            }
        }
        assertEquals(0, previewSlots(FolderPreview.STACK, 3).last().item)
        assertEquals(0, previewSlots(FolderPreview.FAN, 3).last().item)
    }

    @Test
    fun hiddenAppsAndTheirShortcutsAreLeftOut() {
        val items = listOf(app("a"), app("b"), ShortcutItem(pkg = "b", shortcutId = "1", user = 0, label = "Chat"), app("c"))
        assertEquals(listOf("a", "c"), shownItems(items, setOf(key("b"))).map { (it as AppItem).app.pkg })
        // A renamed launcher activity is still the same hidden app.
        val renamed = AppKey("c", "c.Old", 0)
        assertTrue(shownItems(listOf(AppItem(app = renamed)), setOf(key("c"))) { key(it.pkg) }.isEmpty())
    }

    @Test
    fun aFolderCountsEachAppOnce() {
        val counts = mapOf(PackageKey("a", 0) to 3, PackageKey("b", 0) to 120, PackageKey("z", 0) to 9)
        assertEquals(123, unreadTotal(listOf(app("a"), app("a"), app("b")), counts))
        assertEquals("99+", badgeText(123))
        assertEquals("99", badgeText(99))
    }

    @Test
    fun badgeTextColourFollowsTheBadge() {
        assertTrue(whiteReadsOn(0xFFC62828.toInt()))
        assertTrue(whiteReadsOn(0xFF2F4F8F.toInt()))
        assertFalse(whiteReadsOn(0xFFFFC46B.toInt()))
        assertFalse(whiteReadsOn(0xFFB2FF00.toInt()))
        // Just either side of where white and the near-black read equally well.
        assertTrue(whiteReadsOn(0xFF777777.toInt()))
        assertFalse(whiteReadsOn(0xFF797979.toInt()))
    }

    @Test
    fun columnsShrinkOnlyWhenIconsDoNotFit() {
        assertEquals(4, folderColumns(4, 340f, 56f))
        assertEquals(5, folderColumns(6, 340f, 56f))
        assertEquals(2, folderColumns(6, 100f, 112f))
    }

    @Test
    fun movementFollowsTheSpeedSetting() {
        assertEquals(0, openMillis(OpenEffect.ZOOM, 0f))
        assertEquals(0, openMillis(OpenEffect.NONE, 1f))
        assertEquals(520, openMillis(OpenEffect.FADE, 2f))
    }

    @Test
    fun zoomStartsOnTheIconAndEndsInPlace() {
        val icon = Area(10f, 20f, 100f, 100f)
        val window = Area(100f, 200f, 400f, 500f)
        val start = openFrame(OpenEffect.ZOOM, 0f, icon, window)
        assertEquals(0.25f, start.scaleX, 0.001f)
        assertEquals(0.2f, start.scaleY, 0.001f)
        assertEquals(icon.x, window.x + start.x, 0.001f)
        assertEquals(icon.y, window.y + start.y, 0.001f)
        for (effect in OpenEffect.entries) assertEquals(Frame(), openFrame(effect, 1f, icon, window))
    }

    @Test
    fun tickingAppsKeepsWhatTheListDidNotOffer() {
        val shortcut = ShortcutItem(pkg = "s", shortcutId = "1", user = 0, label = "Chat")
        val named = AppItem(app = key("a"), label = "Mine")
        val items = listOf(named, shortcut, app("hidden"), app("gone"))
        val offered = setOf(key("a"), key("gone"), key("new"))
        val before = setOf(key("a"), key("gone"))
        val after = mergePicked(items, offered, before, setOf(key("a"), key("new")))
        assertEquals(named, after[0])
        assertEquals(shortcut, after[1])
        assertEquals(listOf("hidden", "new"), after.drop(2).map { (it as AppItem).app.pkg })
        assertEquals(items, mergePicked(items, offered, before, before))
    }

    @Test fun `a folder of only hidden apps shows nothing, unless it holds widgets`() {
        val folder = FolderItem(items = listOf(app("a"), app("b")))
        val hidden = setOf(key("a"), key("b"))
        assertTrue(allHidden(folder, shownItems(folder.items, hidden)))
        assertFalse(allHidden(folder, shownItems(folder.items, setOf(key("a")))))
        assertFalse(allHidden(folder.copy(wide = listOf(PanelItem(kind = PanelKind.CLOCK))), emptyList()))
        assertFalse(allHidden(folder.copy(items = emptyList()), emptyList()))
    }
}
