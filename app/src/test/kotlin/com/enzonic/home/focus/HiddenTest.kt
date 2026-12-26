package com.enzonic.home.focus

import com.enzonic.home.model.AppItem
import com.enzonic.home.model.AppKey
import com.enzonic.home.model.FolderItem
import com.enzonic.home.model.Layout
import com.enzonic.home.model.LinkItem
import com.enzonic.home.model.Page
import com.enzonic.home.model.Placed
import com.enzonic.home.model.ShortcutItem
import com.enzonic.home.model.WidgetItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class HiddenTest {
    private val key = AppKey("a", "a.Main")
    private val app = AppItem("app", key)
    private val other = AppItem("other", AppKey("b", "b.Main"))
    private val sibling = AppItem("sibling", AppKey("a", "a.Second"))
    private val work = AppItem("work", AppKey("a", "a.Main", 10))

    private fun page(id: String, vararg items: Placed) = Page(id, items.toList())

    @Test fun takenFromPagesDockAndFolders() {
        val layout = Layout(
            pages = listOf(
                page("1", Placed(app, 0, 0), Placed(FolderItem("f", items = listOf(app.copy(id = "in"), other)), 1, 0)),
                page("2", Placed(ShortcutItem("s", "a", "id", 0, "S"), 0, 0), Placed(LinkItem("l", "a", 0, "L"), 1, 0)),
            ),
            dock = listOf(app.copy(id = "docked"), sibling, work),
        )
        val result = withoutHiddenApp(layout, key)
        assertEquals(listOf(page("1", Placed(other, 1, 0))), result.pages)
        assertEquals(listOf(sibling, work), result.dock)
    }

    @Test fun aPopUpLosesTheHiddenName() {
        val widget = WidgetItem("w", "b/b.Widget", "B")
        val popUp = FolderItem("f", "Secret", listOf(app), listOf(widget), cover = true)
        val own = FolderItem("g", "Mine", listOf(app.copy(id = "in"), other))
        val result = withoutHiddenApp(Layout(pages = listOf(page("1", Placed(popUp, 0, 0), Placed(own, 1, 0)))), key)
        assertEquals("Folder", (result.find("f") as FolderItem).name)
        assertEquals(true, result.allItems().none { (it as? FolderItem)?.name == "Secret" })
    }

    @Test fun blankPagesStay() {
        val untouched = Layout(pages = listOf(page("1", Placed(other, 0, 0)), page("blank")))
        assertSame(untouched, withoutHiddenApp(untouched, key))
        val layout = Layout(pages = listOf(page("1", Placed(app, 0, 0)), page("blank")))
        assertEquals(listOf(page("blank")), withoutHiddenApp(layout, key).pages)
    }

    @Test fun renamedActivityOnAPageIsTakenToo() {
        val layout = Layout(dock = listOf(AppItem("old", AppKey("a", "a.Old"))))
        val result = withoutHiddenApp(layout, key) { if (it.cls == "a.Old") key else it }
        assertEquals(emptyList<Any>(), result.dock)
    }

    @Test fun hiddenFollowsARename() {
        val renamed = AppKey("a", "a.New")
        assertEquals(setOf(renamed), followRenamed(setOf(key), listOf(renamed, other.app)))
        assertEquals(setOf(key), followRenamed(setOf(key), listOf(renamed, key)))
        assertEquals(setOf(key), followRenamed(setOf(key), listOf(other.app, work.app)))
    }
}
