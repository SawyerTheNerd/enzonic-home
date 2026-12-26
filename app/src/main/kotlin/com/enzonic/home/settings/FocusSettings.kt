package com.enzonic.home.settings

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.focus.FocusMode
import com.enzonic.home.graph
import com.enzonic.home.model.newId
import com.enzonic.home.ui.ActionRow
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.SectionTitle
import com.enzonic.home.ui.focus.FocusStatus
import com.enzonic.home.ui.focus.HiddenList
import com.enzonic.home.ui.focus.LimitList
import com.enzonic.home.ui.focus.LockedList
import com.enzonic.home.ui.focus.ModeEditor
import com.enzonic.home.ui.focus.ReachNote
import com.enzonic.home.ui.focus.ScreenTimeDetail
import com.enzonic.home.ui.focus.confirmOwner
import com.enzonic.home.ui.focus.modeIcon
import com.enzonic.home.ui.focus.onText
import com.enzonic.home.ui.focus.scheduleText

private const val MAIN = "main"
private const val TIME = "time"
private const val LIMITS = "limits"
private const val LOCKED = "locked"
private const val HIDDEN = "hidden"
private const val MODE = "mode:"

/** Focus modes, limits, locked and hidden apps and screen time, with their own sub-pages. */
@Composable
fun FocusSettings(host: SettingsActivity) {
    val repo = host.graph.focus
    val config by repo.config.state.collectAsStateWithLifecycle()
    val active by repo.active.collectAsStateWithLifecycle()
    var page by rememberSaveable { mutableStateOf(if (repo.openScreenTime) TIME else MAIN) }
    // Deliberately not saved: the hidden list asks again after leaving.
    var shown by remember { mutableStateOf(false) }
    repo.openScreenTime = false
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { shown = false }

    fun back() {
        shown = false
        page = MAIN
    }
    BackHandler(page != MAIN) { back() }

    when {
        page == TIME -> ScreenTimeDetail(host.graph)
        page == LIMITS -> LimitList(host)
        page == LOCKED -> LockedList(host)
        page == HIDDEN && shown -> HiddenList(host)
        page == HIDDEN -> {
            SectionTitle("Hidden apps")
            ActionRow("Show hidden apps", icon = Glyphs.Show, detail = "Asks that it's you first") {
                confirmOwner(host, "Show hidden apps") { shown = true }
            }
        }
        page.startsWith(MODE) -> {
            val mode = config.modes.firstOrNull { it.id == page.removePrefix(MODE) }
            if (mode != null) ModeEditor(host.graph, mode) { back() }
        }
    }
    if (page != MAIN && !(page.startsWith(MODE) && config.modes.none { it.id == page.removePrefix(MODE) })) return

    active?.let { now ->
        FocusStatus("${now.mode.name.ifBlank { "Focus" }} is on", onText(now)) { repo.stopMode() }
    }
    ReachNote()
    ActionRow("Screen time", icon = Glyphs.Clock, detail = "Today and the last 7 days") { page = TIME }

    SectionTitle("Focus modes")
    config.modes.forEach { mode ->
        val on = active?.takeIf { it.mode.id == mode.id }
        ActionRow(
            mode.name.ifBlank { "Unnamed mode" },
            icon = modeIcon(mode.icon),
            detail = on?.let { onText(it) } ?: scheduleText(mode.schedule),
        ) { page = MODE + mode.id }
    }
    ActionRow("Add a focus mode", icon = Glyphs.Plus) {
        val mode = FocusMode(newId(), "New mode")
        repo.saveMode(mode)
        page = MODE + mode.id
    }

    SectionTitle("Apps")
    ActionRow("App limits", icon = Glyphs.Timer, detail = "Minutes a day for each app") { page = LIMITS }
    ActionRow("Locked apps", icon = Glyphs.Lock, detail = "Ask for your fingerprint, face or PIN") { page = LOCKED }
    ActionRow("Hidden apps", icon = Glyphs.Hide, detail = "Left out of Home and search") {
        confirmOwner(host, "Show hidden apps") {
            shown = true
            page = HIDDEN
        }
    }
}
