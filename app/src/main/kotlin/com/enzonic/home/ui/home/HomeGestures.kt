package com.enzonic.home.ui.home

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.unit.dp
import com.enzonic.home.model.Gesture
import com.enzonic.home.model.GestureAction
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2

/** Two fingers compared with where they first landed. Kept free of Android so it can be tested. */
data class TwoFingers(val a: Offset, val b: Offset) {
    private val gap get() = (b - a).getDistance()
    private val middle get() = (a + b) / 2f
    private val angle get() = atan2(b.y - a.y, b.x - a.x)

    /** The gesture made since [start], or null while it could still be anything. [far] is a clear swipe in px. */
    fun since(start: TwoFingers, far: Float): Gesture? {
        val spread = gap - start.gap
        val swipe = middle.y - start.middle.y
        var turn = (angle - start.angle) * 180 / PI.toFloat()
        if (turn > 180) turn -= 360
        if (turn < -180) turn += 360
        // How far the turn itself moved the fingers. Turning hands also draw together a little, which is not a pinch.
        val turned = abs(turn) * PI.toFloat() / 180 * start.gap
        return when {
            // Fingers close together turn a long way without meaning to.
            abs(turn) > 35 && start.gap > far && gap > far -> if (turn > 0) Gesture.TWIST_RIGHT else Gesture.TWIST_LEFT
            abs(spread) > far && abs(spread) > abs(swipe) && abs(spread) > turned -> if (spread < 0) Gesture.PINCH_IN else Gesture.PINCH_OUT
            abs(swipe) > far && abs(swipe) > abs(spread) * 1.5f -> if (swipe < 0) Gesture.TWO_UP else Gesture.TWO_DOWN
            else -> null
        }
    }
}

/**
 * A swipe straight after a tap: tap, then touch again and move up or down without lifting. It remembers the last tap, so one
 * instance follows all touches. [slop] is how far a finger may wander and still be tapping, [within] the pause allowed.
 */
class TapSwipe(private val slop: Float, private val far: Float, private val within: Long) {
    private var tapAt: Offset? = null
    private var tapTime = 0L
    private var start = Offset.Zero
    private var startTime = 0L
    private var follows = false
    private var taken = false

    fun down(at: Offset, time: Long) {
        follows = tapAt?.let { time - tapTime < within && (at - it).getDistance() < far } == true
        start = at
        startTime = time
        taken = false
    }

    /**
     * True once this touch is a swipe after a tap, which then belongs to Home alone. [up] and [down] say which directions do
     * anything; a direction that does nothing is left to the page.
     */
    fun move(at: Offset, up: Boolean, down: Boolean): Boolean {
        val moved = at - start
        if (!taken && follows && abs(moved.y) > slop && abs(moved.y) > abs(moved.x)) taken = if (moved.y < 0) up else down
        return taken
    }

    /** The finger left. Returns the gesture made, or null for a tap or a swipe that was too short. */
    fun lift(at: Offset, time: Long): Gesture? {
        val moved = at - start
        tapAt = null
        if (!taken) {
            if (moved.getDistance() < slop && time - startTime < TAP_MILLIS) {
                tapAt = start
                tapTime = time
            }
            return null
        }
        if (abs(moved.y) <= far) return null
        return if (moved.y < 0) Gesture.DOUBLE_TAP_UP else Gesture.DOUBLE_TAP_DOWN
    }

    private companion object {
        const val TAP_MILLIS = 300L
    }
}

/**
 * Sees touches before the pages, icons and widgets do. It leaves one finger alone, except for a swipe that directly follows a
 * tap, and takes over as soon as a second finger lands.
 */
suspend fun PointerInputScope.trackHomeGestures(state: HomeState) {
    val far = 56.dp.toPx()
    val tapSwipe = TapSwipe(viewConfiguration.touchSlop, far, viewConfiguration.doubleTapTimeoutMillis)
    awaitPointerEventScope {
        while (true) {
            val first = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.changedToDownIgnoreConsumed() } ?: continue
            state.gestureTaken = false
            if (!state.isAtRest) continue
            val gestures = state.graph.appearance.value.gestures
            val up = gestures.doubleTapUp.kind != GestureAction.NONE
            val down = gestures.doubleTapDown.kind != GestureAction.NONE
            tapSwipe.down(first.position, first.uptimeMillis)
            var ours = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (state.drag.item != null) break
                if (event.changes.count { it.pressed } >= 2) {
                    state.gestureTaken = true
                    twoFingers(state, event, far)
                    break
                }
                val change = event.changes.firstOrNull { it.id == first.id } ?: break
                // Something else may have claimed this finger, such as the alphabet.
                if ((ours || !state.gestureTaken) && tapSwipe.move(change.position, up, down)) {
                    ours = true
                    state.gestureTaken = true
                    change.consume()
                }
                if (!change.pressed) {
                    tapSwipe.lift(change.position, change.uptimeMillis)?.let { state.perform(gestures[it]) }
                    break
                }
            }
        }
    }
}

private suspend fun AwaitPointerEventScope.twoFingers(state: HomeState, landed: PointerEvent, far: Float) {
    fun PointerEvent.fingers() = changes.filter { it.pressed }.takeIf { it.size >= 2 }?.let { TwoFingers(it[0].position, it[1].position) }
    val start = landed.fingers() ?: return
    var event = landed
    var done = false
    while (event.changes.any { it.pressed }) {
        event.changes.forEach { it.consume() }
        val gesture = if (done) null else event.fingers()?.since(start, far)
        if (gesture != null) {
            done = true
            state.perform(state.graph.appearance.value.gestures[gesture])
        }
        event = awaitPointerEvent(PointerEventPass.Initial)
    }
    event.changes.forEach { it.consume() }
}
