package com.enzonic.home.ui

import android.content.pm.ShortcutInfo
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.Graph
import com.enzonic.home.apps.AppInfo
import com.enzonic.home.model.Action
import com.enzonic.home.model.AppKey
import com.enzonic.home.model.GestureAction
import com.enzonic.home.ui.focus.AppPicker
import com.enzonic.home.ui.home.mayName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

val GestureAction.glyph: ImageVector
    get() = when (this) {
        GestureAction.NONE -> Glyphs.Close
        GestureAction.DRAWER -> Glyphs.Apps
        GestureAction.SEARCH -> Glyphs.Search
        GestureAction.NOTIFICATIONS -> Glyphs.Bell
        GestureAction.FOCUS -> Glyphs.Timer
        GestureAction.MAIN_PAGE -> Glyphs.Home
        GestureAction.FEED -> Glyphs.News
        GestureAction.PAGES -> Glyphs.Pages
        GestureAction.DOCK -> Glyphs.Dock
        GestureAction.NIGHT -> Glyphs.Moon
        GestureAction.SETTINGS, GestureAction.PHONE_SETTINGS -> Glyphs.Settings
        GestureAction.APP -> Glyphs.Apps
        GestureAction.SHORTCUT -> Glyphs.Flag
        GestureAction.SYSTEM_SHADE -> Glyphs.Down
        GestureAction.QUICK_SETTINGS -> Glyphs.Widgets
        GestureAction.LOCK -> Glyphs.Lock
        GestureAction.RECENTS -> Glyphs.Recents
        GestureAction.ASSISTANT -> Glyphs.Assistant
        GestureAction.TORCH -> Glyphs.Torch
        GestureAction.WALLPAPER -> Glyphs.Wallpaper
    }

/** A settings line that shows an action and lets the user pick another. */
@Composable
fun ActionChoice(graph: Graph, title: String, action: Action, onPick: (Action) -> Unit) {
    var picking by rememberSaveable { mutableStateOf(false) }
    ActionRow(title, icon = action.kind.glyph, detail = action.title) { picking = true }
    if (picking) ActionPicker(graph, title, onDismiss = { picking = false }) {
        picking = false
        onPick(it)
    }
}

/** Picks what a gesture, icon or button does, an app and an app's shortcut included. */
@Composable
fun ActionPicker(graph: Graph, title: String, allowNone: Boolean = true, onDismiss: () -> Unit, onPick: (Action) -> Unit) {
    var kind by rememberSaveable { mutableStateOf<GestureAction?>(null) }
    var app by rememberSaveable { mutableStateOf<String?>(null) }
    val all by graph.apps.apps.collectAsStateWithLifecycle()
    val config by graph.focus.config.state.collectAsStateWithLifecycle()
    val apps = remember(all, config) { all.orEmpty().filter { it.key !in config.hidden } }
    val chosen = apps.firstOrNull { it.key.toString() == app }
    val canList = remember { graph.apps.canUseShortcuts() }
    when {
        kind == GestureAction.APP -> AppPicker(graph, "Open which app?", apps, { kind = null }) {
            onPick(Action(GestureAction.APP, it.key, label = it.label))
        }
        // Android shows other apps' shortcuts to the default home app only, so say that and don't show an empty list.
        kind == GestureAction.SHORTCUT && !canList -> Sheet("App shortcuts", { kind = null }) {
            item { EmptyNote("Make Home your default home app to choose a shortcut.") }
        }
        kind == GestureAction.SHORTCUT && chosen == null -> {
            // Asking for each app's shortcuts takes a moment, so the list fills in once it is known.
            val able by produceState<List<AppInfo>?>(null, apps) {
                if (all == null) return@produceState
                value = withContext(Dispatchers.IO) {
                    val owners = graph.apps.allShortcuts().map { it.`package` to graph.apps.serial(it.userHandle) }.toSet()
                    apps.filter { (it.key.pkg to it.key.user) in owners }
                }
            }
            val found = able
            if (found.isNullOrEmpty()) {
                Sheet("App shortcuts", { kind = null }) {
                    item { EmptyNote(if (found == null) "Looking for shortcuts" else "None of your apps offers a shortcut.") }
                }
            } else {
                AppPicker(graph, "A shortcut of which app?", found, { kind = null }) { app = it.key.toString() }
            }
        }
        chosen != null -> ShortcutPicker(graph, chosen, { app = null }) {
            val name = (it.shortLabel ?: it.longLabel ?: chosen.label).toString()
            onPick(Action(GestureAction.SHORTCUT, AppKey(it.`package`, chosen.key.cls, chosen.key.user), it.id, name))
        }
        else -> Sheet(title, onDismiss) {
            items(GestureAction.entries.filter { allowNone || it != GestureAction.NONE }) { choice ->
                ActionRow(choice.title, icon = choice.glyph) {
                    if (choice == GestureAction.APP || choice == GestureAction.SHORTCUT) kind = choice else onPick(Action(choice))
                }
            }
        }
    }
}

@Composable
private fun ShortcutPicker(graph: Graph, app: AppInfo, onDismiss: () -> Unit, onPick: (ShortcutInfo) -> Unit) {
    val shortcuts by produceState<List<ShortcutInfo>?>(null, app.key) {
        value = withContext(Dispatchers.IO) { graph.apps.shortcuts(app.key) }
    }
    val config by graph.focus.config.state.collectAsStateWithLifecycle()
    Sheet(app.label, onDismiss) {
        val found = shortcuts?.filter { mayName(it.isDeclaredInManifest, config.locked, app.key.pkg, app.key.user) }
        if (found.isNullOrEmpty()) {
            item { EmptyNote(if (found == null) "Looking for shortcuts" else "This app has no shortcuts.") }
        }
        items(found.orEmpty(), key = { it.id }) { ActionRow((it.longLabel ?: it.shortLabel ?: it.id).toString(), icon = Glyphs.Flag) { onPick(it) } }
    }
}

@Composable
private fun Sheet(title: String, onDismiss: () -> Unit, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        FullPage {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                PageHeader(title, onDismiss)
                LazyColumn(Modifier.weight(1f), content = content)
            }
        }
    }
}
