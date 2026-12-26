package com.enzonic.home.ui.drawer

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.Graph
import com.enzonic.home.apps.GroupKind
import com.enzonic.home.apps.GroupsData
import com.enzonic.home.apps.holds
import com.enzonic.home.apps.title
import com.enzonic.home.ui.ActionRow
import com.enzonic.home.ui.Edge
import com.enzonic.home.ui.FullPage
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.PageHeader
import com.enzonic.home.ui.focus.AppPicker

/**
 * Names, fills, orders and deletes one tab or folder, over the whole screen. Changes are saved as they are made.
 * [onDeleted] is given everything as it was before, to undo with.
 */
@Composable
fun GroupEditor(graph: Graph, kind: GroupKind, id: String, onClose: () -> Unit, onDeleted: (GroupsData) -> Unit) {
    val data by graph.groups.state.collectAsStateWithLifecycle()
    val group = data.find(kind, id)
    if (group == null) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    val all by graph.apps.apps.collectAsStateWithLifecycle()
    val hidden by graph.focus.hidden.collectAsStateWithLifecycle()
    val installed = remember(all) { all.orEmpty().mapTo(HashSet()) { it.key } }
    // Hidden and private apps are not named here; any already in the group stay in it.
    val choosable = remember(all, hidden) { all.orEmpty().filter { it.key !in hidden } }
    var picking by rememberSaveable { mutableStateOf(false) }
    // The field keeps its own text: one that waited for the store to answer would drop letters.
    var name by remember(id) { mutableStateOf(group.name) }
    // One that was never given a name or an app is not kept.
    val close = {
        graph.groups.update { now ->
            val left = now.find(kind, id)
            if (left != null && left.name.isBlank() && left.apps.isEmpty()) now.delete(kind, id) else now
        }
        onClose()
    }
    val word = kind.title.lowercase()
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        FullPage {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
                PageHeader(group.title(kind), close)
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(
                        name,
                        { typed ->
                            name = typed.take(GroupsData.NAME_CAP)
                            graph.groups.update { it.rename(kind, id, name) }
                        },
                        Modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 8.dp),
                        label = { Text("Name") },
                        singleLine = true,
                    )
                    val count = choosable.count { group.holds(it.key, installed) }
                    ActionRow("Choose apps", icon = Glyphs.Apps, detail = if (count == 1) "1 app" else "$count apps") { picking = true }
                    val at = data.of(kind).indexOfFirst { it.id == id }
                    ActionRow(
                        "Move $word earlier", icon = Glyphs.Up, enabled = at > 0,
                        onClick = { graph.groups.update { it.move(kind, id, -1) } },
                    )
                    ActionRow(
                        "Move $word later", icon = Glyphs.Down, enabled = at < data.of(kind).lastIndex,
                        onClick = { graph.groups.update { it.move(kind, id, 1) } },
                    )
                    ActionRow(
                        "Delete $word", icon = Glyphs.Trash,
                        detail = "The apps stay on your phone",
                    ) {
                        val before = graph.groups.value
                        graph.groups.update { it.delete(kind, id) }
                        onDeleted(before)
                        onClose()
                    }
                }
            }
        }
    }
    if (picking) {
        AppPicker(
            graph,
            "Apps in ${group.title(kind)}",
            choosable,
            onDismiss = { picking = false },
            checked = { group.holds(it.key, installed) },
        ) { app -> graph.groups.update { it.toggle(kind, id, app.key, installed) } }
    }
}
