package com.enzonic.home.ui.focus

import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.apps.AppInfo
import com.enzonic.home.focus.Owner
import com.enzonic.home.focus.covers
import com.enzonic.home.focus.limitFor
import com.enzonic.home.graph
import com.enzonic.home.model.AppKey
import com.enzonic.home.settings.MainButton
import com.enzonic.home.settings.SettingsActivity
import com.enzonic.home.ui.Edge
import com.enzonic.home.ui.EmptyNote
import com.enzonic.home.ui.SectionTitle
import com.enzonic.home.ui.rememberUsageAccess

private val LimitChoices = listOf(15, 30, 45, 60, 90, 120, 180)

private fun note(count: Int, what: String) =
    if (count == 1) "1 hidden app also has $what." else "$count hidden apps also have $what."

@Composable
private fun Note(text: String) = Text(
    text,
    Modifier.padding(horizontal = Edge, vertical = 8.dp),
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

/** Said at the top of focus, limits and locks, so nobody takes them for more than they are. */
@Composable
fun ReachNote() = Note("This works for apps opened from Home. Android's Recents screen and notifications can still open them.")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LimitList(host: SettingsActivity) {
    val graph = host.graph
    val repo = graph.focus
    val apps by graph.apps.apps.collectAsStateWithLifecycle()
    val config by repo.config.state.collectAsStateWithLifecycle()
    val exempt by repo.exempt.collectAsStateWithLifecycle()
    val usage by repo.usage.collectAsStateWithLifecycle()
    val access = rememberUsageAccess()
    var picking by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<AppInfo?>(null) }

    SectionTitle("App limits")
    ReachNote()
    if (!access.granted) {
        EmptyNote("Limits need usage access to know how long you use an app.") {
            Button(access.ask) { Text("Allow usage access") }
        }
    }
    val visible = apps.orEmpty().filter { it.key !in config.hidden }
    val limited = visible.filter { config.limitFor(it.key) != null }.distinctBy { it.key.pkg to it.key.user }
    val unseen = config.limits.count { config.hidden.covers(it.app) }
    if (limited.isEmpty() && unseen == 0) Note("No limits yet. Add one to be asked before using an app for longer than you want.")
    limited.forEach { app ->
        val minutes = config.limitFor(app.key)!!.minutes
        val used = usage?.let { repo.usedToday(app.key) }
        AppRow(
            graph, app, Modifier.clickable(role = Role.Button) { editing = app },
            "${duration(minutes * 60_000L)} a day" + (used?.let { ", ${duration(it)} used today" } ?: ""),
        )
        if (used != null) {
            // The words above already say this.
            LinearProgressIndicator(
                { (used / (minutes * 60_000f)).coerceAtMost(1f) },
                Modifier.fillMaxWidth().padding(horizontal = Edge).clearAndSetSemantics {},
            )
        }
    }
    if (unseen > 0) Note(note(unseen, "a limit"))
    MainButton("Add a limit") { picking = true }

    if (picking) {
        // Android reports no use for work apps, so a limit on one would never apply.
        val choosable = visible.filter { !it.isWork && it.key.pkg !in exempt.orEmpty() && config.limitFor(it.key) == null }
        AppPicker(graph, "Limit an app", choosable, { picking = false }) {
            picking = false
            editing = it
        }
    }
    editing?.let { app ->
        val current = config.limitFor(app.key)?.minutes
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Daily limit for ${app.label}") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LimitChoices.forEach { minutes ->
                            FilterChip(current == minutes, {
                                repo.setLimit(app.key, minutes)
                                repo.refresh()
                                editing = null
                            }, { Text(duration(minutes * 60_000L)) })
                        }
                    }
                }
            },
            confirmButton = { TextButton({ editing = null }) { Text("Cancel") } },
            dismissButton = {
                if (current != null) TextButton({ repo.setLimit(app.key, null); editing = null }) { Text("Remove limit") }
            },
        )
    }
}

/** Runs [then] after the owner agrees. A phone without a screen lock has nothing to ask for. */
fun confirmOwner(host: SettingsActivity, title: String, then: () -> Unit) {
    if (!Owner.canConfirm(host)) then() else Owner.confirm(host, title) { ok -> if (ok) then() }
}

@Composable
fun LockedList(host: SettingsActivity) {
    val graph = host.graph
    val repo = graph.focus
    val apps by graph.apps.apps.collectAsStateWithLifecycle()
    val config by repo.config.state.collectAsStateWithLifecycle()
    var picking by remember { mutableStateOf(false) }
    val canLock = Owner.canConfirm(host)
    val visible = apps.orEmpty().filter { it.key !in config.hidden }

    SectionTitle("Locked apps")
    ReachNote()
    if (!canLock) Note("Set a screen lock on this phone to lock apps.")
    val locked = visible.filter { config.locked.covers(it.key) }
    val unseen = config.locked.count { config.hidden.covers(it) }
    if (locked.isEmpty() && unseen == 0) Note("No locked apps. A locked app asks for your fingerprint, face or PIN before it opens.")
    locked.forEach { app ->
        AppRow(graph, app) {
            val name = Modifier.semantics { contentDescription = "Unlock ${app.label}" }
            TextButton({ confirmOwner(host, "Unlock ${app.label}") { repo.setLocked(app.key, false) } }, name) { Text("Unlock") }
        }
    }
    if (unseen > 0) Note(if (unseen == 1) "1 hidden app is also locked." else "$unseen hidden apps are also locked.")
    MainButton("Lock an app", enabled = canLock) { picking = true }

    if (picking) {
        AppPicker(graph, "Lock an app", visible.filter { !config.locked.covers(it.key) }, { picking = false }) {
            repo.setLocked(it.key, true)
            picking = false
        }
    }
}

/** Only shown once the owner has agreed, since it names the hidden apps. */
@Composable
fun HiddenList(host: SettingsActivity) {
    val graph = host.graph
    val repo = graph.focus
    val apps by graph.apps.apps.collectAsStateWithLifecycle()
    val hidden by repo.hidden.collectAsStateWithLifecycle()
    var picking by remember { mutableStateOf(false) }
    val installed = apps.orEmpty().associateBy { it.key }

    // Settings stay open in the background, and their picture in the list of recent apps must not name these.
    DisposableEffect(host) {
        fun picture(on: Boolean) = when {
            Build.VERSION.SDK_INT >= 33 -> host.setRecentsScreenshotEnabled(on)
            on -> host.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            else -> host.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        picture(false)
        onDispose { picture(true) }
    }

    SectionTitle("Hidden apps")
    if (hidden.isEmpty()) Note("No hidden apps. A hidden app is left out of home pages, all apps and search. Its widgets stay.")
    hidden.sortedBy { installed[it]?.label ?: it.pkg }.forEach { key: AppKey ->
        val app = installed[key] ?: graph.apps.findSamePackage(key)
        val name = Modifier.semantics { contentDescription = "Unhide ${app?.label ?: key.pkg}" }
        val unhide: @Composable () -> Unit = { TextButton({ repo.setHidden(key, false) }, name) { Text("Unhide") } }
        if (app != null) {
            AppRow(graph, app) { unhide() }
        } else {
            com.enzonic.home.ui.ActionRow(key.pkg, detail = "Not installed", trailing = { unhide() }, onClick = null)
        }
    }
    MainButton("Hide an app") { picking = true }

    if (picking) {
        val choosable = apps.orEmpty().filter { it.key !in hidden }
        AppPicker(graph, "Hide an app", choosable, { picking = false }) {
            repo.setHidden(it.key, true)
            picking = false
        }
    }
}
