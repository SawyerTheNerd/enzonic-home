package com.enzonic.home.ui.home

import com.enzonic.home.model.Layout
import org.junit.Assert.assertEquals
import org.junit.Test

class TextHomeTest {
    private val layout = Layout(columns = 4, rows = 6)
    private val unit = layout.gridW / layout.columns

    private fun rows(w: Int, h: Int) = widenedHeight(w * unit, h * unit, layout).toFloat() / unit

    @Test
    fun aPanelKeepsItsAreaWhenItIsWidened() {
        assertEquals(1f, rows(4, 1))
        assertEquals(1f, rows(2, 2))
        assertEquals(1f, rows(1, 1))
        assertEquals(2f, rows(3, 2))
        assertEquals(2f, rows(4, 2))
        assertEquals(4f, rows(4, 4))
    }

    @Test
    fun aPanelOfHalfARowIsNotMadeTaller() {
        assertEquals(1, widenedHeight(layout.gridW, 1, layout))
    }
}
