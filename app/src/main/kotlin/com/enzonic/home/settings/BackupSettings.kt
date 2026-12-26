package com.enzonic.home.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Process
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.graph
import com.enzonic.home.ui.ActionRow
import com.enzonic.home.ui.Edge
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.SectionTitle
import com.enzonic.home.ui.SwitchRow
import com.enzonic.home.ui.focus.confirmOwner
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun BackupSettings(host: SettingsActivity) {
    val backup = host.graph.backup
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    var read by remember { mutableStateOf<ReadResult?>(null) }
    var skipped by rememberSaveable { mutableStateOf(listOf<String>()) }
    var canUndo by remember { mutableStateOf(backup.canUndo()) }
    var askUndo by rememberSaveable { mutableStateOf(false) }
    // Names, icons and groups are read from their files when Home starts.
    var restart by rememberSaveable { mutableStateOf(false) }

    // A restore carries on when this page is closed or turned, so how it went is kept outside it.
    val busy by backup.busy.collectAsStateWithLifecycle()
    val outcome by backup.outcome.collectAsStateWithLifecycle()
    LaunchedEffect(outcome) {
        val ended = outcome ?: return@LaunchedEffect
        message = ended.message
        canUndo = backup.canUndo()
        if (ended.worked) chosen = null
        if (ended.restart) restart = true
        backup.outcomeShown()
    }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch { message = backup.export(uri) }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            chosen = uri.toString()
            skipped = emptyList()
            message = null
        }
    }
    LaunchedEffect(chosen) {
        read = null
        read = chosen?.let { backup.read(Uri.parse(it)) }
    }

    // A phone with its file picker turned off has nothing to open.
    fun pick(launch: () -> Unit) {
        runCatching(launch).onFailure { message = "This phone has no file picker turned on." }
    }

    Note(
        "The file holds your home pages, settings, feed, tasks and notes, focus and privacy lists, app names and pictures, " +
            "your saved themes and your own font.",
    )
    Note(
        "It names your hidden and locked apps and your weather place and holds your notes, so keep it private. " +
            "It holds no passwords or sign-in.",
    )

    ActionRow("Save to a file", icon = Glyphs.Download) {
        val name = "enzonic-home-${LocalDate.now()}.json"
        val config = host.graph.focus.config.value
        if (config.hidden.isEmpty() && config.locked.isEmpty()) {
            pick { save.launch(name) }
        } else {
            confirmOwner(host, "Save a file that names private apps") { pick { save.launch(name) } }
        }
    }
    ActionRow("Restore from a file", icon = Glyphs.Forward, detail = "You choose what to replace") {
        pick { open.launch(arrayOf("*/*")) }
    }
    message?.let { Note(it, live = true) }

    if (restart) {
        ActionRow("Restart Home", icon = Glyphs.Refresh, detail = "Needed to show all of what was put back") {
            restartHome(context)
        }
    }
    if (canUndo && !busy) {
        ActionRow("Undo the last restore", icon = Glyphs.Refresh, detail = "Puts back what that restore replaced") {
            askUndo = true
        }
    }
    if (askUndo) {
        SureDialog(
            "Undo the last restore?",
            "Home goes back to how it was before that restore. Tasks, notes and themes added since then are lost.",
            "Undo",
            onClose = { askUndo = false },
        ) {
            askUndo = false
            fun undo() = backup.startUndo()
            scope.launch {
                if (backup.undoTouchesPrivacy()) confirmOwner(host, "Undo the restore") { undo() } else undo()
            }
        }
    }

    if (busy) Note("Putting things in place", live = true)
    if (chosen == null || busy) return
    when (val result = read) {
        null -> Note("Reading the file", live = true)
        ReadResult.Invalid -> Note("That is not a Home backup file, or it is damaged.", live = true)
        ReadResult.Newer -> Note("That file is from a newer Home. Update Home, then try again.", live = true)
        ReadResult.TooBig -> Note("That file is larger than 20 MB.", live = true)
        is ReadResult.Ok -> {
            val contents = result.contents
            SectionTitle("In this file")
            val date = runCatching { LocalDate.parse(contents.created).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)) }
            date.getOrNull()?.let { Note("Saved on $it") }
            contents.parts.forEach { part ->
                SwitchRow(part.title, part.key !in skipped, part.detail) { on ->
                    skipped = if (on) skipped - part.key else skipped + part.key
                }
            }
            if (contents.badFont) Note("The font in this file can't be used, so it will be left out.")
            contents.damaged.forEach { Note("${it.title} is damaged in this file and will be left as it is.") }
            val parts = contents.parts.filter { it.key !in skipped }.toSet()
            if (parts.isNotEmpty()) {
                ActionRow("Replace what is ticked", icon = Glyphs.Check, tint = MaterialTheme.colorScheme.primary) {
                    fun go() = backup.startRestore(contents, parts)
                    if (Part.PRIVACY in parts) confirmOwner(host, "Replace focus and privacy settings") { go() } else go()
                }
            }
        }
    }
    ActionRow("Cancel", icon = Glyphs.Close) { chosen = null }
}

@Composable
private fun Note(text: String, live: Boolean = false) = Text(
    text,
    Modifier.padding(horizontal = Edge, vertical = 6.dp)
        .then(if (live) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier),
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

/** Ends Home's process and starts it again, so stores are read afresh from their files. */
private fun restartHome(context: Context) {
    val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(context.packageName)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    context.startActivity(home)
    Process.killProcess(Process.myPid())
}
