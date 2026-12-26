package com.enzonic.home.ui.focus

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.Graph
import com.enzonic.home.focus.FocusMode
import com.enzonic.home.focus.Schedule
import com.enzonic.home.focus.covers
import com.enzonic.home.ui.ActionRow
import com.enzonic.home.ui.Edge
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.SectionTitle
import com.enzonic.home.ui.SwitchRow
import java.time.format.TextStyle

private val IconNames = mapOf(
    "focus" to "Timer", "work" to "Briefcase", "sleep" to "Moon", "personal" to "Person", "home" to "House", "goal" to "Flag",
)

/** Name, icon, allowed apps and schedule of one mode. Changes are saved as they are made. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ModeEditor(graph: Graph, mode: FocusMode, onDeleted: () -> Unit) {
    val repo = graph.focus
    val apps by graph.apps.apps.collectAsStateWithLifecycle()
    val hidden by repo.hidden.collectAsStateWithLifecycle()
    val exempt by repo.exempt.collectAsStateWithLifecycle()
    var name by remember(mode.id) { mutableStateOf(mode.name) }
    var picking by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val choosable = apps.orEmpty().filter { it.key !in hidden && it.key.pkg !in exempt.orEmpty() }
    val allowed = choosable.filter { mode.allowed.covers(it.key) }

    val active by repo.active.collectAsStateWithLifecycle()
    val running = active?.takeIf { it.mode.id == mode.id }
    FocusStatus(
        name.ifBlank { "Unnamed mode" },
        running?.let { onText(it) } ?: scheduleText(mode.schedule),
        running?.let { { repo.stopMode() } },
    )
    if (running == null) {
        Button({ repo.startMode(mode.id, null) }, Modifier.padding(horizontal = Edge, vertical = 4.dp)) { Text("Turn on now") }
    }
    ReachNote()
    OutlinedTextField(
        name,
        {
            name = it.take(40)
            repo.saveMode(mode.copy(name = name))
        },
        Modifier.fillMaxWidth().padding(horizontal = Edge),
        label = { Text("Name") },
        singleLine = true,
    )
    SectionTitle("Icon")
    FlowRow(Modifier.padding(horizontal = Edge), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ModeIcons.forEach { (id, icon) ->
            FilledIconToggleButton(mode.icon == id, { repo.saveMode(mode.copy(icon = id)) }) {
                Icon(icon, "Icon: ${IconNames[id]}", Modifier.size(22.dp))
            }
        }
    }

    SectionTitle("Allowed apps")
    ActionRow(
        "Choose allowed apps",
        icon = Glyphs.Apps,
        detail = if (allowed.isEmpty()) {
            "None yet. While this mode is on, only Phone and Settings open."
        } else {
            allowed.joinToString { it.label }
        },
    ) { picking = true }
    Text(
        "Phone and Settings are always allowed.",
        Modifier.padding(horizontal = Edge),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    SectionTitle("Schedule")
    val schedule = mode.schedule ?: Schedule(enabled = false)
    fun save(changed: Schedule) = repo.saveMode(mode.copy(schedule = changed))
    SwitchRow("Turn on by schedule", schedule.enabled) { save(schedule.copy(enabled = it)) }
    if (schedule.enabled) {
        FlowRow(Modifier.padding(horizontal = Edge), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (1..7).forEach { day ->
                val on = day in schedule.days
                val spoken = dayName(day, TextStyle.FULL)
                FilterChip(
                    on,
                    { save(schedule.copy(days = if (on) schedule.days - day else schedule.days + day)) },
                    { Text(dayName(day)) },
                    Modifier.semantics { contentDescription = spoken },
                    shape = MaterialTheme.shapes.small,
                )
            }
        }
        if (schedule.days.isEmpty()) Text("Pick at least one day.", Modifier.padding(horizontal = Edge))
        TimeRow("Starts", schedule.start) { save(schedule.copy(start = it)) }
        TimeRow("Ends", schedule.end, if (schedule.end <= schedule.start) "The next day" else null) { save(schedule.copy(end = it)) }
    }

    ActionRow("Delete this mode", icon = Glyphs.Trash, tint = MaterialTheme.colorScheme.error) { deleting = true }

    if (picking) {
        AppPicker(graph, "Allowed apps", choosable, { picking = false }, checked = { mode.allowed.covers(it.key) }) { app ->
            val next = if (mode.allowed.covers(app.key)) {
                mode.allowed.filterNot { it.pkg == app.key.pkg && it.user == app.key.user }.toSet()
            } else {
                mode.allowed + app.key
            }
            repo.saveMode(mode.copy(allowed = next))
        }
    }
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text("Delete ${name.ifBlank { "this mode" }}?") },
            text = { Text("Its allowed apps and schedule are removed.") },
            confirmButton = {
                TextButton({
                    deleting = false
                    onDeleted()
                    repo.deleteMode(mode.id)
                }) { Text("Delete") }
            },
            dismissButton = { TextButton({ deleting = false }) { Text("Keep") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeRow(title: String, minutes: Int, note: String? = null, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val context = LocalContext.current
    ActionRow(title, icon = Glyphs.Clock, detail = note, trailing = { Text(clockTime(minutes)) }) { open = true }
    if (!open) return
    val time = rememberTimePickerState(minutes / 60, minutes % 60, android.text.format.DateFormat.is24HourFormat(context))
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(title) },
        text = { TimeInput(time) },
        confirmButton = {
            TextButton({
                onPick(time.hour * 60 + time.minute)
                open = false
            }) { Text("Save") }
        },
        dismissButton = { TextButton({ open = false }) { Text("Cancel") } },
    )
}
