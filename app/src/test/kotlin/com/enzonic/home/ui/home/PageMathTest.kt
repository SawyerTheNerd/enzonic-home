package com.enzonic.home.ui.home

import com.enzonic.home.model.AppItem
import com.enzonic.home.model.AppKey
import com.enzonic.home.model.Layout
import com.enzonic.home.model.LayoutOps
import com.enzonic.home.model.Page
import com.enzonic.home.model.PageEffect
import com.enzonic.home.model.Placed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PageMathTest {
    private fun shown(slots: PageSlots) = (0 until slots.size).map { if (slots.isFeed(it)) "feed" else "${slots.pageAt(it)}" }

    @Test
    fun `the feed stays at the left and pages follow`() {
        val slots = PageSlots(feed = true, pages = 3, endless = false)
        assertEquals(listOf("feed", "0", "1", "2"), shown(slots))
        assertEquals(2, slots.indexOf(1))
        assertEquals(3, slots.indexOf(9))
    }

    @Test
    fun `endless adds one copy at each open end`() {
        assertEquals(listOf("2", "0", "1", "2", "0"), shown(PageSlots(feed = false, pages = 3, endless = true)))
        val fed = PageSlots(feed = true, pages = 3, endless = true)
        assertEquals(listOf("feed", "0", "1", "2", "0"), shown(fed))
        assertTrue(fed.isCopy(4))
        assertEquals(1, fed.indexOf(fed.pageAt(4)))
    }

    @Test
    fun `one page is never copied`() {
        assertEquals(listOf("0"), shown(PageSlots(feed = false, pages = 1, endless = true)))
    }

    @Test
    fun `a dragged item only turns to real pages`() {
        val slots = PageSlots(feed = false, pages = 2, endless = true)
        assertEquals(listOf(false, true, true, false), (0 until slots.size).map(slots::canDragTo))
    }

    @Test
    fun `the wallpaper runs from the first page to the last`() {
        val slots = PageSlots(feed = true, pages = 3, endless = false)
        assertEquals(0f, slots.wallpaperX(0f), 0.001f)
        assertEquals(0f, slots.wallpaperX(1f), 0.001f)
        assertEquals(0.5f, slots.wallpaperX(2f), 0.001f)
        assertEquals(1f, slots.wallpaperX(3f), 0.001f)
        assertEquals(0.5f, PageSlots(feed = false, pages = 1, endless = false).wallpaperX(0f), 0.001f)
    }

    @Test
    fun `the wallpaper runs back while wrapping round`() {
        val slots = PageSlots(feed = false, pages = 3, endless = true)
        assertEquals(1f, slots.wallpaperX(3f), 0.001f)
        assertEquals(0.5f, slots.wallpaperX(3.5f), 0.001f)
        assertEquals(0f, slots.wallpaperX(4f), 0.001f)
        assertEquals(1f, slots.wallpaperX(0f), 0.001f)
    }

    @Test
    fun `a page at rest or out of sight is left alone`() {
        for (effect in PageEffect.entries) {
            assertEquals(PageTransform(), pageTransform(effect, 0f))
            assertEquals(PageTransform(), pageTransform(effect, 1f))
            assertEquals(PageTransform(), pageTransform(effect, -1.5f))
        }
    }

    @Test
    fun `each effect changes a page half way`() {
        for (effect in PageEffect.entries - PageEffect.SLIDE) assertTrue(effect.name, pageTransform(effect, 0.4f) != PageTransform())
        assertEquals(PageTransform(), pageTransform(PageEffect.CARDS, -0.4f))
        assertEquals(0f, pageTransform(PageEffect.FLIP, 0.6f).alpha, 0f)
    }

    @Test
    fun `icons shrink and lose their names in a low grid`() {
        assertEquals(1f to true, fitIcons(cell = 90f, iconScale = 1f, baseIcon = 56f, labels = true))
        val (scale, named) = fitIcons(cell = 50f, iconScale = 1f, baseIcon = 56f, labels = true)
        assertEquals(false, named)
        assertEquals(44f / 56f, scale, 0.001f)
        assertEquals(0.4f, fitIcons(cell = 10f, iconScale = 1f, baseIcon = 56f, labels = false).first, 0.001f)
    }

    private fun item(id: String, x: Int, y: Int, w: Int = 1) = Placed(AppItem(id, AppKey(id, "A")), x, y, w, 1)

    @Test
    fun `a smaller grid says what it moved`() {
        val before = Layout(columns = 4, rows = 4, pages = listOf(Page("p", listOf(item("a", 0, 0), item("b", 3, 0)))))
        val after = LayoutOps.regrid(before, 3, 4)
        assertEquals("Moved 1 thing to fit.", whatMoved(before, after))
        assertNull(whatMoved(before, LayoutOps.regrid(before, 5, 4)))
    }

    @Test
    fun `half cells move nothing on whole cells`() {
        val before = Layout(pages = listOf(Page("p", listOf(item("a", 1, 1, w = 2)))))
        assertNull(whatMoved(before, LayoutOps.halfCells(before, true)))
    }

    @Test
    fun `a full page says a page was added`() {
        val before = Layout(columns = 4, rows = 4, pages = listOf(Page("p", (0..15).map { item("i$it", it % 4, it / 4) })))
        val words = whatMoved(before, LayoutOps.regrid(before, 3, 4))!!
        assertTrue(words, words.endsWith("Added 1 page."))
    }
}
