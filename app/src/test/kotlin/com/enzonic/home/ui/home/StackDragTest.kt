package com.enzonic.home.ui.home

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.enzonic.home.model.Layout
import com.enzonic.home.model.Page
import com.enzonic.home.model.PanelItem
import com.enzonic.home.model.PanelKind
import com.enzonic.home.model.Placed
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StackDragTest {
    @Test fun `only the middle of a widget takes another into a stack`() {
        assertTrue(overMiddle(150f, 150f, 100f, 100f, 100f, 100f))
        assertFalse(overMiddle(110f, 150f, 100f, 100f, 100f, 100f))
        assertFalse(overMiddle(150f, 190f, 100f, 100f, 100f, 100f))
        assertFalse(overMiddle(250f, 150f, 100f, 100f, 100f, 100f))
    }

    @Test fun `resting stacks only where the grid is drawn and widgets can't overlap`() {
        val clock = PanelItem("clock", PanelKind.CLOCK)
        val layout = Layout(pages = listOf(Page("p", listOf(Placed(clock, 0, 0, 4, 2)))))
        val bounds = Rect(0f, 0f, 400f, 600f)
        fun under(base: Layout, noGrid: Boolean) = stackUnder(base, 0, "other", Offset(200f, 100f), bounds, noGrid)
        assertEquals("clock", under(layout, noGrid = false))
        assertNull(under(layout.copy(overlap = true), noGrid = false))
        assertNull(under(layout, noGrid = true))
    }

    @Test fun `a widget that was waiting before drops had a place still loads`() {
        val old = """{"widgetId":7,"onto":"s","page":2}"""
        assertEquals(PendingWidget(7, onto = "s", page = 2), Json.decodeFromString<PendingWidget>(old))
    }
}
