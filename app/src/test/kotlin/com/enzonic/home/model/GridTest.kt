package com.enzonic.home.model

import com.enzonic.home.account.Parsed
import com.enzonic.home.account.fromPayload
import com.enzonic.home.account.keepWidgets
import com.enzonic.home.account.syncDoc
import com.enzonic.home.account.toPayload
import com.enzonic.home.data.HomeJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Half cells, overlap, stacks, pages, the dock's size and actions. */
class GridTest {
    private fun key(name: String) = AppKey("pkg.$name", "Main")
    private fun app(name: String) = AppItem(name, key(name))
    private fun widget(name: String) = WidgetItem(name, "pkg.$name/.W", name, widgetId = 3)
    private fun layout(vararg items: Placed, dock: List<Item> = emptyList()) =
        Layout(columns = 4, rows = 5, pages = listOf(Page("p0", items.toList())), dock = dock)

    @Test fun `half cells there and back changes nothing`() {
        val start = layout(Placed(app("a"), 0, 0), Placed(app("b"), 3, 4), Placed(widget("w"), 1, 1, 2, 3))
        val half = LayoutOps.halfCells(start, true)
        assertEquals(8 to 10, half.gridW to half.gridH)
        assertEquals(Placed(app("b"), 6, 8, 2, 2), half.pages[0].items[1])
        assertEquals(start, LayoutOps.halfCells(half, false))
    }

    @Test fun `a new icon takes a whole cell on the half grid`() {
        val half = LayoutOps.halfCells(layout(Placed(app("a"), 0, 0)), true)
        val placed = LayoutOps.add(half, app("b")).pages[0].items.last()
        assertEquals(listOf(2, 0, 2, 2), listOf(placed.x, placed.y, placed.w, placed.h))
    }

    @Test fun `leaving half cells keeps everything apart`() {
        val half = LayoutOps.halfCells(layout(), true)
            .let { LayoutOps.drop(it, app("a"), Drop.Cell(0, 1, 1))!! }
            .let { LayoutOps.drop(it, app("b"), Drop.Cell(0, 3, 1))!! }
        val whole = LayoutOps.halfCells(half, false)
        val items = whole.pages[0].items
        assertEquals(2, items.size)
        assertFalse(items[0].overlaps(items[1]))
    }

    @Test fun `widgets may lie on each other only while allowed`() {
        val start = LayoutOps.overlap(layout(Placed(widget("a"), 0, 0, 2, 2), Placed(widget("b"), 2, 2, 2, 2)), true)
        val over = LayoutOps.resize(start, "b", 1, 1, 2, 2)!!
        assertTrue(over.pages[0].items[0].overlaps(over.pages[0].items[1]))
        assertTrue(syncDoc(over, Appearance()).let { fromPayload(HomeJson.encodeToString(com.enzonic.home.account.SyncDoc.serializer(), it)) } is Parsed.Ok)
        val apart = LayoutOps.overlap(over, false).pages[0].items
        assertFalse(apart[0].overlaps(apart[1]))
    }

    @Test fun `the main page follows its page around`() {
        val start = Layout(pages = listOf(Page("a"), Page("b"), Page("c")), main = "b")
        assertEquals(1, start.mainPage)
        assertEquals(2, LayoutOps.movePage(start, 1, 2).mainPage)
        assertEquals(0, LayoutOps.removePage(start, "b").mainPage)
        assertEquals(listOf("a", "c"), LayoutOps.removePage(start, "b").pages.map { it.id })
        assertEquals(1, LayoutOps.removePage(Layout(pages = listOf(Page("a"))), "a").pages.size)
    }

    @Test fun `a smaller dock sends the rest to the pages`() {
        val start = layout(dock = (1..5).map { app("d$it") })
        val small = LayoutOps.dockSize(start, 3, 1)
        assertEquals(listOf("d1", "d2", "d3"), small.dock.map { it.id })
        assertEquals(listOf("d4", "d5"), small.pages[0].items.map { it.item.id })
        assertNull(LayoutOps.drop(small, app("new"), Drop.Dock(0)))
        assertNotNull(LayoutOps.drop(LayoutOps.dockSize(small, 3, 2), app("new"), Drop.Dock(0)))
    }

    @Test fun `stacking widgets and taking them out again`() {
        val panel = PanelItem("p", PanelKind.NOTES)
        val start = layout(Placed(widget("w"), 0, 0, 2, 2), Placed(panel, 2, 0, 2, 2), Placed(app("a"), 0, 3))
        val both = LayoutOps.stack(start, panel, "w")!!
        val stack = both.pages[0].items.first()
        assertEquals(listOf("w", "p"), (stack.item as StackItem).items.map { it.id })
        assertEquals(2 to 2, stack.w to stack.h)
        assertEquals("w", LayoutOps.remove(both, "p").pages[0].items.first().item.id)
        assertNull(LayoutOps.stack(start, panel, "a"))
        assertNull(LayoutOps.stack(start, panel, "p"))
    }

    @Test fun `pop-ups and widget folders outlive their last app`() {
        val popup = FolderItem("f", "Chat", listOf(app("a")), cover = true)
        val widgets = FolderItem("g", "Day", emptyList(), wide = listOf(widget("w")))
        val plain = FolderItem("h", "Old", listOf(app("b")))
        val l = LayoutOps.tidy(layout(Placed(popup, 0, 0), Placed(widgets, 1, 0), Placed(plain, 2, 0)))
        assertEquals(listOf("f", "g", "b"), l.pages[0].items.map { it.item.id })
        assertEquals(listOf("g", "b"), LayoutOps.remove(l, "a").pages[0].items.map { it.item.id })
    }

    @Test fun `an uninstalled app leaves no links, actions or swipes behind`() {
        val gone = Action(GestureAction.APP, key("x"))
        val start = layout(
            Placed(LinkItem("l", "pkg.x", 0, "Page"), 0, 0),
            Placed(ActionItem("t", gone), 1, 0),
            Placed(app("a").copy(swipe = gone), 2, 0),
            Placed(ActionItem("s", Action(GestureAction.SEARCH)), 3, 0),
        )
        val left = LayoutOps.removePackage(start, "pkg.x", 0).pages[0].items.map { it.item }
        assertEquals(listOf("a", "s"), left.map { it.id })
        assertFalse((left[0] as AppItem).swipe?.kind == GestureAction.APP)
    }

    @Test fun `moving along the list crosses into the dock`() {
        val start = layout(Placed(app("a"), 0, 0), Placed(widget("w"), 0, 1, 2, 1), Placed(app("b"), 0, 2), dock = listOf(app("c")))
        assertEquals(listOf("a", "b", "c"), LayoutOps.favourites(start).map { it.id })
        val moved = LayoutOps.nudge(start, "b", 1, across = true)
        assertEquals(listOf("a", "c", "b"), LayoutOps.favourites(moved).map { it.id })
        assertEquals(start, LayoutOps.nudge(start, "b", 1))
    }

    @Test fun `links and hidden apps' actions stay on the phone`() {
        val hidden = key("secret")
        val link = LinkItem("l", "pkg.web", 0, "Page", uri = "intent:private")
        val start = layout(Placed(link, 0, 0), Placed(ActionItem("t", Action(GestureAction.APP, hidden)), 1, 0), Placed(app("a"), 2, 0))
        val look = Appearance(gestures = Gestures().with(Gesture.TWO_UP, Action(GestureAction.APP, hidden, label = "Secret")))
        val text = toPayload(start, look, setOf(hidden))
        assertFalse("private" in text)
        assertFalse("secret" in text.lowercase())
        val back = keepWidgets((fromPayload(text) as Parsed.Ok).doc.layout, start)
        assertEquals("intent:private", (back.find("l") as LinkItem).uri)
    }

    @Test fun `settings outside their range are refused`() {
        assertTrue(Appearance().isSane())
        assertFalse(Appearance(iconScale = 9f).isSane())
        assertFalse(Appearance(iconScale = Float.NaN).isSane())
        assertFalse(Appearance(drawer = DrawerLook(columns = 0)).isSane())
        assertFalse(Appearance(pages = Pages(padH = 1000)).isSane())
    }

    @Test fun `a file from the first version still opens`() {
        val old = """{"columns":4,"rows":6,"pages":[{"id":"p","items":[{"item":{"type":"app","id":"a","app":{"pkg":"x","cls":"y"}},"x":1,"y":2}]}],"dock":[]}"""
        val l = HomeJson.decodeFromString(Layout.serializer(), old)
        assertEquals(1 to 0, l.unit to l.mainPage)
        assertEquals("a", l.pages[0].items.single().item.id)
        val look = HomeJson.decodeFromString(Appearance.serializer(), """{"style":"MINIMAL","swipeUp":"DRAWER","feedPage":true}""")
        assertEquals(StyleId.MINIMAL, look.style)
        assertEquals(GestureAction.DRAWER, look.gestures.up.kind)
    }

    @Test fun `night runs over midnight`() {
        val look = Appearance(nightFrom = 21 * 60, nightTo = 7 * 60)
        assertTrue(look.isNight(23 * 60) && look.isNight(0) && look.isNight(6 * 60 + 59))
        assertFalse(look.isNight(7 * 60) || look.isNight(12 * 60))
        assertTrue(look.copy(nightFrom = 60, nightTo = 120).isNight(90))
    }

    @Test fun `a step moves or resizes, and stops at the edge`() {
        val start = layout(Placed(widget("w"), 0, 0, 2, 2), Placed(app("a"), 2, 0))
        val moved = LayoutOps.step(start, "w", dx = 1)!!
        assertEquals(1, moved.pages[0].items.first { it.item.id == "w" }.x)
        assertFalse(moved.pages[0].items[0].overlaps(moved.pages[0].items[1]))
        assertEquals(3, LayoutOps.step(start, "w", dh = 1)!!.pages[0].items.first { it.item.id == "w" }.h)
        assertNull(LayoutOps.step(start, "w", dx = -1))
        assertNull(LayoutOps.step(start, "gone", dx = 1))
    }

    @Test fun `widgets change places within a stack`() {
        val stack = StackItem("s", listOf(widget("a"), widget("b"), widget("c")))
        val start = layout(Placed(stack, 0, 0, 2, 2))
        fun order(l: Layout) = (l.find("s") as StackItem).items.map { it.id }
        assertEquals(listOf("b", "a", "c"), order(LayoutOps.moveInStack(start, "s", "b", -1)))
        assertEquals(listOf("a", "c", "b"), order(LayoutOps.moveInStack(start, "s", "b", 1)))
        assertEquals(start, LayoutOps.moveInStack(start, "s", "a", -1))
    }

    @Test fun `a drop only clears the pages it emptied`() {
        val before = Layout(columns = 4, rows = 5, pages = listOf(Page("p0", listOf(Placed(app("a"), 0, 0))), Page("blank")))
        val after = LayoutOps.drop(before, app("a"), Drop.Cell(2, 0, 0))!!
        assertEquals(listOf("blank"), LayoutOps.dropEmptied(before, after).pages.map { it.id }.dropLast(1))
    }

    @Test fun `only a drop that changes something counts`() {
        val before = layout(Placed(app("a"), 0, 0), Placed(app("b"), 1, 0))
        val same = LayoutOps.drop(before, app("a"), Drop.Cell(0, 0, 0))!!
        assertTrue(LayoutOps.sameSpots(before, same))

        val folder = layout(Placed(FolderItem("f", "Chat", listOf(app("c"), app("d"))), 0, 0))
        val split = LayoutOps.drop(folder, app("c"), Drop.Cell(0, 2, 2))!!
        assertFalse(LayoutOps.sameSpots(folder, split))

        val two = before.copy(pages = before.pages + Page("p1", listOf(Placed(app("e"), 0, 0))))
        val emptied = LayoutOps.dropEmptied(two, LayoutOps.drop(two, app("e"), Drop.Dock(0))!!)
        assertFalse(LayoutOps.sameSpots(two, emptied))
    }
}
