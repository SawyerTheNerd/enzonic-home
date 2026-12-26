package com.enzonic.home.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.apps.PackageKey
import com.enzonic.home.graph
import com.enzonic.home.notifications.ChosenApp
import com.enzonic.home.ui.ActionRow
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.rememberNotificationAccess

@Composable
fun NotificationSettings(host: SettingsActivity) {
    val graph = host.graph
    val access = rememberNotificationAccess()
    val all by graph.notifications.ignored.collectAsStateWithLifecycle()
    val focus by graph.focus.config.state.collectAsStateWithLifecycle()
    // Hidden apps are not even counted here.
    val ignored = all - focus.hidden.map { PackageKey(it.pkg, it.user) }.toSet()
    var picking by rememberSaveable { mutableStateOf(false) }

    ActionRow(
        "Notification access",
        icon = Glyphs.Bell,
        detail = if (access.granted) "On" else "Off. Turn it on for badges, the notification list and music controls.",
        onClick = access.ask,
    )
    ActionRow("Notification marks", icon = Glyphs.Apps, detail = "Dots and counts on app icons") { host.open(SettingsPage.BADGES) }
    ActionRow("Breaks and batches", icon = Glyphs.Clock, detail = "Hold notifications until set times") {
        host.open(SettingsPage.ATTENTION)
    }
    ActionRow(
        "Ignored apps",
        icon = Glyphs.Close,
        detail = if (ignored.isEmpty()) "None. Ignored apps get no badge and are left out of Home's list."
        else "${ignored.size} ignored. They get no badge and are left out of Home's list.",
    ) { picking = true }
    Note("Home keeps what notifications say in memory only. It never saves it or sends it off this phone.")

    if (picking) {
        val chosen = ignored.map { ChosenApp(it.pkg, it.user) }.toSet()
        ChooseApps(host, "Ignored apps", chosen, { picking = false }) { app, on ->
            graph.notifications.setIgnored(PackageKey(app.pkg, app.user), on)
        }
    }
}
