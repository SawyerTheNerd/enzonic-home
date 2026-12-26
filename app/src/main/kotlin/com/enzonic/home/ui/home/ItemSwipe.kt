package com.enzonic.home.ui.home

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.unit.dp
import com.enzonic.home.model.Action
import com.enzonic.home.model.AppItem
import com.enzonic.home.model.FolderItem
import com.enzonic.home.model.GestureAction
import com.enzonic.home.model.Item
import kotlin.math.abs

/** The action the owner put on a swipe over this icon, if any. */
val Item.swipeAction: Action?
    get() = when (this) {
        is AppItem -> swipe
        is FolderItem -> swipe
        else -> null
    }?.takeIf { it.kind != GestureAction.NONE && it.isComplete }

/** True when a swipe on this icon does something: its own action, or opening the folder behind a cover app. */
val Item.takesSwipe: Boolean get() = swipeAction != null || (this is FolderItem && cover)

/** A move that is clearly upwards. Sideways belongs to the pages and downwards to Home's own swipe. */
fun isSwipeUp(moved: Offset, slop: Float) = moved.y < -slop && -moved.y > abs(moved.x)

/**
 * Swiping up on an icon or folder. It takes the touch from the page's own swipes, so put it after the cell's click handling.
 */
fun Modifier.itemSwipe(state: HomeState, item: Item, bounds: () -> Rect): Modifier = if (!item.takesSwipe) this else pointerInput(item) {
    val far = 40.dp.toPx()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        var taken = false
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (event.changes.count { it.pressed } > 1 || state.drag.item != null) break
            val moved = change.position - down.position
            if (!taken) {
                if (change.isConsumed) break
                if (isSwipeUp(moved, viewConfiguration.touchSlop)) {
                    taken = true
                    state.gestureTaken = true
                } else if (moved.getDistance() > viewConfiguration.touchSlop) {
                    break
                }
            }
            if (taken) change.consume()
            if (!change.pressed) {
                if (taken && -moved.y > far) state.swipe(item, bounds())
                break
            }
        }
    }
}

/** The same swipe for a screen reader; add it to the cell's custom actions. */
fun swipeAccessibilityAction(state: HomeState, item: Item): CustomAccessibilityAction? {
    if (!item.takesSwipe) return null
    val name = item.swipeAction?.title ?: "Open folder"
    return CustomAccessibilityAction(name) {
        state.swipe(item)
        true
    }
}
