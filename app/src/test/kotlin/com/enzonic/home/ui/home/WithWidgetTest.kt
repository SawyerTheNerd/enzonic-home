package com.enzonic.home.ui.home

import com.enzonic.home.model.Drop
import com.enzonic.home.model.Layout
import com.enzonic.home.model.LayoutOps
import com.enzonic.home.model.StackItem
import com.enzonic.home.model.WidgetItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WithWidgetTest {
    private fun widget(id: String) = WidgetItem(id = id, provider = "com.example/.$id", label = id, widgetId = id.hashCode())
    private val empty = Layout()

    @Test
    fun onTheListAWidgetGoesAboveTheFavourites() {
        val after = withWidget(empty, widget("clock"), 4, 2, list = true)
        assertEquals("clock", after.dockWidget?.id)
        assertEquals(2, after.dockWidgetRows)
        assertEquals(empty.pages, after.pages)
    }

    @Test
    fun onTheListItsHeightStaysInRange() {
        assertEquals(Layout.DOCK_WIDGET_ROWS.last, withWidget(empty, widget("tall"), 4, 9, list = true).dockWidgetRows)
        assertEquals(Layout.DOCK_WIDGET_ROWS.first, withWidget(empty, widget("flat"), 9, 1, list = true).dockWidgetRows)
    }

    @Test
    fun onTheListASecondWidgetIsStackedOnTheFirst() {
        val one = withWidget(empty, widget("clock"), 4, 1, list = true)
        val two = withWidget(one, widget("notes"), 4, 3, list = true)
        assertEquals(listOf("clock", "notes"), (two.dockWidget as StackItem).items.map { it.id })
        val three = withWidget(two, widget("tasks"), 2, 2, list = true)
        assertEquals(listOf("clock", "notes", "tasks"), (three.dockWidget as StackItem).items.map { it.id })
        // Everything stays off the pages, which that home never shows.
        assertEquals(empty.pages, three.pages)
    }

    @Test
    fun onTheListNothingLandsOnAPageWhateverIsAsked() {
        val one = withWidget(empty, widget("clock"), 4, 1, list = true)
        val gone = withWidget(one, widget("notes"), 2, 2, list = true, page = 3, onto = "gone", spot = Drop.Cell(0, 0, 0))
        assertEquals(empty.pages, gone.pages)
        assertEquals(2, (gone.dockWidget as StackItem).items.size)
    }

    @Test
    fun onTheListAWidgetCanBeTakenAwayAgain() {
        val one = withWidget(empty, widget("clock"), 4, 1, list = true)
        assertNull(LayoutOps.remove(one, "clock").dockWidget)
    }

    @Test
    fun onAGridAWidgetGoesOnAPage() {
        val after = withWidget(empty, widget("clock"), 2, 2, list = false)
        assertNull(after.dockWidget)
        assertTrue(after.pages.flatMap { it.items }.any { it.item.id == "clock" })
    }

    @Test
    fun onAGridTheSpotAndTheStackStillCount() {
        val one = withWidget(empty, widget("clock"), 2, 2, list = false, spot = Drop.Cell(0, 0, 0))
        val clock = one.pages.first().items.single { it.item.id == "clock" }
        assertEquals(0 to 0, clock.x to clock.y)
        val two = withWidget(one, widget("notes"), 2, 2, list = false, onto = "clock")
        assertEquals(listOf("clock", "notes"), (two.pages.first().items.single().item as StackItem).items.map { it.id })
    }
}
