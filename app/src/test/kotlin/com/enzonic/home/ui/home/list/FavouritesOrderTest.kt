package com.enzonic.home.ui.home.list

import com.enzonic.home.apps.withFavourite
import com.enzonic.home.model.AppItem
import com.enzonic.home.model.AppKey
import com.enzonic.home.model.FolderItem
import com.enzonic.home.model.Item
import com.enzonic.home.model.Layout
import com.enzonic.home.model.LayoutOps
import com.enzonic.home.model.Page
import com.enzonic.home.model.PanelItem
import com.enzonic.home.model.PanelKind
import com.enzonic.home.model.Placed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FavouritesOrderTest {
    private fun key(id: String) = AppKey("p.$id", "c", 0)
    private fun app(id: String) = AppItem(id, key(id))
    private fun folder(id: String, name: String, vararg apps: String, cover: Boolean = false) =
        FolderItem(id, name, apps.map(::app), cover = cover)

    /** Each page four across, filled in reading order. */
    private fun layout(vararg pages: List<Item>, dock: List<Item> = emptyList()) = Layout(
        columns = 4,
        rows = 5,
        pages = pages.mapIndexed { n, items -> Page("page$n", items.mapIndexed { i, item -> Placed(item, i % 4, i / 4) }) },
        dock = dock,
    )

    private fun Layout.order() = LayoutOps.favourites(this).map { it.id }

    private fun assertSameCells(before: Layout, after: Layout) {
        fun cells(l: Layout) = l.pages.map { page -> page.items.map { listOf(it.x, it.y, it.w, it.h) } }
        assertEquals(cells(before), cells(after))
        assertEquals(before.order().sorted(), after.order().sorted())
        assertEquals(before.dock.size, after.dock.size)
    }

    @Test
    fun aFolderBetweenKeepsItsPlace() {
        val start = layout(listOf(app("a"), folder("f", "Work", "x", "y"), app("b"), app("c")))
        val rows = listOf("a", "b", "c")
        assertEquals(listOf("b", "f", "a", "c"), moveFavourite(start, "a", rows, 1).order())
        assertEquals(listOf("b", "f", "c", "a"), moveFavourite(start, "a", rows, 2).order())
        assertEquals(listOf("c", "f", "a", "b"), moveFavourite(start, "c", rows, 0).order())
    }

    @Test
    fun aHiddenAppBetweenKeepsItsPlace() {
        val start = layout(listOf(app("a"), app("hidden"), app("b")))
        assertEquals(listOf("b", "hidden", "a"), moveFavourite(start, "a", listOf("a", "b"), 1).order())
        assertEquals(listOf("b", "hidden", "a"), moveFavourite(start, "b", listOf("a", "b"), 0).order())
    }

    @Test
    fun itMovesAcrossPagesAndTheDock() {
        val start = layout(listOf(app("a"), app("b")), listOf(app("c")), dock = listOf(app("d"), app("e")))
        val rows = start.order()
        val across = moveFavourite(start, "a", rows, 2)
        assertEquals(listOf("b", "c", "a", "d", "e"), across.order())
        assertSameCells(start, across)
        val into = moveFavourite(start, "a", rows, 3)
        assertEquals(listOf("a", "e"), into.dock.map { it.id })
        assertSameCells(start, into)
        val out = moveFavourite(start, "e", rows, 0)
        assertEquals("e", out.pages[0].items[0].item.id)
        assertEquals(listOf("c", "d"), out.dock.map { it.id })
        assertSameCells(start, out)
    }

    @Test
    fun aWidgetIsNeverMovedOrCovered() {
        val widget = Placed(PanelItem("w", PanelKind.CLOCK), 0, 1, 4, 2)
        val start = Layout(
            columns = 4,
            rows = 5,
            pages = listOf(Page("p", listOf(Placed(app("a"), 3, 0), widget, Placed(app("b"), 1, 4), Placed(app("c"), 2, 3)))),
        )
        val rows = start.order()
        assertEquals(listOf("a", "c", "b"), rows)
        for (id in rows) for (to in rows.indices) {
            val next = moveFavourite(start, id, rows, to)
            assertEquals(rows.toMutableList().apply { remove(id); add(to, id) }, next.order())
            assertEquals(widget, next.pages[0].items.first { it.item.id == "w" })
            assertSameCells(start, next)
        }
    }

    @Test
    fun firstToLastAndBackRestores() {
        val start = layout(listOf(app("a"), folder("f", "Work", "x", "y"), app("b")), listOf(app("c")), dock = listOf(app("d")))
        val rows = listOf("a", "b", "c", "d")
        val there = moveFavourite(start, "a", rows, 3)
        assertEquals(listOf("b", "f", "c", "d", "a"), there.order())
        assertEquals(start, moveFavourite(there, "a", listOf("b", "c", "d", "a"), 0))
    }

    @Test
    fun whatIsGoneOrOutOfRangeIsLeftAlone() {
        val start = layout(listOf(app("a"), app("b"), app("c")))
        assertEquals(start, moveFavourite(start, "gone", listOf("a", "b", "c"), 1))
        assertEquals(start, moveFavourite(start, "gone", listOf("gone", "a", "b"), 2))
        assertEquals(start, moveFavourite(start, "a", listOf("a", "b", "c"), 3))
        assertEquals(start, moveFavourite(start, "a", listOf("a", "b", "c"), -1))
        // One that went away while its neighbour was dragged past it.
        assertEquals(listOf("b", "c", "a"), moveFavourite(start, "a", listOf("a", "gone", "b", "c"), 3).order())
    }

    @Test
    fun appsInFoldersComeLastAndSayWhere() {
        val start = layout(listOf(folder("f", "Work", "x", "y"), app("a"), folder("g", "Folder", "z", "v")), dock = listOf(app("b")))
        val got = chosenFavourites(start, emptySet())
        assertEquals(listOf("a", "b", "x", "y", "z", "v"), got.map { it.id })
        assertEquals(listOf(null, null, "In Work", "In Work", "In a folder", "In a folder"), got.map { it.place })
    }

    @Test
    fun aHiddenAppIsNotNamedByItsPopUp() {
        val start = layout(listOf(folder("f", "Secret", "a", "b", "c", cover = true)))
        assertEquals(listOf("Has a pop-up", "In Secret", "In Secret"), chosenFavourites(start, emptySet()).map { it.place })
        assertEquals(listOf("b" to "In a folder", "c" to "In a folder"), chosenFavourites(start, setOf(key("a"))).map { it.id to it.place })
    }

    @Test
    fun aRenamedAppKeepsWhatTheLayoutCallsIt() {
        val now = AppKey("p.a", "new", 0)
        val got = chosenFavourites(layout(listOf(app("a"))), emptySet()) { if (it == key("a")) now else it }.single()
        assertEquals(now, got.app)
        assertEquals(key("a"), got.stored)
    }

    @Test
    fun takingOutTheLastAppOfAPageTakesThePageToo() {
        val start = layout(listOf(app("a")), listOf(app("b")))
        assertEquals(1, withFavourite(start, key("b"), false).pages.size)
    }

    @Test
    fun aPopUpLosesTheNameOfTheAppTakenOut() {
        val start = layout(listOf(folder("f", "Mail", "a", "b", "c", cover = true)))
        fun name(l: Layout) = (LayoutOps.favourites(l).single() as FolderItem).name
        assertEquals("Folder", name(withFavourite(start, key("a"), false)))
        assertEquals("Mail", name(withFavourite(start, key("b"), false)))
    }

    private fun drag(vararg ids: String) = RowDrag().apply {
        show(ids.toList())
        ids.forEach { measured(it, 100) }
    }

    @Test
    fun rowsStandAsideForTheDraggedOne() {
        val drag = drag("a", "b", "c")
        drag.drag("a", 160f)
        assertEquals(listOf(160f, -100f, -100f), listOf("a", "b", "c").map(drag::shift))
        assertEquals(2, drag.drop("a"))
        assertNull(drag.dragged)
        assertEquals(0f, drag.shift("b"), 0f)
    }

    @Test
    fun aRowStaysAmongTheRows() {
        val drag = drag("a", "b", "c")
        drag.drag("b", 5000f)
        assertEquals(100f, drag.shift("b"), 0f)
        drag.drag("b", -5000f)
        assertEquals(-100f, drag.shift("b"), 0f)
        assertEquals(0, drag.drop("b"))
    }

    @Test
    fun scrollingCountsTowardsTheMove() {
        val drag = drag("a", "b", "c")
        drag.drag("a", 40f)
        drag.scrolledBy(60f)
        assertEquals(100f, drag.shift("a"), 0f)
        assertEquals(1, drag.drop("a"))
    }

    @Test
    fun anAppUninstalledMidDragIsLetGo() {
        val drag = drag("a", "b", "c")
        drag.drag("b", 60f)
        drag.show(listOf("a", "c"))
        assertNull(drag.dragged)
        assertEquals(-1, drag.drop("b"))
    }

    @Test
    fun aRowGoneFromAboveLeavesTheDraggedOneUnderTheFinger() {
        val drag = drag("a", "b", "c", "d")
        drag.drag("c", 10f)
        drag.show(listOf("b", "c", "d"))
        // Its slot is 100 higher now, so it shows 100 further from it.
        assertEquals(100f, drag.shift("c"), 0f)
        assertEquals(2, drag.drop("c"))
    }

    @Test
    fun aSecondFingerNeitherTakesOverNorDrops() {
        val drag = drag("a", "b", "c")
        drag.drag("a", 60f)
        drag.drag("c", -60f)
        assertEquals("a", drag.dragged)
        assertEquals(-1, drag.drop("c"))
        drag.cancel("c")
        assertEquals("a", drag.dragged)
        drag.cancel("a")
        assertTrue(drag.dragged == null)
    }
}
