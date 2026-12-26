package com.enzonic.home.ui

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.enzonic.home.model.Side
import kotlin.math.roundToInt

/** Room for the finger along the edge. */
val AlphabetWidth = 48.dp

/** The deepest the bend reaches into the screen. */
private val Depth = 60.dp

/** The slot above the letters that leads back to the favourites. */
const val StarMark = "\u2605"

val Side.onLeft: Boolean get() = this == Side.LEFT || this == Side.BOTH
val Side.onRight: Boolean get() = this == Side.RIGHT || this == Side.BOTH

/** What the edge shows, top to bottom. No letters means no bar, so no star either. */
fun barMarks(letters: List<String>, star: Boolean): List<String> = if (star && letters.isNotEmpty()) listOf(StarMark) + letters else letters

/**
 * The alphabet at the edge that bends away from the thumb. Shared by the list home and all apps.
 * [onLetter] runs each time the finger reaches another letter, [onRelease] when it lifts. [current] is the letter the
 * list shows now, or null.
 *
 * Fills the height it is given and draws over its neighbours, so place it after the content and against the edge of
 * [side]. [Side.BOTH] is for the caller to place two of these; a single one treats it as the right. With [present], a screen
 * reader steps over the marks that lead nowhere. With [onStar], a star sits above the letters and runs it instead of
 * [onLetter].
 */
@Composable
fun AlphabetBar(
    letters: List<String>,
    current: String?,
    onLetter: (String) -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier,
    side: Side = Side.RIGHT,
    wave: Boolean = true,
    haptics: Boolean = true,
    onDoubleTap: (() -> Unit)? = null,
    color: Color = LocalContentColor.current,
    speed: Float = 1f,
    present: Set<String>? = null,
    onStar: (() -> Unit)? = null,
) {
    if (letters.isEmpty()) return
    val marks = remember(letters, onStar != null) { barMarks(letters, onStar != null) }
    val left = side == Side.LEFT
    BoxWithConstraints(modifier.width(AlphabetWidth)) {
        val density = LocalDensity.current
        val view = LocalView.current
        // Placed from its own zero: the touch area is only the letters, so the rest of the edge stays free for the home swipes.
        val whole = AlphabetBend.fit(marks.size, constraints.maxHeight.toFloat(), with(density) { 22.dp.toPx() })
        val bend = AlphabetBend(marks.size, 0f, whole.pitch)

        var finger by remember { mutableFloatStateOf(0f) }
        var held by remember { mutableStateOf(false) }
        var under by remember { mutableIntStateOf(0) }
        val amount = remember { Animatable(0f) }
        LaunchedEffect(held, speed) {
            val millis = ((if (held) 140 else 220) * speed).roundToInt()
            amount.animateTo(if (held) 1f else 0f, if (millis > 0) tween(millis) else snap())
        }

        val measurer = rememberTextMeasurer()
        // The app's own face, sized from the slots so that large fonts don't make letters run into each other.
        val face = MaterialTheme.typography.bodyLarge.copy(lineHeight = TextUnit.Unspecified, letterSpacing = 0.sp)
        val small = remember(marks, bend.pitch, density, face) {
            val style = with(density) { face.copy(fontSize = (bend.pitch * 0.75f).toSp(), fontWeight = FontWeight.Medium) }
            marks.map { measurer.measure(it, style) }
        }
        val large = remember(marks, density, face) {
            val style = with(density) { face.copy(fontSize = 40.dp.toSp(), fontWeight = FontWeight.Light) }
            marks.map { measurer.measure(it, style) }
        }
        val accent = MaterialTheme.colorScheme.primary
        val disc = MaterialTheme.colorScheme.surface
        val onDisc = MaterialTheme.colorScheme.onSurface

        val pick by rememberUpdatedState(onLetter)
        val release by rememberUpdatedState(onRelease)
        val twice by rememberUpdatedState(onDoubleTap)
        val favourites by rememberUpdatedState(onStar)

        fun choose(mark: String) {
            if (mark == StarMark) favourites?.invoke() else pick(mark)
        }

        fun reach(y: Float) {
            finger = y.coerceIn(0f, bend.height)
            val index = bend.indexAt(y)
            if (held && index == under) return
            under = index
            held = true
            if (haptics) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            choose(marks[index])
        }

        Box(
            Modifier
                .offset { IntOffset(0, whole.top.roundToInt()) }
                .width(AlphabetWidth)
                .height(with(density) { bend.height.toDp() })
                .systemGestureExclusion()
                .clearAndSetSemantics {
                    contentDescription = "Alphabet"
                    stateDescription = current ?: if (onStar != null) "Favourites" else "No letter chosen"
                    val at = marks.indexOf(current).coerceAtLeast(0)
                    val steps = (marks.size - 2).coerceAtLeast(0)
                    progressBarRangeInfo = ProgressBarRangeInfo(at.toFloat(), 0f..marks.lastIndex.toFloat(), steps)
                    setProgress { value ->
                        var to = value.roundToInt().coerceIn(0, marks.lastIndex)
                        val step = if (to < at) -1 else 1
                        while (present != null && to in marks.indices && marks[to] != StarMark && marks[to] !in present) to += step
                        if (to !in marks.indices) return@setProgress false
                        choose(marks[to])
                        release()
                        true
                    }
                    customActions = buildList {
                        if (onStar != null) add(CustomAccessibilityAction("Show favourites") { favourites?.invoke(); true })
                        if (onDoubleTap != null) add(CustomAccessibilityAction("Run the double tap action") { twice?.invoke(); true })
                    }
                }
                .pointerInput(marks, bend.pitch, haptics) {
                    var tapped = 0L
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        var second = twice != null && down.uptimeMillis - tapped < viewConfiguration.doubleTapTimeoutMillis
                        tapped = 0L
                        if (!second) reach(down.position.y)
                        // Also when the gesture is cut off, or the bend would stay out.
                        try {
                            while (true) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                // Taken by a home gesture that looks first.
                                if (change.isConsumed) break
                                change.consume()
                                // A slide right after a tap is a slide, not the second half of a double tap.
                                if (second && (change.position - down.position).getDistance() > viewConfiguration.touchSlop) second = false
                                if (!change.pressed) {
                                    val short = change.uptimeMillis - down.uptimeMillis < 250
                                    if (second && short) twice?.invoke() else if (short) tapped = change.uptimeMillis
                                    break
                                }
                                if (!second) reach(change.position.y)
                            }
                        } finally {
                            held = false
                        }
                        if (!second) release()
                    }
                },
        ) {
            Canvas(Modifier.width(AlphabetWidth).height(with(density) { bend.height.toDp() })) {
                val moving = amount.value
                val bent = if (wave) moving else 0f
                val smallest = 11.dp.toPx()
                val rest = if (left) 16.dp.toPx() else size.width - 16.dp.toPx()
                val inward = if (left) 1f else -1f
                val chosen = if (held) under else marks.indexOf(current)
                for (i in marks.indices) {
                    if (i != chosen && !bend.isWritten(i, smallest, finger, bent)) continue
                    val at = Offset(rest + inward * bend.out(i, finger, bent) * Depth.toPx(), bend.y(i, finger, bent))
                    letter(small[i], at, bend.scale(i, finger, bent), if (i == chosen) accent else color)
                }
                if (moving > 0f && under in marks.indices) {
                    val at = Offset(rest + inward * (Depth.toPx() + 56.dp.toPx()), finger.coerceAtLeast(32.dp.toPx() - whole.top).coerceAtMost(size.height))
                    drawCircle(disc, 32.dp.toPx(), at, alpha = moving * 0.96f)
                    letter(large[under], at, 1f, onDisc.copy(alpha = moving))
                }
            }
        }
    }
}

private fun DrawScope.letter(text: TextLayoutResult, centre: Offset, size: Float, color: Color) {
    scale(size, centre) {
        drawText(text, color, Offset(centre.x - text.size.width / 2f, centre.y - text.size.height / 2f))
    }
}
