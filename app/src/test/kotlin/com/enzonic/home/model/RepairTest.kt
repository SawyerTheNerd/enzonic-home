package com.enzonic.home.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class RepairTest {
    private fun app(id: String) = AppItem(id, AppKey("p.$id", "c", 0))

    private fun widget(id: String) = WidgetItem(id, "p/c", "W", widgetId = 5)

    private fun Layout.ids() = allItems().map { it.id }.toList()

    @Test
    fun aCleanLayoutIsTheSameInstance() {
        val layout = Layout(pages = listOf(Page("one", listOf(Placed(app("a"), 0, 0)))), dock = listOf(app("b")))
        assertSame(layout, layout.withoutRepeatedIds())
    }

    @Test
    fun aRepeatedPageGetsNewIdsAndTheFirstKeepsIts() {
        val page = Page("one", listOf(Placed(widget("w"), 0, 0)))
        val got = Layout(pages = listOf(page, page), main = "one").withoutRepeatedIds()
        assertEquals("one", got.pages[0].id)
        assertEquals(2, got.pages.map { it.id }.toSet().size)
        assertEquals("w", got.ids()[0])
        assertEquals(2, got.ids().toSet().size)
        assertEquals(0, got.mainPage)
        // The widget id stays with the first, so removing the copy can't free it.
        assertEquals(5, (got.pages[0].items[0].item as WidgetItem).widgetId)
        assertNull((got.pages[1].items[0].item as WidgetItem).widgetId)
    }

    @Test
    fun aRepeatAboveTheDockIsFound() {
        val got = Layout(pages = listOf(Page("one", listOf(Placed(widget("w"), 0, 0)))), dockWidget = widget("w")).withoutRepeatedIds()
        assertEquals(2, got.ids().toSet().size)
        assertNull((got.dockWidget as WidgetItem).widgetId)
    }

    @Test
    fun repeatsInsideFoldersAndStacksAreFound() {
        val folder = FolderItem("f", items = listOf(app("a"), app("a")), wide = listOf(widget("a")))
        val stack = StackItem("s", listOf(widget("f"), widget("s")))
        val got = Layout(pages = listOf(Page("one", listOf(Placed(folder, 0, 0), Placed(stack, 1, 0))))).withoutRepeatedIds()
        assertEquals(got.ids().size, got.ids().toSet().size)
        assertEquals("f", got.ids()[0])
        assertEquals("a", got.ids()[1])
    }
}
