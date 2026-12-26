package com.enzonic.home.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** The way to one row of a page that is about to open. [stops] are the titles to look for, best first. */
class Jump(private val stops: List<String>) {
    internal class Spot(val title: String, val section: Boolean) {
        val view = BringIntoViewRequester()
        var size = IntSize.Zero
    }

    private val spots = mutableListOf<Spot>()
    internal var lit by mutableStateOf<Spot?>(null)
        private set

    internal fun leadsTo(title: String) = title in stops

    internal fun add(spot: Spot) {
        spots += spot
    }

    internal fun remove(spot: Spot) {
        spots -= spot
    }

    /** Scrolls to the row, with [room] pixels around it, and lights it up for a moment. */
    suspend fun run(room: Float) {
        // Some rows only come once their settings are read.
        withTimeoutOrNull(500) {
            do withFrameNanos { } while (best(stops.take(1)) == null)
        }
        // A row that isn't there leads to the one that decides about it.
        val spot = best(stops) ?: return
        suspend fun show() = spot.view.bringIntoView(Rect(0f, -room, spot.size.width.toFloat(), spot.size.height + room))
        show()
        lit = spot
        try {
            // Rows above it may still come in, such as icon packs, and push it away.
            repeat(4) {
                delay(150)
                show()
            }
            delay(1000)
        } finally {
            lit = null
        }
        // Time to fade before the page forgets the way.
        delay(FADE.toLong())
    }

    /** A row can be named after its section, and then the row is meant. */
    private fun best(titles: List<String>) =
        titles.firstNotNullOfOrNull { title -> spots.filter { it.title == title && it.size != IntSize.Zero }.minByOrNull { it.section } }

    internal companion object {
        const val FADE = 400
    }
}

val LocalJump = compositionLocalOf<Jump?> { null }

/** Lets a [Jump] find the row or section called [title]. */
@Composable
fun Modifier.landing(title: String, section: Boolean = false): Modifier {
    val jump = LocalJump.current?.takeIf { it.leadsTo(title) } ?: return this
    val spot = remember(jump, title, section) { Jump.Spot(title, section) }
    DisposableEffect(spot) {
        jump.add(spot)
        onDispose { jump.remove(spot) }
    }
    val light by animateFloatAsState(if (jump.lit === spot) 0.16f else 0f, tween(Jump.FADE), label = "found")
    val color = MaterialTheme.colorScheme.primary
    return bringIntoViewRequester(spot.view).onSizeChanged { spot.size = it }.drawBehind { drawRect(color, alpha = light) }
}

/** How much of the page to show around the row. */
@Composable
fun jumpRoom(): Float = with(LocalDensity.current) { 96.dp.toPx() }
