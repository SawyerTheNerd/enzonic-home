package com.enzonic.home.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.model.Action
import com.enzonic.home.model.GestureAction
import com.enzonic.home.model.PanelKind
import com.enzonic.home.model.StyleId
import com.enzonic.home.ui.ActionRow
import com.enzonic.home.ui.BottomPanel
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.home.list.FavouritesPicker

/** What a long press on an empty spot offers. */
@Composable
fun HomeMenu(state: HomeState) {
    fun then(act: () -> Unit) = {
        state.overlay = null
        act()
    }
    val appearance by state.graph.appearance.state.collectAsStateWithLifecycle()
    val locked = appearance.pages.locked
    // The list style is one list: it has no pages, and one place for widgets, above the favourites.
    val list = appearance.style == StyleId.LIST
    var picking by remember { mutableStateOf(false) }
    if (picking) {
        // The menu stays for a moment while it fades out, and the picker is a window that would not fade with it.
        if (state.overlay == Overlay.HomeMenu) FavouritesPicker(state.graph, { state.overlay = null }, state)
        return
    }
    BottomPanel({ state.overlay = null }) {
        if (list) {
            ActionRow("Favourite apps", icon = Glyphs.Tasks, detail = "Choose them and change their order", onClick = {
                // The message is behind the menu until that closes.
                if (state.refuseWhenLocked()) state.overlay = null else picking = true
            })
        }
        ActionRow("Add widgets", icon = Glyphs.Widgets, onClick = state::openWidgetPicker)
        ActionRow("Add an action", icon = Glyphs.Plus, detail = "An icon that does one thing", onClick = then {
            state.dialog = HomeDialog.AddAction
        })
        ActionRow("Add an app shortcut", icon = Glyphs.Link, detail = "A chat, a route, a playlist", onClick = then {
            state.dialog = HomeDialog.AddShortcut
        })
        if (!list) ActionRow("Pages", icon = Glyphs.Pages, onClick = { state.overlay = Overlay.Pages })
        ActionRow("All apps", icon = Glyphs.Apps, onClick = then { state.openDrawer() })
        ActionRow("Wallpaper", icon = Glyphs.Wallpaper, onClick = then { state.perform(wallpaper) })
        ActionRow(
            if (locked) "Unlock layout" else "Lock layout",
            icon = if (locked) Glyphs.Unlock else Glyphs.Lock,
            detail = if (locked) "Let things be moved again" else "Stop things moving by accident",
            onClick = then {
                state.graph.appearance.update { it.copy(pages = it.pages.copy(locked = !locked)) }
                state.show(Snack(if (locked) "Layout unlocked" else "Layout locked"))
            },
        )
        ActionRow("Style and icons", icon = Glyphs.Palette, onClick = then { state.openSettings("look") })
        ActionRow("Notifications", icon = Glyphs.Bell, onClick = { state.overlay = Overlay.Notifications })
        ActionRow("Focus modes", icon = Glyphs.Moon, onClick = { state.overlay = Overlay.Focus })
        ActionRow("Home settings", icon = Glyphs.Settings, onClick = then { state.openSettings() })
    }
}

private val wallpaper = Action(GestureAction.WALLPAPER)

fun PanelKind.glyph(): ImageVector = when (this) {
    PanelKind.CLOCK -> Glyphs.Clock
    PanelKind.WEATHER -> Glyphs.Sun
    PanelKind.AGENDA -> Glyphs.Calendar
    PanelKind.TASKS -> Glyphs.Tasks
    PanelKind.NOTES -> Glyphs.Note
    PanelKind.MEDIA -> Glyphs.Play
    PanelKind.SCREEN_TIME -> Glyphs.Timer
    PanelKind.BATTERY -> Glyphs.Battery
    PanelKind.SEARCH -> Glyphs.Search
}
