package com.enzonic.home

import com.enzonic.home.model.Action
import com.enzonic.home.model.ActionItem
import com.enzonic.home.model.AppItem
import com.enzonic.home.model.AppKey
import com.enzonic.home.model.Appearance
import com.enzonic.home.model.FolderItem
import com.enzonic.home.model.GestureAction
import com.enzonic.home.model.Gestures
import com.enzonic.home.model.Layout
import com.enzonic.home.model.ListLook
import com.enzonic.home.model.ShortcutItem
import org.junit.Assert.assertEquals
import org.junit.Test

class PinsTest {
    private val app = AppKey("p.a", "c", 0)

    private fun shortcut(id: String) = Action(GestureAction.SHORTCUT, app = app, shortcut = id)

    @Test
    fun iconsSwipesAndGesturesAllHoldPins() {
        val layout = Layout(
            dock = listOf(
                ShortcutItem("s", "p.a", "icon", label = "S"),
                ActionItem("x", shortcut("action")),
                AppItem("a", app, swipe = shortcut("app")),
                FolderItem("f", items = listOf(ShortcutItem("i", "p.a", "inside", label = "I")), swipe = shortcut("folder")),
            ),
        )
        val appearance = Appearance(gestures = Gestures(up = shortcut("up")), list = ListLook(corner = shortcut("corner")))
        assertEquals(
            mapOf(("p.a" to 0L) to setOf("icon", "action", "app", "inside", "folder", "up", "corner")),
            pinsOf(layout, appearance),
        )
    }

    @Test
    fun mergingKeepsEveryIdOfAnOwner() {
        val owner = "p.a" to 0L
        assertEquals(mapOf(owner to setOf("a", "b")), mergePins(mapOf(owner to setOf("a")), mapOf(owner to setOf("b"))))
    }
}
