package com.enzonic.home.account

import com.enzonic.home.model.Action
import com.enzonic.home.model.AppItem
import com.enzonic.home.model.AppKey
import com.enzonic.home.model.Appearance
import com.enzonic.home.model.FolderItem
import com.enzonic.home.model.GestureAction
import com.enzonic.home.model.Gestures
import com.enzonic.home.model.Layout
import com.enzonic.home.model.Page
import com.enzonic.home.model.PanelItem
import com.enzonic.home.model.PanelKind
import com.enzonic.home.model.Placed
import com.enzonic.home.model.ShortcutItem
import com.enzonic.home.model.StyleId
import com.enzonic.home.model.StackItem
import com.enzonic.home.model.WidgetItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

fun app(id: String, pkg: String = "com.$id") = AppItem(id, AppKey(pkg, "$pkg.Main"))

fun sampleLayout() = Layout(
    pages = listOf(
        Page(
            "p1",
            listOf(
                Placed(app("a"), 0, 0),
                Placed(FolderItem("f", "Work", listOf(app("b"), ShortcutItem("s", "com.web", "tab", label = "Tab"))), 1, 0),
                Placed(WidgetItem("w", "com.clock/.Widget", "Clock", widgetId = 7), 0, 1, 2, 2),
                Placed(PanelItem("n", PanelKind.NOTES), 2, 1, 2, 2),
            ),
        ),
    ),
    dock = listOf(app("d")),
)

private val look = Appearance(style = StyleId.MINIMAL, iconScale = 1.1f)

class SyncPayloadTest {
    private fun ok(text: String) = (fromPayload(text) as Parsed.Ok).doc

    @Test fun roundTripDropsWidgetIds() {
        val text = toPayload(sampleLayout(), look)
        assertTrue(text.startsWith("""{"format":3,"layout":{"""))
        assertFalse("widgetId\":7" in text)
        val doc = ok(text)
        assertEquals(look, doc.appearance)
        assertEquals(null, (doc.layout.find("w") as WidgetItem).widgetId)
        assertEquals(sampleLayout().allItems().map { it.id }.toList(), doc.layout.allItems().map { it.id }.toList())
        assertEquals(text, doc.encode())
    }

    @Test fun hiddenAppsAndTheirShortcutsStayHere() {
        val text = toPayload(sampleLayout(), look, setOf(AppKey("com.a", "com.a.Main"), AppKey("com.web", "com.web.Main")))
        assertFalse("com.a.Main" in text)
        assertFalse("com.web" in text)
        assertEquals("com.b", (ok(text).layout.find("b") as AppItem).app.pkg)
    }

    @Test fun widgetsOfHiddenAppsStayHere() {
        val clock = WidgetItem("w", "com.clock/.Widget", "Clock", widgetId = 7)
        val mail = WidgetItem("m", "com.mail/.Widget", "Mail", widgetId = 8)
        val layout = Layout(pages = listOf(Page("p1", listOf(Placed(StackItem("s", listOf(clock, mail)), 0, 0, 2, 2)))))
        val hidden = setOf(AppKey("com.clock", "com.clock.Main"))
        val text = toPayload(layout, look, hidden)
        assertFalse("com.clock" in text)
        assertEquals("com.mail/.Widget", (ok(text).layout.find("m") as WidgetItem).provider)
        assertEquals(7, (withoutHidden(layout, hidden).find("w") as WidgetItem).widgetId)
    }

    @Test fun namesTheServerRefusesAreCleaned() {
        val layout = Layout(
            pages = listOf(
                Page(
                    "p1",
                    listOf(
                        Placed(app("a").copy(label = "Two\nlines"), 0, 0),
                        Placed(FolderItem("f", "W".repeat(250), listOf(app("b").copy(label = "In\u0000side"), app("c"))), 1, 0),
                        Placed(WidgetItem("w", "com.clock/.Widget", "Clock\t", widgetId = 7), 2, 0),
                        Placed(ShortcutItem("s", "com.web", "bad\nid", label = "Gone"), 3, 0),
                        Placed(ShortcutItem("t", "com.web", "x".repeat(900), label = "Long id"), 3, 1),
                    ),
                ),
            ),
        )
        val sent = ok(toPayload(layout, look)).layout
        assertEquals("Twolines", (sent.find("a") as AppItem).label)
        assertEquals(200, (sent.find("f") as FolderItem).name.length)
        assertEquals("Inside", ((sent.find("f") as FolderItem).items.first() as AppItem).label)
        assertEquals("Clock", (sent.find("w") as WidgetItem).label)
        assertEquals(null, sent.find("s"))
        assertEquals(900, (sent.find("t") as ShortcutItem).shortcutId.length)
    }

    @Test fun unknownFieldsAreIgnored() {
        val text = toPayload(sampleLayout(), look).replaceFirst("{", """{"later":true,""")
        assertEquals(look, ok(text).appearance)
    }

    @Test fun newerFormatIsNotApplied() {
        assertEquals(Parsed.Newer, fromPayload("""{"format":4,"layout":{"pages":[{"items":[{"item":{"type":"hologram"}}]}]}}"""))
    }

    @Test fun earlierFormatsAreStillRead() {
        val now = ok(toPayload(sampleLayout(), look))
        assertEquals(PAYLOAD_FORMAT, now.format)
        for (format in 1..2) {
            // Neither had anything above the dock.
            val text = toPayload(sampleLayout(), look).replaceFirst("\"format\":3", "\"format\":$format")
                .replace(",\"dockWidget\":null,\"dockWidgetRows\":1", "")
            assertFalse("dockWidget" in text)
            assertEquals(now, ok(text))
        }
    }

    @Test fun theWidgetAboveTheDockIsCarriedWithoutItsId() {
        val clock = WidgetItem("up", "com.clock/.Widget", "Clock", widgetId = 9)
        val layout = sampleLayout().copy(dockWidget = clock, dockWidgetRows = 2)
        val sent = ok(toPayload(layout, look)).layout
        assertEquals(clock.copy(widgetId = null), sent.dockWidget)
        assertEquals(2, sent.dockWidgetRows)
        assertEquals(clock, keepWidgets(sent, layout).dockWidget)
        assertEquals(null, ok(toPayload(layout, look, setOf(AppKey("com.clock", "com.clock.Main")))).layout.dockWidget)
    }

    @Test fun rejectsDamagedAndAbsurdContent() {
        val good = sampleLayout()
        fun page(vararg items: Placed) = good.copy(pages = listOf(Page("p1", items.toList())))
        val bad = listOf(
            good.copy(columns = 2),
            good.copy(columns = 13),
            good.copy(rows = 3),
            good.copy(rows = 13),
            good.copy(pages = emptyList()),
            good.copy(pages = List(31) { Page("p$it") }),
            good.copy(pages = listOf(Page("p"), Page("p"))),
            page(Placed(app("a"), 4, 0)),
            page(Placed(app("a"), -1, 0)),
            page(Placed(app("a"), 0, 0, 0, 1)),
            page(Placed(app("a"), 1, 0, Int.MAX_VALUE, 1)),
            page(Placed(app("a"), 0, 0), Placed(app("b"), 0, 0)),
            page(Placed(app("a"), 0, 0), Placed(app("a"), 1, 0)),
            good.copy(dock = listOf(app("a"))),
            good.copy(dock = listOf(PanelItem("x", PanelKind.CLOCK))),
            good.copy(dockWidget = app("x")),
            good.copy(dockWidget = PanelItem("a", PanelKind.CLOCK)),
            good.copy(dockWidgetRows = 0),
            good.copy(dockWidgetRows = 4),
            good.copy(dock = List(6) { app("dock$it") }),
        )
        bad.forEachIndexed { i, layout -> assertEquals("case $i", Parsed.Invalid, fromPayload(SyncDoc(layout = layout, appearance = look).encode())) }
        val text = listOf(
            "", "[]", "null", "{}", """{"format":1}""", """{"format":"1"}""", """{"format":0}""",
            """{"format":1,"layout":{},"appearance":{}}""",
            toPayload(good, look).replace("\"panel\"", "\"hologram\""),
            toPayload(good, look).replace("1.1", "40"),
        )
        text.forEach { assertEquals(it, Parsed.Invalid, fromPayload(it)) }
    }

    @Test fun widgetIdsStayForTheSameWidgetOnly() {
        val incoming = ok(toPayload(sampleLayout(), look)).layout
        assertEquals(7, (keepWidgets(incoming, sampleLayout()).find("w") as WidgetItem).widgetId)
        val other = sampleLayout().copy(pages = listOf(Page("p1", listOf(Placed(WidgetItem("w", "com.other/.W", "Other", widgetId = 9), 0, 0)))))
        assertEquals(null, (keepWidgets(incoming, other).find("w") as WidgetItem).widgetId)
    }

    @Test fun aRenamedActivityOfAHiddenAppIsStillHidden() {
        val old = Action(GestureAction.APP, AppKey("com.a", "com.a.Old"), label = "A")
        val doc = syncDoc(Layout(), Appearance(gestures = Gestures(up = old)), setOf(AppKey("com.a", "com.a.New")))
        assertEquals(Action.NONE, doc.appearance.gestures.up)
    }

    @Test fun aWorkingWidgetKeepsItsProfile() {
        fun layout(user: Long) =
            Layout(pages = listOf(Page("p1", listOf(Placed(WidgetItem("w", "com.clock/.Widget", "Clock", user, 7), 0, 0)))))
        assertEquals(layout(10), keepWidgets(layout(10), layout(10)))
        // Set up on another phone, which has the app in its personal profile.
        assertEquals(layout(10), keepWidgets(layout(0), layout(10)))
        assertEquals(null, (keepWidgets(layout(10), Layout()).find("w") as WidgetItem).widgetId)
    }
}
