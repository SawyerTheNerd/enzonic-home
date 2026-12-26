package com.enzonic.home.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class LayoutOpsTest {
    private fun app(name: String) = AppItem(id = name, app = AppKey("pkg.$name", "Main"))
    private fun layout(vararg items: Placed, dock: List<Item> = emptyList()) =
        Layout(columns = 4, rows = 5, pages = listOf(Page("p0", items.toList())), dock = dock)

    private fun Layout.at(id: String) = pages.flatMap { it.items }.first { it.item.id == id }

    private fun assertValid(l: Layout) {
        for (page in l.pages) for ((i, a) in page.items.withIndex()) {
            assertTrue("$a out of grid", a.x >= 0 && a.y >= 0 && a.x + a.w <= l.columns && a.y + a.h <= l.rows)
            for (b in page.items.drop(i + 1)) assertTrue("$a overlaps $b", !a.overlaps(b))
        }
        val ids = l.allItems().map { it.id }.toList()
        assertEquals("duplicate items", ids.size, ids.toSet().size)
        assertTrue(l.allItems().filterIsInstance<FolderItem>().all { it.items.size > 1 })
    }

    @Test fun `moving to an empty cell`() {
        val l = LayoutOps.drop(layout(Placed(app("a"), 0, 0)), app("a"), Drop.Cell(0, 3, 4))!!
        assertEquals(3 to 4, l.at("a").let { it.x to it.y })
        assertValid(l)
    }

    @Test fun `an occupied cell pushes its item to the nearest gap`() {
        val l = LayoutOps.drop(layout(Placed(app("a"), 0, 0), Placed(app("b"), 1, 0)), app("a"), Drop.Cell(0, 1, 0))!!
        assertEquals(1 to 0, l.at("a").let { it.x to it.y })
        assertEquals(1, l.at("b").let { abs(it.x - 1) + it.y })
        assertValid(l)
    }

    @Test fun `a full page refuses a newcomer`() {
        val full = (0 until 20).map { Placed(app("i$it"), it % 4, it / 4) }.toTypedArray()
        assertNull(LayoutOps.drop(layout(*full), app("new"), Drop.Cell(0, 1, 1)))
    }

    @Test fun `dropping past the last page adds one`() {
        val l = LayoutOps.drop(layout(Placed(app("a"), 0, 0), Placed(app("b"), 1, 0)), app("a"), Drop.Cell(1, 0, 0))!!
        assertEquals(2, l.pages.size)
        assertEquals("a", l.pages[1].items.single().item.id)
    }

    @Test fun `two apps make a folder and a third joins it`() {
        val start = layout(Placed(app("a"), 0, 0), Placed(app("b"), 1, 0), dock = listOf(app("c")))
        val two = LayoutOps.drop(start, app("a"), Drop.Merge("b"))!!
        val folder = two.pages[0].items.single().item as FolderItem
        assertEquals(listOf("b", "a"), folder.items.map { it.id })
        val three = LayoutOps.drop(two, app("c"), Drop.Merge(folder.id))!!
        assertEquals(3, (three.find(folder.id) as FolderItem).items.size)
        assertTrue(three.dock.isEmpty())
        assertValid(three)
    }

    @Test fun `dragging out of a pair dissolves the folder`() {
        val folder = FolderItem("f", "F", listOf(app("a"), app("b")))
        val l = LayoutOps.drop(layout(Placed(folder, 2, 2)), app("a"), Drop.Cell(0, 0, 0))!!
        assertEquals(2 to 2, l.at("b").let { it.x to it.y })
        assertNull(l.find("f"))
        assertValid(l)
    }

    @Test fun `an item cannot merge with itself and folders cannot nest`() {
        val folder = FolderItem("f", "F", listOf(app("a"), app("b")))
        val l = layout(Placed(folder, 0, 0), Placed(app("c"), 1, 0))
        assertNull(LayoutOps.drop(l, app("c"), Drop.Merge("c")))
        assertNull(LayoutOps.drop(l, folder, Drop.Merge("c")))
    }

    @Test fun `the dock takes icons up to its capacity`() {
        val l = layout(Placed(app("x"), 0, 0), dock = listOf("a", "b", "c", "d", "e").map(::app))
        assertNull(LayoutOps.drop(l, app("x"), Drop.Dock(0)))
        assertEquals(listOf("b", "a", "c", "d", "e"), LayoutOps.drop(l, app("a"), Drop.Dock(1))!!.dock.map { it.id })
    }

    @Test fun `resizing pushes neighbours and respects the grid`() {
        val w = WidgetItem("w", "p/c", "W")
        val l = layout(Placed(w, 0, 0, 2, 1), Placed(app("a"), 2, 0))
        val wide = LayoutOps.resize(l, "w", 0, 0, 4, 2)!!
        assertValid(wide)
        assertNotNull(wide.find("a"))
        assertNull(LayoutOps.resize(l, "w", 0, 0, 5, 1))
    }

    @Test fun `uninstalling removes the app everywhere but only for that profile`() {
        val folder = FolderItem("f", "F", listOf(app("a"), app("b"), app("c")))
        val work = AppItem("aw", AppKey("pkg.a", "Main", user = 10))
        val start = layout(Placed(folder, 0, 0), Placed(work, 1, 0), dock = listOf(app("a").copy(id = "a2")))
        val l = LayoutOps.removePackage(start, "pkg.a", 0)
        assertEquals(setOf("f", "b", "c", "aw"), l.allItems().map { it.id }.toSet())
    }

    @Test fun `shrinking the grid loses nothing`() {
        val items = (0 until 20).map { Placed(app("i$it"), it % 4, it / 4) }.toTypedArray()
        val l = LayoutOps.regrid(layout(*items), 3, 4)
        assertEquals(20, l.allItems().count())
        assertValid(l)
    }

    @Test fun `nudge swaps neighbours`() {
        val l = LayoutOps.nudge(layout(Placed(app("a"), 0, 0), Placed(app("b"), 1, 0)), "b", -1)
        assertEquals(listOf("b", "a"), LayoutOps.readingOrder(l.pages[0]).map { it.item.id })
    }

    @Test fun `random edits never lose, duplicate or overlap items`() {
        val rnd = Random(7)
        var l = layout(dock = listOf(app("d1"), app("d2")))
        repeat(12) { l = LayoutOps.add(l, app("a$it")) }
        for (id in listOf("w", "v", "u")) l = LayoutOps.add(l, widget(id), 3, 2)
        val expected = l.allItems().filter { it !is FolderItem && it !is StackItem }.map { it.id }.toSet()
        repeat(3000) {
            val items = l.allItems().toList()
            val item = items.random(rnd)
            val (w, h) = l.pages.flatMap { it.items }.firstOrNull { it.item.id == item.id }?.let { it.w to it.h } ?: (1 to 1)
            val drop = when (rnd.nextInt(3)) {
                0 -> Drop.Cell(rnd.nextInt(l.pages.size + 1), rnd.nextInt(4), rnd.nextInt(5))
                1 -> Drop.Merge(items.random(rnd).id)
                else -> Drop.Dock(rnd.nextInt(6))
            }
            LayoutOps.drop(l, item, drop, w, h)?.let { l = LayoutOps.dropEmptyPages(it) }
            assertValid(l)
            assertTrue(l.dock.all { it.isIcon } && l.dockWidget?.isIcon != true)
            assertEquals(expected, l.allItems().filter { it !is FolderItem && it !is StackItem }.map { it.id }.toSet())
        }
    }

    @Test fun `layouts survive a JSON round trip`() {
        val l = layout(
            Placed(FolderItem("f", "F", listOf(app("a"), ShortcutItem("s", "p", "id", 0, "S"))), 0, 0),
            Placed(WidgetItem("w", "p/c", "W", 3), 0, 1, 2, 2),
            Placed(PanelItem("c", PanelKind.CLOCK), 0, 4, 4, 1),
        ).copy(dockWidget = PanelItem("m", PanelKind.MEDIA), dockWidgetRows = 2)
        assertEquals(l, Json.decodeFromString<Layout>(Json.encodeToString(l)))
    }

    @Test fun `uninstalling removes only that profile's widget`() {
        val own = WidgetItem("w0", "pkg.a/.Widget", "A")
        val work = WidgetItem("w10", "pkg.a/.Widget", "A", user = 10)
        val start = layout(Placed(own, 0, 0), Placed(work, 1, 0))
        assertEquals(listOf("w10"), LayoutOps.removePackage(start, "pkg.a", 0).allItems().map { it.id }.toList())
        assertEquals(listOf("w0"), LayoutOps.removePackage(start, "pkg.a", 10).allItems().map { it.id }.toList())
    }

    private fun widget(id: String) = WidgetItem(id = id, provider = "pkg.$id/Widget", label = id, widgetId = 1)

    @Test fun `dropping a widget on a widget makes a stack that undoes to what was there`() {
        val start = layout(Placed(widget("a"), 0, 0, 2, 2), Placed(widget("b"), 2, 0, 2, 2))
        val l = LayoutOps.drop(start, widget("a"), Drop.Merge("b"))!!
        val placed = l.pages.single().items.single()
        assertEquals(2 to 0, placed.x to placed.y)
        assertEquals(listOf("b", "a"), (placed.item as StackItem).items.map { it.id })
        assertEquals(2, start.pages.single().items.size)
        assertValid(l)
    }

    @Test fun `a widget dropped on a stack is added to it`() {
        val stack = StackItem(id = "s", items = listOf(widget("a"), widget("b")))
        val l = LayoutOps.drop(layout(Placed(stack, 0, 0, 2, 2)), widget("c"), Drop.Merge("s"))!!
        assertEquals(listOf("a", "b", "c"), (l.at("s").item as StackItem).items.map { it.id })
    }

    @Test fun `a widget goes above the dock and keeps its height`() {
        val start = layout(Placed(widget("a"), 0, 0, 2, 2), dock = listOf(app("x")))
        val l = LayoutOps.drop(start, widget("a"), Drop.Dock(0), 2, 2)!!
        assertEquals(widget("a"), l.dockWidget)
        assertEquals(2, l.dockWidgetRows)
        assertEquals(listOf("x"), l.dock.map { it.id })
        assertTrue(l.pages.single().items.isEmpty())
        assertEquals(l, LayoutOps.drop(l, widget("a"), Drop.Dock(3), 4, 1))
        val back = LayoutOps.drop(l, widget("a"), Drop.Cell(0, 0, 0), 2, 2)!!
        assertNull(back.dockWidget)
        assertEquals("a", back.at("a").item.id)
        assertNull(LayoutOps.remove(l, "a").dockWidget)
        assertNull(LayoutOps.removePackage(l, "pkg.a", 0).dockWidget)
    }

    @Test fun `the height above the dock is in whole rows and has a limit`() {
        val start = layout().copy(unit = 2)
        fun rows(h: Int) = LayoutOps.drop(start, widget("a"), Drop.Dock(0), 4, h)!!.dockWidgetRows
        assertEquals(listOf(1, 1, 2, 3), listOf(1, 2, 3, 9).map(::rows))
    }

    @Test fun `a second widget above the dock makes a stack and a stack needs it free`() {
        val pair = StackItem("s", listOf(widget("c"), widget("d")))
        val start = layout(Placed(widget("b"), 0, 0), Placed(pair, 1, 0)).copy(dockWidget = widget("a"), dockWidgetRows = 2)
        val l = LayoutOps.drop(start, widget("b"), Drop.Dock(0))!!
        assertEquals(listOf("a", "b"), (l.dockWidget as StackItem).items.map { it.id })
        assertEquals(2, l.dockWidgetRows)
        assertNull(LayoutOps.drop(start, pair, Drop.Dock(0)))
        assertEquals(pair, LayoutOps.drop(start.copy(dockWidget = null), pair, Drop.Dock(0))!!.dockWidget)
        assertEquals(l.dockWidget!!.children, (LayoutOps.stack(start, widget("b"), "a")!!.dockWidget as StackItem).items)
        // Taking one out of the pair leaves the other in its place.
        assertEquals("a", LayoutOps.remove(l, "b").dockWidget?.id)
    }

    @Test fun `folders and stacks do not stack by dragging`() {
        val folder = FolderItem(id = "f", items = listOf(app("x"), app("y")))
        val stack = StackItem(id = "s", items = listOf(widget("a"), widget("b")))
        val start = layout(Placed(folder, 0, 0), Placed(stack, 1, 0), Placed(widget("c"), 2, 0))
        assertNull(LayoutOps.drop(start, widget("c"), Drop.Merge("f")))
        assertNull(LayoutOps.drop(start, stack, Drop.Merge("c")))
        assertNull(LayoutOps.drop(start, widget("c"), Drop.Merge("c")))
        assertNull(LayoutOps.drop(start, app("z"), Drop.Merge("c")))
    }
}
