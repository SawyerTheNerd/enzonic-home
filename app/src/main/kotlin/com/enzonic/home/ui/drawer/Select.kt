package com.enzonic.home.ui.drawer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.enzonic.home.apps.AppInfo
import com.enzonic.home.apps.GroupKind
import com.enzonic.home.apps.GroupsData
import com.enzonic.home.apps.title
import com.enzonic.home.model.AppItem
import com.enzonic.home.ui.ActionRow
import com.enzonic.home.ui.BottomPanel
import com.enzonic.home.ui.Edge
import com.enzonic.home.ui.GlyphButton
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.SectionTitle
import com.enzonic.home.ui.home.ItemIcon

@Composable
internal fun OptionsButton(onClick: () -> Unit) = GlyphButton(Glyphs.More, "All apps options", onClick)

@Composable
internal fun OptionsPanel(canSelect: Boolean, onSelect: () -> Unit, onSettings: () -> Unit, onDismiss: () -> Unit) {
    BottomPanel(onDismiss) {
        if (canSelect) ActionRow("Select apps", icon = Glyphs.Check, onClick = onSelect)
        ActionRow("All apps settings", icon = Glyphs.Settings, onClick = onSettings)
    }
}

/** Whether an app is checked. Drawn only: the line or cell around it is the control. */
@Composable
internal fun PickMark(on: Boolean, modifier: Modifier = Modifier) {
    val colours = MaterialTheme.colorScheme
    Box(
        modifier.size(22.dp)
            .background(if (on) colours.primary else colours.surface.copy(alpha = 0.8f), CircleShape)
            .border(1.5.dp, if (on) colours.primary else colours.outline, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (on) Icon(Glyphs.Check, null, Modifier.size(16.dp), tint = colours.onPrimary)
    }
}

/** An app in the grid while selecting: no menu, no dragging, a tap checks it. */
@Composable
internal fun PickCell(ui: DrawerUi, app: AppInfo, size: Dp, label: Boolean, modifier: Modifier) {
    val on = ui.picked?.contains(app.key) == true
    val item = remember(app.key) { AppItem(app = app.key) }
    Column(
        modifier.fillMaxWidth()
            .toggleable(on, role = Role.Checkbox) { ui.toggle(app.key) }
            .semantics { contentDescription = app.label }
            .heightIn(min = 48.dp).padding(horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box {
            ItemIcon(ui.state.graph, item, size)
            PickMark(on, Modifier.align(Alignment.TopEnd))
        }
        if (label) {
            Spacer(Modifier.height(5.dp))
            Text(
                app.label, Modifier.fillMaxWidth(), style = ui.labelStyle, textAlign = TextAlign.Center,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** How many are checked and what can be done with them. [place] is where the home screen's icons live. */
@Composable
internal fun SelectionBar(
    count: Int,
    canHide: Boolean,
    place: String,
    /** A low screen gets everything in one line that scrolls sideways. */
    short: Boolean,
    onAdd: () -> Unit,
    onFolder: () -> Unit,
    onGroup: () -> Unit,
    onHide: () -> Unit,
    onCancel: () -> Unit,
) {
    val counted = @Composable { modifier: Modifier ->
        Text(
            "$count selected",
            modifier.padding(horizontal = Edge - 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.titleMedium,
        )
    }
    val cancel = @Composable { TextButton(onCancel) { Text("Cancel") } }
    val actions = @Composable {
        TextButton(onAdd, enabled = count > 0) { Text("Add to $place") }
        // A folder of one would turn straight back into an icon.
        TextButton(onFolder, enabled = count > 1) { Text(if (place == "home") "New folder on home" else "New folder in $place") }
        TextButton(onGroup, enabled = count > 0) { Text("Put in a group") }
        TextButton(onHide, enabled = canHide) { Text("Hide") }
    }
    Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        val padding = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        if (short) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).then(padding),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                counted(Modifier)
                // Before the actions, so it shows without scrolling.
                cancel()
                actions()
            }
        } else {
            Column(padding) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    counted(Modifier.weight(1f))
                    cancel()
                }
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) { actions() }
            }
        }
    }
}

/** The tabs and folders of all apps, and a new one of either. */
@Composable
internal fun GroupChoice(data: GroupsData, onPick: (GroupKind, String) -> Unit, onNew: (GroupKind) -> Unit, onDismiss: () -> Unit) {
    BottomPanel(onDismiss) {
        for (kind in GroupKind.entries) {
            SectionTitle("${kind.title}s in all apps")
            for (group in data.of(kind)) {
                ActionRow(group.title(kind), icon = if (kind == GroupKind.TAB) Glyphs.Pages else Glyphs.Apps) { onPick(kind, group.id) }
            }
            ActionRow("New ${kind.title.lowercase()}", icon = Glyphs.Plus) { onNew(kind) }
        }
    }
}
