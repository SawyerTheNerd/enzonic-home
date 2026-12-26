package com.enzonic.home.ui.focus

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.enzonic.home.Graph
import com.enzonic.home.apps.AppInfo
import com.enzonic.home.apps.Match
import com.enzonic.home.ui.Edge
import com.enzonic.home.ui.EmptyNote
import com.enzonic.home.ui.FullPage
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.PageHeader
import com.enzonic.home.ui.SectionTitle
import com.enzonic.home.ui.home.list.EdgeScroll
import com.enzonic.home.ui.home.list.Reorder
import com.enzonic.home.ui.home.list.RowDrag
import com.enzonic.home.ui.home.rememberIcon

/** Above this many apps, looking for one by name is quicker than scrolling. */
private const val SEARCH_FROM = 8

/** An app with its icon and name. */
@Composable
fun AppRow(graph: Graph, app: AppInfo, modifier: Modifier = Modifier, detail: String? = null, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = Edge, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val icon = rememberIcon(graph, app)
        Box(Modifier.size(36.dp)) { if (icon != null) Image(icon, null, Modifier.fillMaxSize()) }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(app.label, style = MaterialTheme.typography.bodyLarge)
            if (detail != null) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        trailing()
    }
}

/** A ticked app as the picker shows it on top. [id] tells two of the same app apart, and [movable] ones have a handle. */
class PickedApp(val id: String, val app: AppInfo, val detail: String? = null, val movable: Boolean = false)

/** The line last ticked in the full list, and what was on top then. Not state: only read once the ticks have changed. */
private class Anchor {
    var key: String? = null
    var top: List<String> = emptyList()
    var atTop = false
}

/**
 * A full-screen list of apps. With [checked] each line can be ticked and unticked, and the ticked ones also come first;
 * without it a tap picks one. The caller leaves out apps that must not be named.
 *
 * [picked] gives the ticked apps an order of their own. [onMove] then lets the movable ones, which must come first, be
 * dragged: it gets their ids as shown, the one that moves and the place it goes to. [note] is a line above the list,
 * for instance why it is not [enabled].
 */
@Composable
fun AppPicker(
    graph: Graph,
    title: String,
    apps: List<AppInfo>,
    onDismiss: () -> Unit,
    checked: ((AppInfo) -> Boolean)? = null,
    picked: List<PickedApp>? = null,
    onMove: ((rows: List<String>, id: String, to: Int) -> Unit)? = null,
    note: String? = null,
    enabled: Boolean = true,
    onPick: (AppInfo) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val list = rememberLazyListState()
    val shown = remember(apps, query) { if (query.isBlank()) apps else Match.rank(apps, query, { it.originalLabel }) { it.label } }
    // Not remembered: what is ticked can change without the list of apps changing.
    val top = when {
        checked == null || query.isNotBlank() -> emptyList()
        picked != null -> picked
        else -> apps.filter(checked).map { PickedApp(it.key.toString(), it) }
    }
    val rows = if (onMove != null) top.filter { it.movable } else emptyList()
    val fixed = if (onMove != null) top.filter { !it.movable } else top
    val drag = remember { RowDrag() }
    drag.show(if (enabled) rows.map { it.id } else emptyList())
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        FullPage {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
                PageHeader(title, onDismiss) {
                    if (checked != null) TextButton(onDismiss) { Text("Done") }
                }
                if (apps.size > SEARCH_FROM) {
                    OutlinedTextField(
                        query,
                        {
                            query = it
                            // Otherwise the list holds on to a result, and what is on top stays out of sight.
                            list.requestScrollToItem(0)
                        },
                        Modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 4.dp),
                        placeholder = { Text("Find an app") },
                        leadingIcon = { Icon(Glyphs.Search, null) },
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                    )
                }
                if (apps.isEmpty()) {
                    EmptyNote("No apps to choose from.")
                } else if (shown.isEmpty()) {
                    EmptyNote("No app by that name. Try fewer letters.")
                }
                if (note != null) {
                    Text(
                        note,
                        Modifier.padding(horizontal = Edge, vertical = 8.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val anchor = remember { Anchor() }
                val ids = top.map { it.id }
                // Two titles, the movable rows as one item, and the rest.
                val lead = if (top.isEmpty()) 0 else 2 + (if (rows.isEmpty()) 0 else 1) + fixed.size
                SideEffect {
                    val key = anchor.key
                    if (key == null || anchor.top == ids) return@SideEffect
                    anchor.key = null
                    // At the top the new line on top is what there is to see, also when it is the first one.
                    if (anchor.atTop) return@SideEffect list.requestScrollToItem(0)
                    // Not measured again yet, so this is where the line was when it was tapped.
                    val line = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key } ?: return@SideEffect
                    val at = shown.indexOfFirst { allKey(it) == key }
                    if (at >= 0) list.requestScrollToItem(lead + at, -line.offset)
                }
                EdgeScroll(drag, list)
                // A second finger must not scroll the list away from under a dragged row.
                LazyColumn(Modifier.weight(1f).then(drag.view()), list, userScrollEnabled = drag.dragged == null) {
                    if (top.isNotEmpty()) item("top:title") { SectionTitle("Selected (${top.distinctBy { it.app.key }.size})") }
                    // One item, because a dragged row that scrolled out of a lazy list would lose its finger.
                    if (rows.isNotEmpty()) {
                        item("top:rows") {
                            Column {
                                rows.forEachIndexed { index, row ->
                                    key(row.id) {
                                        fun move(to: Int) = onMove?.invoke(rows.map { it.id }, row.id, to)
                                        val reorder = Reorder(
                                            onDrag = { drag.drag(row.id, it) },
                                            onDrop = {
                                                val to = drag.drop(row.id)
                                                if (to >= 0 && to != index) move(to)
                                            },
                                            onCancel = { drag.cancel(row.id) },
                                            up = if (index > 0) ({ move(index - 1) }) else null,
                                            down = if (index < rows.lastIndex) ({ move(index + 1) }) else null,
                                        ).takeIf { enabled }
                                        val held = drag.dragged == row.id
                                        val back = if (held) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent
                                        Column(drag.row(row.id).background(back)) {
                                            TickRow(graph, row.app, true, enabled, row.detail, reorder, handle = true) { onPick(row.app) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    items(fixed, key = { "top:${it.id}" }) { TickRow(graph, it.app, true, enabled, it.detail) { onPick(it.app) } }
                    if (top.isNotEmpty()) item("all:title") { SectionTitle("All apps") }
                    items(shown, key = ::allKey) { app ->
                        val on = checked?.invoke(app)
                        if (on == null) {
                            AppRow(graph, app, Modifier.clickable(role = Role.Button) { onPick(app) }, "Work".takeIf { app.isWork })
                        } else {
                            TickRow(graph, app, on, enabled) {
                                // While searching there is nothing on top to make room for.
                                anchor.key = if (query.isBlank()) allKey(app) else null
                                anchor.top = ids
                                anchor.atTop = !list.canScrollBackward
                                onPick(app)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun allKey(app: AppInfo) = "all:${app.key}"

/** One line to tick, with a [handle] where its place can be changed. Without [reorder] the handle only shows. */
@Composable
private fun TickRow(
    graph: Graph,
    app: AppInfo,
    on: Boolean,
    enabled: Boolean,
    detail: String? = null,
    reorder: Reorder? = null,
    handle: Boolean = false,
    onToggle: () -> Unit,
) {
    val moves = Modifier.semantics {
        val actions = listOfNotNull(
            reorder?.up?.let { move -> CustomAccessibilityAction("Move up") { move(); true } },
            reorder?.down?.let { move -> CustomAccessibilityAction("Move down") { move(); true } },
        )
        if (actions.isNotEmpty()) customActions = actions
    }
    AppRow(
        graph,
        app,
        Modifier.toggleable(on, enabled = enabled, role = Role.Checkbox) { onToggle() }.then(moves),
        listOfNotNull("Work".takeIf { app.isWork }, detail).joinToString(", ").ifEmpty { null },
    ) {
        if (handle) Handle(reorder)
        Checkbox(on, null, enabled = enabled)
    }
}

/** Picks its row up as soon as it is touched. A screen reader moves the row with the actions of the line instead. */
@Composable
private fun Handle(reorder: Reorder?) {
    val view = LocalView.current
    // Kept current, because one drag outlives many recompositions.
    val now by rememberUpdatedState(reorder)
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        Modifier.size(48.dp).pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                if (now == null) return@awaitEachGesture
                // Taken from the line and the list, so this neither ticks nor scrolls.
                down.consume()
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                var moved = 0f
                now?.onDrag?.invoke(0f)
                val dropped = drag(down.id) {
                    moved += it.positionChange().y
                    it.consume()
                    now?.onDrag?.invoke(moved)
                }
                if (dropped) now?.onDrop?.invoke() else now?.onCancel?.invoke()
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(24.dp)) {
            for (y in listOf(9.dp, 15.dp)) {
                drawLine(
                    color.copy(alpha = if (reorder == null) 0.38f else 1f),
                    Offset(5.dp.toPx(), y.toPx()),
                    Offset(19.dp.toPx(), y.toPx()),
                    2.dp.toPx(),
                    StrokeCap.Round,
                )
            }
        }
    }
}
