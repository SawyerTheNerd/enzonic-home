package com.enzonic.home.ui.feed

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.feed.Note
import com.enzonic.home.feed.notePreview
import com.enzonic.home.feed.noteTitle
import com.enzonic.home.model.newId
import com.enzonic.home.ui.EmptyNote
import com.enzonic.home.ui.GlyphButton
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.PageHeader
import com.enzonic.home.ui.home.HomeState
import com.enzonic.home.ui.home.Snack

/** The first notes, with writing a new one and the whole list one tap away. */
@Composable
internal fun Notes(state: HomeState, full: Boolean, modifier: Modifier = Modifier) {
    val lists by state.graph.feed.lists.state.collectAsStateWithLifecycle()
    var showAll by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val count = when (lists.notes.size) {
        0 -> "No notes yet"
        1 -> "1 note"
        else -> "${lists.notes.size} notes"
    }
    val header: @Composable () -> Unit = {
        GroupHeader(
            "Notes",
            note = count.takeIf { lists.notes.isEmpty() || lists.notes.size > 3 },
            openLabel = "Show all notes",
            onOpen = { showAll = true },
        ) { GlyphButton(Glyphs.Plus, "New note", { editing = newId() }) }
    }

    if (full) {
        Column(modifier.fillMaxWidth()) {
            header()
            lists.notes.take(3).forEach { note -> NoteRow(note, onOpen = { editing = note.id }) }
        }
    } else {
        BoxWithConstraints(modifier.fillMaxSize()) {
            if (isSmall(maxWidth, maxHeight)) {
                val first = lists.notes.firstOrNull()?.let { noteTitle(it.text) }.takeIf { maxWidth >= 120.dp }
                Glance("Notes", first ?: count, "Show all notes") { showAll = true }
            } else {
                Fit {
                    header()
                    lists.notes.take(20).forEach { note -> NoteRow(note, onOpen = { editing = note.id }) }
                }
            }
        }
    }
    if (showAll) NoteList(state, onOpen = { editing = it }) { showAll = false }
    editing?.let { id -> NoteEditor(state, id) { editing = null } }
}

@Composable
private fun NoteRow(note: Note, onOpen: () -> Unit, onDelete: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(
            Modifier
                .weight(1f)
                .clickable(onClickLabel = "Edit note", role = Role.Button, onClick = onOpen)
                .heightIn(min = 48.dp)
                .padding(vertical = 4.dp),
        ) {
            Text(noteTitle(note.text), style = MaterialTheme.typography.bodyMedium.onPanel(), maxLines = 1, overflow = TextOverflow.Ellipsis)
            val preview = notePreview(note.text)
            if (preview.isNotEmpty()) {
                Text(preview, style = MaterialTheme.typography.bodySmall.onPanel(), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (onDelete != null) GlyphButton(Glyphs.Trash, "Delete note", onDelete)
    }
}

private fun HomeState.deleteNote(note: Note) {
    val lists = graph.feed.lists
    val at = lists.value.notes.indexOfFirst { it.id == note.id }
    lists.update { it.without(note) }
    show(Snack("Note deleted", "Undo") { lists.update { it.restore(note, at) } })
}

@Composable
private fun NoteList(state: HomeState, onOpen: (String) -> Unit, onClose: () -> Unit) {
    val lists by state.graph.feed.lists.state.collectAsStateWithLifecycle()
    FeedDialog(state, onClose) {
        PageHeader("Notes", onClose) { GlyphButton(Glyphs.Plus, "New note", { onOpen(newId()) }) }
        if (lists.notes.isEmpty()) EmptyNote("No notes yet. Tap + to write one.")
        LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            items(lists.notes, key = { it.id }) { note ->
                NoteRow(note, onOpen = { onOpen(note.id) }, onDelete = { state.deleteNote(note) })
            }
        }
    }
}

/** Every change is saved as it is typed. A note left empty is thrown away. */
@Composable
internal fun NoteEditor(state: HomeState, id: String, onClose: () -> Unit) {
    val lists = state.graph.feed.lists
    // Not saveable: a long note is too big for Android's saved state, and every change is on disk already.
    var text by remember(id) { mutableStateOf(lists.value.notes.firstOrNull { it.id == id }?.text.orEmpty()) }
    val focus = remember { FocusRequester() }
    fun close() {
        if (text.isBlank()) lists.update { it.without(Note(id, "")) }
        onClose()
    }
    FeedDialog(state, ::close) {
        PageHeader("Note", ::close) {
            GlyphButton(Glyphs.Trash, "Delete note", {
                lists.value.notes.firstOrNull { it.id == id }?.let { state.deleteNote(it) }
                onClose()
            })
        }
        TextField(
            text,
            { typed ->
                text = typed
                val exists = lists.value.notes.any { it.id == id }
                if (exists || typed.isNotBlank()) lists.update { it.save(Note(id, typed, System.currentTimeMillis())) }
            },
            Modifier.fillMaxWidth().weight(1f).focusRequester(focus),
            placeholder = { Text("Write your note") },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
        )
        LaunchedEffect(Unit) { if (text.isEmpty()) runCatching { focus.requestFocus() } }
    }
}
