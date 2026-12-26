package com.enzonic.home.settings

import com.enzonic.home.account.sampleLayout
import com.enzonic.home.apps.pictureIn
import com.enzonic.home.feed.FeedConfig
import com.enzonic.home.feed.FeedLists
import com.enzonic.home.feed.NewsSource
import com.enzonic.home.feed.Note
import com.enzonic.home.feed.Task
import com.enzonic.home.focus.BreakPrefs
import com.enzonic.home.focus.FocusConfig
import com.enzonic.home.focus.ManualOn
import com.enzonic.home.model.Action
import com.enzonic.home.model.AppKey
import com.enzonic.home.model.Appearance
import com.enzonic.home.model.GestureAction
import com.enzonic.home.model.Gestures
import com.enzonic.home.model.Layout
import com.enzonic.home.model.ListLook
import com.enzonic.home.model.MyThemes
import com.enzonic.home.model.PanelItem
import com.enzonic.home.model.PanelKind
import com.enzonic.home.model.SavedTheme
import com.enzonic.home.model.StyleId
import com.enzonic.home.model.WidgetItem
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Base64

class BackupFileTest {
    private val full = Contents(
        created = "2026-12-24",
        layout = sampleLayout(),
        appearance = Appearance(style = StyleId.MINIMAL),
        feed = FeedConfig(sources = listOf(NewsSource("https://example.com/feed.xml", "Example"))),
        focus = FocusConfig(hidden = setOf(AppKey("com.secret", "com.secret.Main")), on = ManualOn("work")),
        appStyles = JsonObject(mapOf("names" to JsonPrimitive("x"))),
        groups = JsonObject(emptyMap()),
        reminders = Reminders(breaks = BreakPrefs(enabled = true, minutes = 45)),
        pictures = mapOf("one.png" to byteArrayOf(1, 2, 3)),
        themes = MyThemes(listOf(SavedTheme("t1", "Mine", lookOnly(Appearance(style = StyleId.LIST, iconScale = 1.5f))))),
        font = byteArrayOf(0, 1, 0, 0, 7, 7),
        lists = FeedLists(listOf(Task("a", "Milk", due = 20_000)), listOf(Note("n", "Door code\nsecond line"))),
    )

    private fun ok(text: String) = (readBackup(text) { true } as ReadResult.Ok).contents

    private fun file(body: String) = """{"format":1,"app":"enzonic-home",$body}"""

    @Test fun everyPartComesBack() {
        val back = ok(encodeBackup(full))
        assertEquals(Part.entries, back.parts)
        assertEquals("2026-12-24", back.created)
        assertEquals(StyleId.MINIMAL, back.appearance?.style)
        assertEquals(full.feed, back.feed)
        assertEquals(full.reminders, back.reminders)
        assertArrayEquals(byteArrayOf(1, 2, 3), back.pictures.getValue("one.png"))
        assertTrue(back.damaged.isEmpty())
    }

    @Test fun widgetIdsAndRunningModesStayOnThePhone() {
        val back = ok(encodeBackup(full))
        assertTrue(back.layout!!.allItems().filterIsInstance<WidgetItem>().all { it.widgetId == null })
        assertNull(back.focus!!.on)
        assertEquals(full.focus!!.hidden, back.focus!!.hidden)
    }

    @Test fun otherFilesAndNewerOnesAreRefused() {
        assertEquals(ReadResult.Invalid, readBackup("hello") { true })
        assertEquals(ReadResult.Invalid, readBackup("""{"format":1}""") { true })
        assertEquals(ReadResult.Invalid, readBackup("""{"format":"1","app":"enzonic-home"}""") { true })
        assertEquals(ReadResult.Newer, readBackup("""{"format":3,"app":"enzonic-home"}""") { true })
    }

    /** Older versions read the first format, and would lose the widget. */
    @Test fun onlyAWidgetAboveTheDockNeedsTheNewFormat() {
        val widget = PanelItem(kind = PanelKind.CLOCK)
        fun written(layout: Layout) = Regex(""""format":\s*(\d+)""").find(encodeBackup(full.copy(layout = layout)))!!.groupValues[1]
        assertEquals("1", written(sampleLayout().copy(dockWidget = null)))
        assertEquals("2", written(sampleLayout().copy(dockWidget = widget)))
        assertEquals(widget, ok(encodeBackup(full.copy(layout = sampleLayout().copy(dockWidget = widget)))).layout!!.dockWidget)
    }

    @Test fun aBadPartIsNamedAndTheRestKept() {
        val back = ok(
            file(
                """"layout":{},"appearance":{"iconScale":9},"feed":{"sources":[{"url":"http://","title":"x"}]},
                   "focus":{"limits":[{"app":{"pkg":"a","cls":"b"},"minutes":-4}]},"groups":{},"reminders":{"breaks":{"minutes":0}}""",
            ),
        )
        assertEquals(setOf(Part.LAYOUT, Part.LOOK, Part.FEED, Part.PRIVACY, Part.REMINDERS), back.damaged)
        assertEquals(listOf(Part.GROUPS), back.parts)
    }

    @Test fun picturesCannotLeaveTheirFolder() {
        val back = ok(file(""""pictures":{"../x":"AQID","a/b":"AQID","..":"AQID","fine":"AQID","broken":"***"}"""))
        assertEquals(setOf("fine"), back.pictures.keys)
        assertFalse(isPlainName("a\\b"))
    }

    @Test fun iconsCannotNameAPictureOutsideTheirFolder() {
        val entries = """{"a":{"picture":"../../x"},"b":{"picture":"fine"},"c":{"name":"C","picture":null}}"""
        val styles = ok(file(""""${Part.APPS.key}":{"entries":$entries}""")).appStyles!!
        assertEquals(setOf("b", "c"), ((styles as JsonObject)["entries"] as JsonObject).keys)
        assertEquals(File("p", "refused"), pictureIn(File("p"), "../x"))
    }

    @Test fun thingsThatAreNotPicturesAreLeftOut() {
        val result = readBackup(file(""""pictures":{"a":"AQID"}""")) { false }
        assertTrue((result as ReadResult.Ok).contents.pictures.isEmpty())
    }

    @Test fun gesturesDoNotOpenHiddenApps() {
        val key = AppKey("com.d", "com.d.Main")
        val open = Action(GestureAction.APP, app = key)
        val look = Appearance(gestures = Gestures(doubleTap = open))
        assertEquals(Action.NONE, restorable(look, FocusConfig(hidden = setOf(key))).gestures.doubleTap)
        assertEquals(open, restorable(look, FocusConfig()).gestures.doubleTap)
        val renamed = FocusConfig(hidden = setOf(AppKey("com.d", "com.d.New")))
        assertEquals(Action.NONE, restorable(look, renamed).gestures.doubleTap)
    }

    private val goodFont = base64(byteArrayOf(0, 1, 0, 0, 7))

    private fun base64(bytes: ByteArray) = Base64.getEncoder().encodeToString(bytes)

    private fun theme(id: String = "a", name: String = "A", look: String = "{}") = """{"id":"$id","name":"$name","look":$look}"""

    private fun damagedBy(part: Part, body: String) {
        val back = ok(file(""""${part.key}":$body"""))
        assertEquals(body.take(80), setOf(part), back.damaged)
        assertTrue(body.take(80), back.parts.isEmpty())
    }

    @Test fun themesFontTasksAndNotesComeBack() {
        val back = ok(encodeBackup(full))
        assertEquals(full.themes, back.themes)
        assertArrayEquals(full.font, back.font)
        assertEquals(full.lists, back.lists)
        assertFalse(back.badFont)
    }

    @Test fun aSavedThemeInTheFileNamesNoApp() {
        val open = Action(GestureAction.APP, app = AppKey("com.secret", "com.secret.Main"))
        val look = Appearance(gestures = Gestures(doubleTap = open))
        val text = encodeBackup(Contents(themes = MyThemes(listOf(SavedTheme("t", "T", look)))))
        assertFalse("com.secret" in text)
        val byHand = """[${theme(look = """{"gestures":{"doubleTap":{"kind":"APP","app":{"pkg":"com.secret","cls":"c"}}}}""")}]"""
        val back = ok(file(""""mine":{"themes":$byHand}"""))
        assertEquals(Gestures(), back.themes!!.themes.single().look.gestures)
    }

    @Test fun aFileFromTheFirstVersionStillRestores() {
        val written = ok(encodeBackup(full.copy(themes = null, font = null, lists = null)))
        assertEquals(Part.entries - Part.MINE - Part.LISTS, written.parts)
        assertTrue(written.damaged.isEmpty())
        // That version's look had neither the star nor the suggestions.
        val back = ok(file(""""created":"2026-12-01","appearance":{"style":"LIST","list":{"wave":false}},"groups":{},"pictures":{}"""))
        assertEquals(listOf(Part.LOOK, Part.GROUPS), back.parts)
        assertEquals(ListLook(wave = false), back.appearance?.list)
        assertNull(back.themes)
        assertNull(back.font)
        assertNull(back.lists)
        assertTrue(back.damaged.isEmpty())
    }

    @Test fun damagedThemesAreNamed() {
        damagedBy(Part.MINE, "{}")
        damagedBy(Part.MINE, """{"themes":[]}""")
        damagedBy(Part.MINE, """{"themes":[${theme()},${theme()}]}""")
        damagedBy(Part.MINE, """{"themes":[${(0..MAX_MY_THEMES).joinToString(",") { theme("$it") }}]}""")
        damagedBy(Part.MINE, """{"themes":[${theme(name = "x".repeat(MAX_THEME_NAME + 1))}]}""")
        damagedBy(Part.MINE, """{"themes":[${theme(name = " ")}]}""")
        damagedBy(Part.MINE, """{"themes":[${theme(look = """{"iconScale":9}""")}]}""")
    }

    @Test fun damagedTasksAndNotesAreNamed() {
        damagedBy(Part.LISTS, "{}")
        damagedBy(Part.LISTS, """{"tasks":[]}""")
        damagedBy(Part.LISTS, """{"tasks":[{"id":"a","text":"x"},{"id":"a","text":"y"}],"notes":[]}""")
        damagedBy(Part.LISTS, """{"tasks":[{"id":"a","text":"x","due":999999999}],"notes":[]}""")
        damagedBy(Part.LISTS, """{"tasks":[],"notes":[{"id":"","text":"x"}]}""")
    }

    @Test fun aBadFontDoesNotTakeTheThemesWithIt() {
        val back = ok(file(""""mine":{"themes":[${theme()}],"font":"${base64("GIF89a".toByteArray())}"}"""))
        assertEquals(1, back.themes!!.themes.size)
        assertNull(back.font)
        assertTrue(back.badFont)
        assertTrue(back.damaged.isEmpty())
    }

    @Test fun aBadFontAloneIsDamaged() {
        damagedBy(Part.MINE, """{"font":"${base64("GIF89a".toByteArray())}"}""")
        damagedBy(Part.MINE, """{"font":"***"}""")
        damagedBy(Part.MINE, """{"font":"${base64(ByteArray(MAX_BACKUP_FONT_BYTES + 1).also { it[1] = 1 })}"}""")
        // Starts like a font, but the phone cannot draw with it.
        val result = readBackup(file(""""mine":{"font":"$goodFont"}"""), isFont = { false }) { true }
        assertEquals(setOf(Part.MINE), (result as ReadResult.Ok).contents.damaged)
        assertEquals(listOf(Part.MINE), ok(file(""""mine":{"font":"$goodFont"}""")).parts)
    }

    @Test fun oneFeedUnderTwoAddressesComesBackOnce() {
        val sources = """{"url":"http://example.com/f","title":"a"},{"url":"https://example.com/f","title":"b"}"""
        assertEquals(1, ok(file(""""feed":{"sources":[$sources]}""")).feed!!.sources.size)
    }

    @Test fun hiddenAppsDoNotComeBackToTheHomePages() {
        val hidden = FocusConfig(hidden = setOf(AppKey("com.d", "com.d.Main")))
        assertTrue(restorable(sampleLayout(), hidden).dock.isEmpty())
    }
}
