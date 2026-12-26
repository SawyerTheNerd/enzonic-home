package com.enzonic.home.account

import com.enzonic.home.model.Action
import com.enzonic.home.model.ActionItem
import com.enzonic.home.model.AppItem
import com.enzonic.home.model.AppKey
import com.enzonic.home.model.Appearance
import com.enzonic.home.model.FolderItem
import com.enzonic.home.model.GestureAction
import com.enzonic.home.model.Gestures
import com.enzonic.home.model.Item
import com.enzonic.home.model.Layout
import com.enzonic.home.model.Page
import com.enzonic.home.model.Placed
import com.enzonic.home.model.ShortcutItem
import com.enzonic.home.model.StackItem
import com.enzonic.home.model.WidgetItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

private val secret = AppKey("com.secret", "com.secret.Main")
private val hidden = setOf(secret)
private val open = Action(GestureAction.APP, secret, label = "Secret")
private val clock = WidgetItem("w", "com.secret/.Widget", "Secret", widgetId = 7)
private val mail = WidgetItem("m", "com.mail/.Widget", "Mail", widgetId = 8)
private val bad = ShortcutItem("s", "com.web", "bad\nid", label = "Bad")

private fun doc(vararg items: Placed, appearance: Appearance = Appearance()) =
    SyncDoc(layout = Layout(pages = listOf(Page("p1", items.toList()))), appearance = appearance)

/** What a pull gives when the other phone changed nothing. */
private fun unchanged(raw: SyncDoc) = syncDoc(raw.layout, raw.appearance, hidden)

private fun pull(raw: SyncDoc, theirs: SyncDoc = unchanged(raw)): SyncDoc =
    mergeBack(theirs.copy(layout = keepWidgets(theirs.layout, raw.layout)), raw, hidden)

class MergeBackTest {
    @get:Rule val temp = TemporaryFolder()

    private fun assertStable(raw: SyncDoc) {
        val next = pull(raw)
        assertEquals(raw, next)
        assertEquals(unchanged(raw).hash(), unchanged(next).hash())
    }

    @Test fun hiddenWidgetsGesturesAndSwipesStay() = assertStable(
        doc(
            Placed(clock, 0, 0, 2, 2),
            Placed(app("a").copy(swipe = open), 2, 0),
            Placed(ActionItem("x", Action(GestureAction.SHORTCUT, AppKey("com.web", "com.web.Main"), "bad\nid")), 3, 0),
            appearance = Appearance(gestures = Gestures(up = open)),
        ),
    )

    @Test fun foldersAndStacksAreRebuilt() {
        assertStable(doc(Placed(FolderItem("f", "F", listOf(app("a"), bad)), 0, 0)))
        assertStable(doc(Placed(FolderItem("f", "F", listOf(bad, app("a"), app("b"))), 0, 0)))
        assertStable(doc(Placed(StackItem("t", listOf(clock, mail)), 0, 0, 2, 2)))
        assertStable(doc(Placed(FolderItem("f", "F", listOf(bad)), 0, 0)))
    }

    private fun aboveDock(item: Item?, rows: Int = 2) =
        doc(Placed(app("a"), 0, 0)).let { it.copy(layout = it.layout.copy(dockWidget = item, dockWidgetRows = rows)) }

    @Test fun whatIsAboveTheDockStays() {
        assertStable(aboveDock(clock))
        assertStable(aboveDock(mail))
        assertStable(aboveDock(StackItem("t", listOf(clock, mail))))
        assertStable(aboveDock(StackItem("t", listOf(clock, mail, mail.copy(id = "m2")))))
    }

    @Test fun aHiddenWidgetMakesWayAboveTheDock() {
        val next = pull(aboveDock(clock), aboveDock(mail.copy(id = "theirs"), rows = 1)).layout
        assertEquals("theirs", next.dockWidget?.id)
        assertEquals(1, next.dockWidgetRows)
        assertEquals(clock, next.pages.single().items.single { it.item.id == "w" }.item)
    }

    @Test fun aWidgetFromADockFolderStaysOutOfThePlaceAboveTheDock() {
        val folder = FolderItem("f", "F", listOf(app("b")), wide = listOf(clock))
        fun raw(above: Item?) = aboveDock(above).let { it.copy(layout = it.layout.copy(dock = listOf(folder))) }
        val above = clock.copy(id = "w2")
        for (mine in listOf(raw(null), raw(above))) {
            val theirs = unchanged(mine).let { it.copy(layout = it.layout.copy(dock = emptyList())) }
            val next = pull(mine, theirs).layout
            assertEquals(mine.layout.dockWidget, next.dockWidget)
            assertEquals(1, next.pages.sumOf { p -> p.items.count { it.item.id == "w" } })
        }
    }

    @Test fun aTakenPlaceMovesItToTheNextGap() {
        val raw = doc(Placed(clock, 0, 0, 2, 2))
        val next = pull(raw, doc(Placed(app("a"), 0, 0)))
        val placed = next.layout.pages.single().items.single { it.item.id == "w" }
        assertEquals(clock, placed.item)
        assertNotEquals(0 to 0, placed.x to placed.y)
    }

    @Test fun oneThatLostItsPlaceDoesNotTakeTheNextOnes() {
        val second = clock.copy(id = "w2")
        val raw = doc(Placed(clock, 0, 0, 2, 2), Placed(second, 2, 0, 2, 2))
        val page = pull(raw, doc(Placed(app("a"), 0, 0))).layout.pages.single()
        val kept = page.items.single { it.item.id == "w2" }
        assertEquals(2 to 0, kept.x to kept.y)
        val moved = page.items.single { it.item.id == "w" }
        assertEquals(false, page.items.any { it !== moved && it.overlaps(moved) })
    }

    @Test fun aPageThatIsGoneGivesItsThingsToTheEnd() {
        val raw = SyncDoc(
            layout = Layout(pages = listOf(Page("p1"), Page("p2", listOf(Placed(clock, 0, 0, 2, 2))))),
            appearance = Appearance(),
        )
        val next = pull(raw, doc(Placed(app("a"), 0, 0))).layout
        assertEquals(clock, next.pages.last().items.last().item)
    }

    @Test fun whatTheOtherPhoneChangedOrRemovedStaysSo() {
        val raw = doc(
            Placed(app("a").copy(swipe = open), 0, 0),
            Placed(app("b"), 1, 0),
            appearance = Appearance(gestures = Gestures(up = open)),
        )
        val other = Action(GestureAction.SEARCH)
        val theirs = doc(Placed(app("a").copy(swipe = other), 0, 0), appearance = Appearance(gestures = Gestures(up = other)))
        val next = pull(raw, theirs)
        assertNull(next.layout.find("b"))
        assertEquals(other, (next.layout.find("a") as AppItem).swipe)
        assertEquals(other, next.appearance.gestures.up)
    }

    @Test fun backupCopiesNameNoHiddenApp() {
        val files = temp.root
        val home = File(files, "home").apply { mkdirs() }
        File(home, "focus.json").writeText("""{"hidden":[{"pkg":"com.secret","cls":"com.secret.Main"}]}""")
        File(home, "layout.json").writeText(
            com.enzonic.home.data.HomeJson.encodeToString(Layout.serializer(), doc(Placed(clock, 0, 0, 2, 2)).layout),
        )
        File(home, "app-styles.json").writeText(
            """{"entries":{"com.secret/com.secret.Main#0":{"name":"S"},"com.mail/com.mail.Main#0":{"name":"M"}}}""",
        )
        File(home, "app-groups.json").writeText(
            """{"tabs":[{"id":"t","name":"T","apps":[{"pkg":"com.secret","cls":"com.secret.Main"},{"pkg":"com.mail","cls":"com.mail.Main"}]}]}""",
        )
        writeBackupCopies(files)
        val names = listOf("layout", "app-styles", "app-groups")
        val copies = names.map { File(files, "backup-copy/$it.json") }
        copies.forEach { assertEquals(it.name, false, "com.secret" in it.readText()) }
        copies.drop(1).forEach { assertEquals(it.name, true, "com.mail" in it.readText()) }

        names.forEach { File(home, "$it.json").delete() }
        takeBackupCopies(files)
        names.forEach { assertEquals(it, true, File(home, "$it.json").exists()) }
        assertEquals(false, File(files, "backup-copy").exists())
    }
}
