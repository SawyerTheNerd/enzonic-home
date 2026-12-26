package com.enzonic.home.ui.home

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.enzonic.home.model.Gesture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TapSwipeTest {
    private val at = Offset(500f, 1000f)
    private fun recogniser() = TapSwipe(slop = 20f, far = 100f, within = 300L)

    private fun TapSwipe.tap(where: Offset = at, time: Long = 0L) {
        down(where, time)
        assertNull(lift(where, time + 50))
    }

    private fun TapSwipe.swipe(to: Offset, time: Long, up: Boolean = true, down: Boolean = true, from: Offset = at): Gesture? {
        down(from, time)
        move(to, up, down)
        return lift(to, time + 100)
    }

    @Test fun `tap then swipe up or down`() {
        assertEquals(Gesture.DOUBLE_TAP_UP, recogniser().apply { tap() }.swipe(at - Offset(0f, 200f), 150))
        assertEquals(Gesture.DOUBLE_TAP_DOWN, recogniser().apply { tap() }.swipe(at + Offset(0f, 200f), 150))
    }

    @Test fun `a swipe without a tap is left alone`() {
        val r = recogniser()
        r.down(at, 0)
        assertFalse(r.move(at - Offset(0f, 200f), up = true, down = true))
        assertNull(r.lift(at - Offset(0f, 200f), 100))
    }

    @Test fun `a double tap is left to the page`() {
        val r = recogniser().apply { tap() }
        r.down(at, 150)
        assertFalse(r.move(at + Offset(5f, 5f), up = true, down = true))
        assertNull(r.lift(at, 200))
    }

    @Test fun `too late, too far away, too short or sideways is nothing`() {
        assertNull(recogniser().apply { tap() }.swipe(at - Offset(0f, 200f), 900))
        assertNull(recogniser().apply { tap() }.swipe(at - Offset(0f, 200f), 150, from = at + Offset(400f, 0f)))
        assertNull(recogniser().apply { tap() }.swipe(at - Offset(0f, 60f), 150))
        assertNull(recogniser().apply { tap() }.swipe(at + Offset(300f, -100f), 150))
    }

    @Test fun `a direction that does nothing is not taken`() {
        val r = recogniser().apply { tap() }
        r.down(at, 150)
        assertFalse(r.move(at + Offset(0f, 200f), up = true, down = false))
        assertNull(r.lift(at + Offset(0f, 200f), 250))
    }

    @Test fun `once taken it stays taken`() {
        val r = recogniser().apply { tap() }
        r.down(at, 150)
        assertTrue(r.move(at - Offset(0f, 40f), up = true, down = false))
        assertTrue(r.move(at, up = true, down = false))
    }
}

class MenuPlacementTest {
    private val safe = Rect(0f, 0f, 1000f, 2000f)
    private fun room(anchor: Rect, within: Rect = safe) = menuRoom(anchor, within, width = 600, gap = 20, minHeight = 400, preferred = 800)

    private fun menu(anchor: Rect, height: Int, within: Rect = safe): Rect {
        val room = room(anchor, within)
        val h = minOf(height, room.maxHeight)
        val at = menuOffset(room, anchor, within, room.width, h, 20)
        return Rect(at.x.toFloat(), at.y.toFloat(), (at.x + room.width).toFloat(), (at.y + h).toFloat())
    }

    private fun assertClear(anchor: Rect, height: Int = 3000, within: Rect = safe) {
        val menu = menu(anchor, height, within)
        assertFalse("$menu covers $anchor", menu.overlaps(anchor))
        assertTrue("$menu leaves $within", menu.left >= within.left && menu.right <= within.right)
        assertTrue("$menu leaves $within", menu.top >= within.top && menu.bottom <= within.bottom)
    }

    @Test fun `near every edge it stays on screen and off the item`() {
        for (x in listOf(0f, 400f, 850f)) for (y in listOf(0f, 500f, 1000f, 1850f)) assertClear(Rect(x, y, x + 150f, y + 150f))
    }

    @Test fun `above when there is room, else below`() {
        assertEquals(MenuSide.ABOVE, room(Rect(400f, 1500f, 550f, 1650f)).side)
        assertEquals(MenuSide.BELOW, room(Rect(400f, 100f, 550f, 250f)).side)
    }

    @Test fun `beside a tall item`() {
        val tall = Rect(0f, 100f, 400f, 1900f)
        assertEquals(MenuSide.RIGHT, room(tall).side)
        assertClear(tall)
    }

    @Test fun `over only when nothing else fits`() {
        assertEquals(MenuSide.OVER, room(Rect(0f, 100f, 1000f, 1900f)).side)
    }

    @Test fun `a short screen`() {
        val land = Rect(0f, 0f, 2000f, 900f)
        assertClear(Rect(900f, 400f, 1050f, 550f), within = land)
    }
}

class SwipeUpTest {
    @Test fun `only a clearly upward move counts`() {
        assertTrue(isSwipeUp(Offset(5f, -40f), 20f))
        assertFalse(isSwipeUp(Offset(0f, 40f), 20f))
        assertFalse(isSwipeUp(Offset(60f, -40f), 20f))
        assertFalse(isSwipeUp(Offset(0f, -10f), 20f))
    }
}
