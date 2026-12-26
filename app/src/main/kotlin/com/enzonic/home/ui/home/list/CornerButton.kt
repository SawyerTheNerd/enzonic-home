package com.enzonic.home.ui.home.list

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.enzonic.home.model.Action
import com.enzonic.home.model.GestureAction
import com.enzonic.home.model.ListLook
import com.enzonic.home.ui.glyph
import com.enzonic.home.ui.home.BoundsHolder
import com.enzonic.home.ui.home.HomeState

/** The one button under the thumb: a tap for one action, a swipe up for another. */
@Composable
fun CornerButton(state: HomeState, look: ListLook, modifier: Modifier = Modifier) {
    val tap = look.corner.takeIf { it.kind != GestureAction.NONE && it.isComplete }
    val up = look.cornerUp.takeIf { it.kind != GestureAction.NONE && it.isComplete }
    val main: Action = tap ?: up ?: return
    val bounds = remember { BoundsHolder() }
    val swipe by rememberUpdatedState(up)
    Box(
        modifier
            .size(56.dp)
            .then(bounds.modifier)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClickLabel = main.title, role = Role.Button) { state.perform(main, bounds.rect) }
            .semantics {
                if (up != null) customActions = listOf(CustomAccessibilityAction(up.title) { state.perform(up, bounds.rect); true })
            }
            .pointerInput(Unit) {
                var travel = 0f
                detectVerticalDragGestures(
                    onDragStart = { travel = 0f },
                    onDragEnd = { if (travel < -24.dp.toPx()) swipe?.let { state.perform(it, bounds.rect) } },
                ) { change, amount ->
                    // Kept from the pages, so the home swipe does not also run.
                    change.consume()
                    travel += amount
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(main.kind.glyph, main.title, tint = MaterialTheme.colorScheme.onSurface)
    }
}
