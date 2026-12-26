package com.enzonic.home.ui.home

import com.enzonic.home.model.PlateShape
import com.enzonic.home.model.StyleId
import org.junit.Assert.assertEquals
import org.junit.Test

class GridMathTest {
    @Test fun `the dock slot counts from the showing page`() {
        assertEquals(DockSpot(0, null), dockSpot(count = 3, columns = 5, page = 0, fraction = 0f))
        assertEquals(DockSpot(3, null), dockSpot(3, 5, 0, 1f))
        assertEquals(DockSpot(2, 1), dockSpot(3, 5, 0, 0.5f))
        assertEquals(DockSpot(5, null), dockSpot(7, 5, 1, 0f))
        assertEquals(DockSpot(7, null), dockSpot(7, 5, 1, 1f))
        assertEquals(DockSpot(7, 6), dockSpot(7, 5, 1, 0.75f))
    }

    @Test fun `an empty dock page takes an icon at its start`() {
        assertEquals(DockSpot(10, null), dockSpot(count = 10, columns = 5, page = 2, fraction = 0.9f))
        assertEquals(DockSpot(0, null), dockSpot(0, 5, 0, 0.5f))
    }

    @Test fun `a spare dock page appears only when the others are full`() {
        assertEquals(1, dockPageCount(shown = 0, others = 0, columns = 5, max = 3, dragging = false))
        assertEquals(1, dockPageCount(5, 5, 5, 3, dragging = false))
        assertEquals(2, dockPageCount(5, 5, 5, 3, dragging = true))
        assertEquals(1, dockPageCount(4, 4, 5, 3, dragging = true))
        assertEquals(1, dockPageCount(5, 5, 5, 1, dragging = true))
        assertEquals(2, dockPageCount(6, 5, 5, 3, dragging = true))
    }

    @Test fun `icons shrink to fit dense grids`() {
        assertEquals(56f, fitIcon(56f, 90f, 110f, 24f))
        assertEquals(26f, fitIcon(56f, 30f, 90f, 24f))
        assertEquals(20f, fitIcon(56f, 90f, 30f, 24f))
    }

    @Test fun `only some styles put a plate behind the dock`() {
        assertEquals(PlateShape.NONE, dockPlate(PlateShape.STYLE, StyleId.ENZONIC))
        assertEquals(PlateShape.CARD, dockPlate(PlateShape.STYLE, StyleId.DASHBOARD))
        assertEquals(PlateShape.BAR, dockPlate(PlateShape.BAR, StyleId.DASHBOARD))
    }

    @Test fun `a low cell takes fewer label lines, then none`() {
        assertEquals(2, labelLines(cellHeight = 90f, lineHeight = 16f, wanted = 2))
        assertEquals(1, labelLines(50f, 16f, 2))
        assertEquals(0, labelLines(40f, 16f, 2))
    }
}
