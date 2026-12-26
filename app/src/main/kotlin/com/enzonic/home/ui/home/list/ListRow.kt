package com.enzonic.home.ui.home.list

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.enzonic.home.model.FolderItem
import com.enzonic.home.model.Item
import com.enzonic.home.notifications.Notice
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.home.BoundsHolder
import com.enzonic.home.ui.home.HomeState
import com.enzonic.home.ui.home.ItemIcon
import com.enzonic.home.ui.home.ItemMenu
import com.enzonic.home.ui.home.backdropText
import com.enzonic.home.ui.home.itemLabel
import com.enzonic.home.ui.home.swipeAction
import com.enzonic.home.ui.home.takesSwipe
import com.enzonic.home.ui.theme.LocalLook
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** What dragging a favourite by its long press does; null where rows can't be reordered. */
class Reorder(
    val onDrag: (Float) -> Unit,
    val onDrop: () -> Unit,
    val onCancel: () -> Unit,
    /** Moving one place at a time, for a screen reader. Null at the ends of the list. */
    val up: (() -> Unit)?,
    val down: (() -> Unit)?,
)

/** How an app, folder or shortcut reads in the list: one line, with its newest notification underneath. */
@Composable
fun ListRow(
    state: HomeState,
    item: Item,
    icons: Boolean,
    modifier: Modifier = Modifier,
    notice: Notice? = null,
    nested: Boolean = false,
    expanded: Boolean = false,
    onToggle: (() -> Unit)? = null,
    reorder: Reorder? = null,
    /** Rows of all apps are not on Home, which changes what their menu offers. */
    placed: Boolean = true,
) {
    val look = LocalLook.current
    val view = LocalView.current
    val label = itemLabel(state.graph, item)
    val bounds = remember { BoundsHolder() }
    val swipeName = item.swipeAction?.title ?: "Open folder".takeIf { item.takesSwipe }
    val iconSize = look.iconSize * 0.72f
    val open = { if (onToggle != null) onToggle() else state.tap(item, bounds.rect) }
    // Kept current, because the long press below outlives a rename or a changed swipe action.
    val menu by rememberUpdatedState({ state.menu = ItemMenu(item, bounds.rect, placed) })
    val speed = state.graph.appearance.value.motion.speed
    val drag by rememberUpdatedState(reorder)

    Column(modifier.fillMaxWidth().padding(start = if (nested) 24.dp else 0.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .then(bounds.modifier)
                .then(if (swipeName != null) Modifier.sideSwipe(item.id, speed) { state.swipe(item, bounds.rect) } else Modifier)
                .clickable(role = Role.Button, onClick = open)
                .semantics {
                    if (onToggle != null) stateDescription = if (expanded) "Open" else "Closed"
                    customActions = buildList {
                        add(CustomAccessibilityAction("Item menu") { menu(); true })
                        reorder?.up?.let { move -> add(CustomAccessibilityAction("Move up") { move(); true }) }
                        reorder?.down?.let { move -> add(CustomAccessibilityAction("Move down") { move(); true }) }
                        swipeName?.let { name -> add(CustomAccessibilityAction(name) { state.swipe(item, bounds.rect); true }) }
                    }
                }
                // Innermost, so a finger that was held does not also count as a tap.
                .pointerInput(item.id) {
                    var moved = 0f
                    var dragging = false
                    detectDragGesturesAfterLongPress(
                        onDragStart = {
                            moved = 0f
                            dragging = false
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            menu()
                        },
                        onDrag = { change, amount ->
                            change.consume()
                            moved += amount.y
                            val handler = drag ?: return@detectDragGesturesAfterLongPress
                            if (!dragging && abs(moved) > viewConfiguration.touchSlop) {
                                dragging = true
                                state.menu = null
                            }
                            if (dragging) handler.onDrag(moved)
                        },
                        onDragEnd = { if (dragging) drag?.onDrop?.invoke() },
                        onDragCancel = { if (dragging) drag?.onCancel?.invoke() },
                    )
                }
                .heightIn(min = 56.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icons) ItemIcon(state.graph, item, iconSize)
            Text(
                label,
                Modifier.weight(1f, fill = false).padding(vertical = 4.dp),
                style = look.backdropText(MaterialTheme.typography.titleLarge),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (onToggle != null) Icon(if (expanded) Glyphs.Up else Glyphs.Down, null, Modifier.size(20.dp), tint = look.onBackdrop)
        }
        if (notice != null) {
            // A folder has apps of its own, so its notification goes to the app that sent it.
            val tap = if (item is FolderItem) ({ state.openNotice(notice) }) else open
            NoticeLine(state, notice, if (icons) iconSize + 16.dp else 0.dp, tap)
        }
    }
}

/** The newest notification of a row. A swipe to either side clears it, a tap opens the app. */
@Composable
private fun NoticeLine(state: HomeState, notice: Notice, indent: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    val speed = state.graph.appearance.value.motion.speed
    val look = LocalLook.current
    val text = listOf(notice.title, notice.text).filter { it.isNotBlank() }.joinToString(": ").replace('\n', ' ')
    val dismiss = { state.graph.notifications.dismiss(listOf(notice.key)) }
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (notice.isClearable) Modifier.sideSwipe(notice.key, speed, out = true) { dismiss() } else Modifier)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                if (notice.isClearable) customActions = listOf(CustomAccessibilityAction("Dismiss notification") { dismiss(); true })
            }
            .heightIn(min = 48.dp)
            .padding(start = indent),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = look.backdropText(MaterialTheme.typography.bodyMedium), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Follows a sideways drag and acts when it went far enough. It takes the drag from the pager, so put it only where there
 * is something to do. With [out] the content leaves the screen, and comes back if it is still there a moment later.
 */
private fun Modifier.sideSwipe(key: Any, speed: Float, out: Boolean = false, onSwipe: () -> Unit): Modifier = composed {
    val shift = remember(key) { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val act by rememberUpdatedState(onSwipe)
    val pace by rememberUpdatedState(speed)
    suspend fun move(to: Float, millis: Int) {
        val scaled = (millis * pace).roundToInt()
        if (scaled > 0) shift.animateTo(to, tween(scaled)) else shift.snapTo(to)
    }
    pointerInput(key) {
        val far = 96.dp.toPx()
        detectHorizontalDragGestures(
            onDragEnd = {
                scope.launch {
                    // Read here, after the moves of the drag that are still queued ahead of this.
                    val at = shift.value
                    if (abs(at) < far) {
                        move(0f, 200)
                        return@launch
                    }
                    if (out) move(if (at < 0) -size.width.toFloat() else size.width.toFloat(), 160)
                    act()
                    if (out) kotlinx.coroutines.delay(1500)
                    move(0f, 200)
                }
            },
            onDragCancel = { scope.launch { move(0f, 200) } },
        ) { change, delta ->
            change.consume()
            scope.launch { shift.snapTo(shift.value + delta) }
        }
    }.graphicsLayer {
        translationX = shift.value
        if (out) alpha = 1f - (abs(shift.value) / size.width.coerceAtLeast(1f)).coerceIn(0f, 1f) * 0.7f
    }
}

