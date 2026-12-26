package com.enzonic.home.ui.drawer

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.enzonic.home.apps.AppInfo
import com.enzonic.home.apps.GroupKind
import com.enzonic.home.apps.title
import com.enzonic.home.model.AppItem
import com.enzonic.home.ui.ActionRow
import com.enzonic.home.ui.BottomPanel
import com.enzonic.home.ui.Edge
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.SectionTitle
import com.enzonic.home.ui.home.BoundsHolder
import com.enzonic.home.ui.home.ItemIcon
import com.enzonic.home.ui.theme.LocalLook

private const val FOLDER_COLUMNS = 4

/** An open folder of all apps, rising from below. */
@Composable
fun FolderPanel(ui: DrawerUi, folder: Entry.Folder, onEdit: () -> Unit, onDismiss: () -> Unit) {
    val look = LocalLook.current
    val textOnly = look.spec.textOnly
    BottomPanel(onDismiss) {
        SectionTitle(folder.group.title(GroupKind.FOLDER))
        val inside = DrawerUi(
            ui.state, MaterialTheme.typography.labelMedium.copy(color = LocalContentColor.current), Edge, ui.open, ui.openFolder,
        )
        if (textOnly) {
            for (app in folder.apps) key(app.key) { EntryRow(inside, Entry.One(app), null) }
        } else {
            for (line in folder.apps.chunked(FOLDER_COLUMNS)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    for (app in line) {
                        Box(Modifier.weight(1f)) {
                            key(app.key) { EntryCell(inside, Entry.One(app), look.iconSize, Modifier.padding(vertical = 10.dp)) }
                        }
                    }
                    repeat(FOLDER_COLUMNS - line.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        ActionRow("Edit folder", icon = Glyphs.Edit, onClick = onEdit)
    }
}

/** The apps opened most, within reach of the thumb. A long press stops suggesting one. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Suggestions(ui: DrawerUi, apps: List<AppInfo>, slots: Int, onLeaveOut: (AppInfo) -> Unit) {
    val look = LocalLook.current
    Row(Modifier.fillMaxWidth().padding(horizontal = ui.edge - 12.dp)) {
        for (app in apps) {
            key(app.key) {
                val bounds = remember { BoundsHolder() }
                Column(
                    Modifier.weight(1f).then(bounds.modifier)
                        .combinedClickable(
                            onLongClickLabel = "Stop suggesting",
                            onLongClick = { onLeaveOut(app) },
                            onClick = { ui.open(app, bounds.rect) },
                        )
                        .semantics { contentDescription = "${app.label}, suggested" }
                        .heightIn(min = 48.dp).padding(horizontal = 2.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val item = remember(app.key) { AppItem(app = app.key) }
                    ItemIcon(ui.state.graph, item, 44.dp)
                    if (look.choice.drawer.labels) {
                        Spacer(Modifier.height(5.dp))
                        Text(app.label, style = ui.labelStyle, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        repeat(slots - apps.size) { Spacer(Modifier.weight(1f)) }
    }
}
