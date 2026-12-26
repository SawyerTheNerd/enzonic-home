package com.enzonic.home.ui.icons

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.Graph
import com.enzonic.home.apps.IconPack
import com.enzonic.home.model.ActionItem
import com.enzonic.home.model.AppItem
import com.enzonic.home.model.AppKey
import com.enzonic.home.model.FolderItem
import com.enzonic.home.model.Item
import com.enzonic.home.model.LinkItem
import com.enzonic.home.model.ShortcutItem
import com.enzonic.home.ui.ActionRow
import com.enzonic.home.ui.BottomPanel
import com.enzonic.home.ui.Edge
import com.enzonic.home.ui.EmptyNote
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.home.HomeState
import com.enzonic.home.ui.home.ItemIcon
import com.enzonic.home.ui.home.rememberIcon
import kotlinx.coroutines.launch

/**
 * A sheet to change the name and icon of an app or an item. An app, and an item that is just an app, changes everywhere;
 * a folder, shortcut, link or action changes only itself. [name] is what is shown now.
 */
@Composable
fun IconEditor(state: HomeState, app: AppKey?, itemId: String?, name: String, onDismiss: () -> Unit) {
    val graph = state.graph
    val layout by graph.layout.state.collectAsStateWithLifecycle()
    val apps by graph.apps.apps.collectAsStateWithLifecycle()
    val item = itemId?.let(layout::find)
    val asked = when (item) {
        null -> app
        is AppItem -> item.app
        else -> null
    }
    // An app that moved to another activity keeps its style under the new one.
    val info = remember(apps, asked) { asked?.let(graph.apps::findSamePackage) }
    val id = info?.key?.toString() ?: asked?.toString() ?: itemId ?: return
    IconSheet(
        graph = graph,
        id = id,
        app = info?.key ?: asked,
        item = item,
        name = name,
        onName = { typed ->
            if (asked != null) {
                renameApp(graph, info?.key ?: asked, typed, info?.originalLabel)
            } else if (item != null) {
                state.edit { l -> l.mapItems { if (it.id == item.id) renamed(it, typed) else it } }
            }
        },
        onDismiss = onDismiss,
    )
}

/**
 * Gives an app the owner's name everywhere. A blank name, or its own, goes back to the original. A name kept on a home
 * item would hide the new one, so those are dropped.
 */
internal fun renameApp(graph: Graph, app: AppKey, name: String, original: String?) {
    graph.appStyles.setName(app.toString(), name.takeIf { it != original })
    fun named(item: Item) = item is AppItem && item.label != null && (graph.apps.findSamePackage(item.app)?.key ?: item.app) == app
    if (graph.layout.value.allItems().any(::named)) {
        graph.layout.update { l -> l.mapItems { if (it is AppItem && named(it)) it.copy(label = null) else it } }
    }
}

/** A blank name keeps the old one, except where there is a name to fall back to. */
private fun renamed(item: Item, name: String): Item = when {
    item is ActionItem -> item.copy(label = name.ifEmpty { null })
    name.isEmpty() -> item
    item is FolderItem -> item.copy(name = name)
    item is ShortcutItem -> item.copy(label = name)
    item is LinkItem -> item.copy(label = name)
    else -> item
}

/** The sheet itself, which the settings use without a home screen. [app] is set when the style belongs to an app. */
@Composable
internal fun IconSheet(
    graph: Graph,
    id: String,
    app: AppKey?,
    item: Item?,
    name: String,
    onName: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val apps by graph.apps.apps.collectAsStateWithLifecycle()
    val styles by graph.appStyles.state.collectAsStateWithLifecycle()
    val info = remember(apps, app) { apps?.firstOrNull { it.key == app } }
    val style = styles.entries[id]
    val packs by produceState(emptyList<IconPack>()) { value = graph.iconPacks.installed() }
    var text by rememberSaveable(id) { mutableStateOf(name) }
    var browsing by rememberSaveable(id) { mutableStateOf(false) }
    var failed by remember(id) { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        // Kept going even if this sheet closes meanwhile.
        if (uri != null) graph.scope.launch { failed = !graph.appStyles.setPicture(id, uri) }
    }

    fun done() {
        val typed = text.trim()
        if (typed != name) onName(typed)
        onDismiss()
    }

    BackHandler(onBack = onDismiss)
    BottomPanel(onDismiss) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
                val own = rememberOwnIcon(graph, id)
                when {
                    own != null -> Image(own, null, Modifier.fillMaxSize())
                    item != null -> ItemIcon(graph, item, 56.dp)
                    else -> rememberIcon(graph, info)?.let { Image(it, null, Modifier.fillMaxSize()) }
                }
            }
            Spacer(Modifier.width(16.dp))
            Text("Name and icon", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        }
        OutlinedTextField(
            text,
            { text = it },
            Modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 8.dp),
            label = { Text("Name") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { done() }),
        )
        if (info != null && text.trim() != info.originalLabel) {
            ActionRow("Use the original name", detail = info.originalLabel, icon = Glyphs.Refresh) { text = info.originalLabel }
        }
        if (packs.isNotEmpty()) ActionRow("Choose from an icon pack", icon = Glyphs.Apps) { browsing = true }
        ActionRow("Choose a picture", icon = Glyphs.Edit) {
            failed = false
            runCatching { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                .onFailure { failed = true }
        }
        if (failed) EmptyNote("That picture couldn't be opened.")
        if (style?.hasIcon == true) {
            ActionRow("Use the original icon", icon = Glyphs.Refresh) { graph.appStyles.clearIcon(id) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 8.dp)) {
            Spacer(Modifier.weight(1f))
            TextButton(onDismiss) { Text("Cancel") }
            Spacer(Modifier.width(8.dp))
            Button(::done) { Text("Done") }
        }
    }
    if (browsing && packs.isNotEmpty()) {
        PackBrowser(graph, packs, { browsing = false }) { pack, drawable ->
            graph.appStyles.setPackIcon(id, pack, drawable)
            browsing = false
        }
    }
}
