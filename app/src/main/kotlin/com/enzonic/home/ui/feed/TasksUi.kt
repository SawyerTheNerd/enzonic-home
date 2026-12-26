package com.enzonic.home.ui.feed

import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.feed.Task
import com.enzonic.home.feed.dayFromPicker
import com.enzonic.home.feed.dayToPicker
import com.enzonic.home.feed.orderTasks
import com.enzonic.home.feed.overdue
import com.enzonic.home.model.newId
import com.enzonic.home.ui.EmptyNote
import com.enzonic.home.ui.GlyphButton
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.PageHeader
import com.enzonic.home.ui.home.HomeState
import com.enzonic.home.ui.home.Snack
import java.time.LocalDate

/** The top tasks, with adding and the whole list one tap away. */
@Composable
internal fun Tasks(state: HomeState, full: Boolean, modifier: Modifier = Modifier) {
    val lists by state.graph.feed.lists.state.collectAsStateWithLifecycle()
    var showAll by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    val today = today(rememberNow())
    val open = orderTasks(lists.tasks).filter { !it.done }
    val count = if (open.isEmpty()) "Nothing to do" else "${open.size} open"
    val header: @Composable () -> Unit = {
        GroupHeader(
            "Tasks",
            note = count.takeIf { open.isEmpty() || open.size > 5 },
            openLabel = "Show all tasks",
            onOpen = { showAll = true },
        ) { GlyphButton(Glyphs.Plus, "Add task", { adding = true }) }
    }
    val row: @Composable (Task) -> Unit = { task ->
        // The checkbox draws inside its own touch area. The feed pulls it back to the left line; a panel would clip it.
        TaskRow(state, task, today, onOpen = { showAll = true }, modifier = if (full) Modifier.offset(x = (-14).dp) else Modifier)
    }

    if (full) {
        Column(modifier.fillMaxWidth()) {
            header()
            open.take(5).forEach { row(it) }
        }
    } else {
        BoxWithConstraints(modifier.fillMaxSize()) {
            if (isSmall(maxWidth, maxHeight)) {
                val next = open.firstOrNull()?.text.takeIf { maxWidth >= 120.dp }
                Glance("Tasks", next ?: count, "Show all tasks") { showAll = true }
            } else {
                Fit {
                    header()
                    open.take(20).forEach { row(it) }
                }
            }
        }
    }
    if (showAll) TaskList(state) { showAll = false }
    if (adding) TaskEditor(state, null) { adding = false }
}

@Composable
private fun TaskRow(
    state: HomeState,
    task: Task,
    today: LocalDate,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    onDelete: (() -> Unit)? = null,
) {
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(
            task.done,
            { done -> state.graph.feed.lists.update { it.save(task.copy(done = done)) } },
            Modifier.semantics { contentDescription = "Done: ${task.text}" },
            colors = if (LocalBare.current) bareCheckbox(LocalContentColor.current) else CheckboxDefaults.colors(),
        )
        Column(
            Modifier
                .weight(1f)
                .clickable(role = Role.Button, onClick = onOpen)
                .heightIn(min = 48.dp)
                .padding(horizontal = 4.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                task.text,
                style = MaterialTheme.typography.bodyMedium.onPanel()
                    .copy(textDecoration = if (task.done) TextDecoration.LineThrough else null),
                maxLines = if (onDelete == null) 1 else 4,
                overflow = TextOverflow.Ellipsis,
            )
            task.due?.let {
                val day = dayName(LocalDate.ofEpochDay(it), today)
                val late = task.overdue(today.toEpochDay())
                val style = MaterialTheme.typography.bodySmall.onPanel()
                Text(
                    if (late) "Overdue, $day" else day,
                    style = if (late && !LocalBare.current) style.copy(color = MaterialTheme.colorScheme.error) else style,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (onDelete != null) GlyphButton(Glyphs.Trash, "Delete task", onDelete)
    }
}

@Composable
private fun bareCheckbox(content: Color) = CheckboxDefaults.colors(
    checkedColor = content,
    uncheckedColor = content,
    checkmarkColor = if (content.luminance() > 0.5f) Color.Black else Color.White,
)

private fun HomeState.deleteTask(task: Task) {
    val lists = graph.feed.lists
    val at = lists.value.tasks.indexOfFirst { it.id == task.id }
    lists.update { it.without(task) }
    show(Snack("Task deleted", "Undo") { lists.update { it.restore(task, at) } })
}

@Composable
private fun TaskList(state: HomeState, onClose: () -> Unit) {
    val lists by state.graph.feed.lists.state.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    val today = today(rememberNow())
    FeedDialog(state, onClose) {
        PageHeader("Tasks", onClose) {
            if (lists.tasks.any { it.done }) TextButton(onClick = { state.graph.feed.lists.update { it.clearDone() } }) { Text("Clear done") }
            GlyphButton(Glyphs.Plus, "Add task", { adding = true })
        }
        if (lists.tasks.isEmpty()) EmptyNote("Nothing to do. Tap + to add a task.")
        LazyColumn(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            items(orderTasks(lists.tasks), key = { it.id }) { task ->
                TaskRow(state, task, today, onOpen = { editing = task.id }, onDelete = { state.deleteTask(task) })
            }
        }
    }
    if (adding) TaskEditor(state, null) { adding = false }
    lists.tasks.firstOrNull { it.id == editing }?.let { task -> TaskEditor(state, task) { editing = null } }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun TaskEditor(state: HomeState, task: Task?, onClose: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(task?.text.orEmpty()) }
    var due by rememberSaveable { mutableStateOf(task?.due) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val today = today(rememberNow())
    // Fixed for as long as the editor is open, so saving twice still makes one task.
    val id = rememberSaveable { task?.id ?: newId() }
    // Something typed or picked that closing would lose.
    val changed = text != task?.text.orEmpty() || due != task?.due

    // A Home press or a stop can ask twice before the editor is gone.
    var saved by remember { mutableStateOf(false) }

    fun save() {
        if (text.isBlank() || saved) return
        saved = true
        val edited = task?.copy(text = text.trim(), due = due)
            ?: Task(id, text.trim(), due = due, created = System.currentTimeMillis())
        state.graph.feed.lists.update { it.save(edited) }
        onClose()
    }

    val presses = remember { state.homePresses }
    LaunchedEffect(state.homePresses) {
        if (state.homePresses != presses) {
            if (changed && text.isNotBlank()) save() else onClose()
        }
    }
    // The same press can take away what holds the editor, search for one, before the effect above runs.
    val latest by rememberUpdatedState { if (changed) save() }
    DisposableEffect(Unit) {
        onDispose { if (state.homePresses != presses) latest() }
    }
    // Search and folders close when Home is left or returned to, without counting a press. Asked before they do.
    val inOverlay = remember { state.overlay != null }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { if (inOverlay && changed) save() }

    AlertDialog(
        onDismissRequest = onClose,
        // A stray tap beside the dialog must not throw typing away.
        properties = DialogProperties(dismissOnClickOutside = !changed),
        title = { Text(if (task == null) "New task" else "Edit task") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    text,
                    { text = it },
                    Modifier.fillMaxWidth(),
                    label = { Text("Task") },
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { save() }),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val day = today.toEpochDay()
                    FilterChip(due == null, { due = null }, { Text("No date") })
                    FilterChip(due == day, { due = day }, { Text("Today") })
                    FilterChip(due == day + 1, { due = day + 1 }, { Text("Tomorrow") })
                    val other = due?.takeIf { it != day && it != day + 1 }
                    FilterChip(
                        other != null,
                        { picking = true },
                        { Text(other?.let { dayName(LocalDate.ofEpochDay(it), today) } ?: "Pick a date") },
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { save() }, enabled = text.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
    if (picking) {
        val picker = rememberDatePickerState(initialSelectedDateMillis = dayToPicker(due ?: today.toEpochDay()))
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    picker.selectedDateMillis?.let { due = dayFromPicker(it) }
                    picking = false
                }) { Text("Set date") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } },
        ) { DatePicker(picker, Modifier.verticalScroll(rememberScrollState())) }
    }
}
