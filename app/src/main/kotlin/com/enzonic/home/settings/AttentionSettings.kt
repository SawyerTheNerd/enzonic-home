package com.enzonic.home.settings

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.apps.AppInfo
import com.enzonic.home.apps.PackageKey
import com.enzonic.home.focus.BreakRules
import com.enzonic.home.graph
import com.enzonic.home.notifications.ChosenApp
import com.enzonic.home.notifications.DigestPrefs
import com.enzonic.home.notifications.DigestRules
import com.enzonic.home.ui.Access
import com.enzonic.home.ui.ActionRow
import com.enzonic.home.ui.ChoiceRow
import com.enzonic.home.ui.Edge
import com.enzonic.home.ui.GlyphButton
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.SectionTitle
import com.enzonic.home.ui.SwitchRow
import com.enzonic.home.ui.focus.AppPicker
import com.enzonic.home.ui.focus.clockTime
import com.enzonic.home.ui.rememberNotificationAccess
import com.enzonic.home.ui.rememberPermission
import com.enzonic.home.ui.rememberSpecialAccess
import com.enzonic.home.ui.rememberUsageAccess
import java.time.Instant

@Composable
fun AttentionSettings(host: SettingsActivity) {
    BreakSection(host)
    BatchSection(host)
    HeadphoneSection(host)
}

@Composable
private fun BreakSection(host: SettingsActivity) {
    val breaks = host.graph.breaks
    val prefs by breaks.state.collectAsStateWithLifecycle()
    val notify = rememberPostAccess()
    val usage = rememberUsageAccess()
    // Coming back from Android's settings with access now allowed starts the checks.
    LaunchedEffect(notify.granted, usage.granted) { breaks.start() }

    SectionTitle("Break reminders")
    SwitchRow("Remind me to take a break", prefs.enabled, "A quiet notification after a long stretch in one app") { on ->
        breaks.update { it.copy(enabled = on) }
        if (on && !notify.granted) notify.ask()
    }
    if (!prefs.enabled) return
    ChoiceRow("After", BreakRules.MINUTES, prefs.minutes, { "$it min" }, "Android may deliver it a few minutes late") { minutes ->
        breaks.update { it.copy(minutes = minutes) }
    }
    if (!notify.granted) {
        ActionRow("Allow notifications", icon = Glyphs.Bell, detail = "Without them Home can't show the reminder", onClick = notify.ask)
    }
    if (!usage.granted) {
        ActionRow(
            "Allow usage access",
            icon = Glyphs.Timer,
            detail = "Home needs it to see how long an app has been open. It stays on this phone.",
            onClick = usage.ask,
        )
    }
}

/** Posting notifications: a prompt from Android 13, a settings page before. */
@Composable
private fun rememberPostAccess(): Access {
    if (Build.VERSION.SDK_INT >= 33) return rememberPermission(Manifest.permission.POST_NOTIFICATIONS)
    val context = LocalContext.current
    val page = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    return rememberSpecialAccess(page) { NotificationManagerCompat.from(context).areNotificationsEnabled() }
}

@Composable
private fun BatchSection(host: SettingsActivity) {
    val digest = host.graph.digest
    val prefs by digest.state.collectAsStateWithLifecycle()
    val waiting by digest.waiting.collectAsStateWithLifecycle()
    val access = rememberNotificationAccess()
    var picking by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(access.granted, prefs) { digest.refresh() }

    SectionTitle("Batches")
    SwitchRow("Hold notifications until set times", prefs.enabled, "For the apps you choose") { on ->
        digest.update { it.copy(enabled = on) }
        if (on && !access.granted) access.ask()
    }
    if (!prefs.enabled) return
    if (!access.granted) {
        ActionRow("Allow notification access", icon = Glyphs.Bell, detail = "Without it Home can't hold anything", onClick = access.ask)
    }
    ActionRow("Apps to hold", icon = Glyphs.Apps, detail = count(shownCount(host, prefs.apps), "No apps chosen yet")) { picking = true }
    Schedule(prefs) { digest.update(it) }
    if (waiting.count > 0) {
        val until = waiting.until?.let { " until ${clockTime(Instant.ofEpochMilli(it))}" }.orEmpty()
        ActionRow("Deliver now", detail = "${waiting.count} held$until", onClick = digest::deliverNow)
    }
    Note(
        "Calls, alarms, reminders, directions, music and important conversations always come through. " +
            "The phone may still make a brief sound before Home holds a notification.",
    )
    if (picking) {
        ChooseApps(host, "Apps to hold", prefs.apps, { picking = false }) { app, on ->
            digest.update { it.copy(apps = if (on) it.apps + app else it.apps - app) }
        }
    }
}

private fun every(hours: Int) = when (hours) {
    0 -> "Set times"
    1 -> "Every hour"
    else -> "Every $hours hours"
}

@Composable
private fun Schedule(prefs: DigestPrefs, update: ((DigestPrefs) -> DigestPrefs) -> Unit) {
    ChoiceRow("Deliver", listOf(0) + DigestRules.HOURS, prefs.everyHours, ::every) { hours ->
        update { it.copy(everyHours = hours) }
    }
    if (prefs.everyHours > 0) return
    // The time being changed, or -1 for a new one.
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    val times = prefs.times.sorted()
    times.forEach { time ->
        val shown = clockTime(time)
        ActionRow(shown, icon = Glyphs.Clock, trailing = {
            // At least one time stays, or nothing would ever come out.
            if (times.size > 1) GlyphButton(Glyphs.Close, "Remove $shown", { update { it.copy(times = it.times - time) } })
        }) { editing = time }
    }
    if (times.size < DigestRules.MAX_TIMES) ActionRow("Add a time", icon = Glyphs.Plus) { editing = -1 }
    editing?.let { old ->
        TimeDialog(if (old < 0) 12 * 60 else old, { editing = null }) { picked ->
            update { it.copy(times = it.times - old + picked) }
            editing = null
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(minutes: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val context = LocalContext.current
    val time = rememberTimePickerState(minutes / 60, minutes % 60, android.text.format.DateFormat.is24HourFormat(context))
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Deliver at") },
        text = { TimeInput(time) },
        confirmButton = { TextButton({ onPick(time.hour * 60 + time.minute) }) { Text("Save") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun HeadphoneSection(host: SettingsActivity) {
    val headphones = host.graph.headphones
    val prefs by headphones.state.collectAsStateWithLifecycle()
    var picking by rememberSaveable { mutableStateOf(false) }

    SectionTitle("Headphones")
    SwitchRow("Offer music apps", prefs.enabled, "While headphones or a Bluetooth speaker are connected") { on ->
        headphones.update { it.copy(enabled = on) }
    }
    if (!prefs.enabled) return
    ActionRow("Apps to offer", icon = Glyphs.Apps, detail = count(shownCount(host, prefs.apps), "Music and podcast apps, picked by Home")) {
        picking = true
    }
    if (picking) {
        ChooseApps(host, "Apps to offer", prefs.apps, { picking = false }) { app, on ->
            headphones.update { it.copy(apps = if (on) it.apps + app else it.apps - app) }
        }
    }
}

/** How many of [apps] to speak of: hidden ones are not even counted. */
@Composable
private fun shownCount(host: SettingsActivity, apps: Set<ChosenApp>): Int {
    val focus by host.graph.focus.config.state.collectAsStateWithLifecycle()
    val hidden = focus.hidden.map { ChosenApp(it.pkg, it.user) }.toSet()
    return apps.count { it !in hidden }
}

private fun count(apps: Int, none: String) = when (apps) {
    0 -> none
    1 -> "1 app"
    else -> "$apps apps"
}

@Composable
internal fun Note(text: String) = Text(
    text,
    Modifier.padding(horizontal = Edge, vertical = 12.dp),
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

/** Ticks apps in a full-screen list, one line per app and profile. Hidden apps are not named. */
@Composable
internal fun ChooseApps(
    host: SettingsActivity,
    title: String,
    chosen: Set<ChosenApp>,
    onDismiss: () -> Unit,
    onChange: (ChosenApp, Boolean) -> Unit,
) {
    val graph = host.graph
    val apps by graph.apps.apps.collectAsStateWithLifecycle()
    val focus by graph.focus.config.state.collectAsStateWithLifecycle()
    val choices = remember(apps, focus.hidden) {
        val hidden = focus.hidden.map { PackageKey(it.pkg, it.user) }.toSet()
        apps.orEmpty().distinctBy { PackageKey(it.key.pkg, it.key.user) }
            .filter { PackageKey(it.key.pkg, it.key.user) !in hidden && it.key.pkg != host.packageName }
    }
    fun chosenApp(app: AppInfo) = ChosenApp(app.key.pkg, app.key.user)
    AppPicker(graph, title, choices, onDismiss, checked = { chosenApp(it) in chosen }) {
        onChange(chosenApp(it), chosenApp(it) !in chosen)
    }
}
