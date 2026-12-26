package com.enzonic.home.ui.home.list

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

/**
 * A row of one column being dragged to another place in it. Nothing changes until the drop, so the rows only look moved
 * meanwhile. The rows must all be composed: a gesture ends when its row leaves the composition.
 */
@Stable
class RowDrag {
    private var rows by mutableStateOf<List<String>>(emptyList())
    private val heights = mutableStateMapOf<String, Int>()

    var dragged by mutableStateOf<String?>(null)
        private set

    /** How far the finger went, and how far the list scrolled under it. Both count towards how far the row moved. */
    private var finger by mutableFloatStateOf(0f)
    private var scrolled by mutableFloatStateOf(0f)

    /** Where the row was picked up. Its own slot moves when a row above it goes away, but the finger does not. */
    private var start by mutableFloatStateOf(0f)

    // Where the view and each row are in their window; read once a frame while dragging, so not state.
    private var viewTop = 0f
    private var viewHeight = 0
    private val tops = HashMap<String, Float>()

    /** The rows as they are now, called while composing. A dragged row that is gone never says so itself. */
    fun show(ids: List<String>) = Snapshot.withoutReadObservation {
        if (rows != ids) rows = ids
        if (dragged != null && dragged !in ids) dragged = null
    }

    fun measured(id: String, height: Int) {
        heights[id] = height
    }

    /** [moved] is how far the finger is from where it went down. A second finger on another row does nothing. */
    fun drag(id: String, moved: Float) {
        if (id !in rows || (dragged != null && dragged != id)) return
        if (dragged == null) {
            scrolled = 0f
            start = slot(id)
            dragged = id
        }
        finger = moved
    }

    /** Lets go and returns the place to move to, or -1 when this row was not being dragged. */
    fun drop(id: String): Int = if (dragged == id) target().also { dragged = null } else -1

    fun cancel(id: String) {
        if (dragged == id) dragged = null
    }

    fun scrolledBy(pixels: Float) {
        scrolled += pixels
    }

    private fun height(id: String) = heights[id] ?: 0

    private fun slot(id: String): Float = rows.takeWhile { it != id }.sumOf { height(it) }.toFloat()

    /** Kept among the rows, so that the list stops scrolling once the row is at either end. */
    private fun moved(id: String): Float {
        val slot = slot(id)
        val room = rows.sumOf { height(it) } - slot - height(id)
        return (start + finger + scrolled - slot).coerceIn(-slot, room.coerceAtLeast(0f))
    }

    private fun target(): Int {
        val id = dragged ?: return -1
        val from = rows.indexOf(id)
        return if (from < 0) -1 else dropIndex(rows.map { height(it) }, from, moved(id))
    }

    /** How far from its slot a row shows: with the finger, or standing aside for the one that is. */
    fun shift(id: String): Float {
        val held = dragged ?: return 0f
        if (id == held) return moved(id)
        val from = rows.indexOf(held)
        val to = target()
        return when (rows.indexOf(id)) {
            in (from + 1)..to -> -height(held).toFloat()
            in to until from -> height(held).toFloat()
            else -> 0f
        }
    }

    /** How far to scroll now, for a row held near an edge of the view. */
    fun edgeStep(zone: Float, max: Float): Float {
        val id = dragged ?: return 0f
        val top = tops[id] ?: return 0f
        return edgeScroll(top - viewTop + moved(id), height(id), viewHeight, finger, zone, max)
    }

    /** Goes on what the rows scroll in. */
    fun view(): Modifier = Modifier.onGloballyPositioned {
        viewTop = it.positionInRoot().y
        viewHeight = it.size.height
    }

    /** Goes on each row. */
    fun row(id: String): Modifier = Modifier
        .onSizeChanged { measured(id, it.height) }
        // Before the layer, so that this is where the row would be without the drag.
        .onGloballyPositioned { tops[id] = it.positionInRoot().y }
        .zIndex(if (dragged == id) 1f else 0f)
        .graphicsLayer { translationY = shift(id) }
}

/** Scrolls while a row is held near the top or bottom, so that a long list can be reordered. */
@Composable
fun EdgeScroll(drag: RowDrag, scroll: ScrollableState) {
    val density = LocalDensity.current
    LaunchedEffect(drag, scroll, drag.dragged) {
        if (drag.dragged == null) return@LaunchedEffect
        val zone = with(density) { 72.dp.toPx() }
        val max = with(density) { 10.dp.toPx() }
        while (true) {
            withFrameNanos {}
            val step = drag.edgeStep(zone, max)
            if (step != 0f) drag.scrolledBy(scroll.scrollBy(step))
        }
    }
}
