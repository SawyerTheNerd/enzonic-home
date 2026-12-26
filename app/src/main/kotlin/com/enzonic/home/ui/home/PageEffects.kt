package com.enzonic.home.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.enzonic.home.model.Indicator
import com.enzonic.home.model.PageEffect
import kotlin.math.min

/** How the page at [index] of [pager] moves while swiping. Used by home pages, the dock and all apps. */
fun Modifier.pageEffect(effect: PageEffect, pager: PagerState, index: Int): Modifier =
    if (effect == PageEffect.SLIDE) this else graphicsLayer {
        // Read here, so a swipe only redraws.
        val t = pageTransform(effect, pager.currentPage - index + pager.currentPageOffsetFraction)
        alpha = t.alpha
        scaleX = t.scale
        scaleY = t.scale
        rotationY = t.rotationY
        rotationZ = t.rotationZ
        translationX = t.shiftX * size.width
        transformOrigin = TransformOrigin(t.pivotX, t.pivotY)
        cameraDistance = 16f * density
    }

/** Which page is showing, out of [count]. A [current] outside the pages, such as the feed, lights none of them. */
@Composable
fun PageMarks(style: Indicator, count: Int, current: Int, color: Color, modifier: Modifier = Modifier) {
    if (count < 2) {
        Box(modifier)
        return
    }
    val faint = color.copy(alpha = 0.4f)
    val strong = color.copy(alpha = 0.95f)
    when (style) {
        Indicator.NONE -> Box(modifier)
        Indicator.NUMBER -> Text(
            if (current in 0 until count) "${current + 1} / $count" else "$count pages",
            modifier,
            color = strong,
            style = MaterialTheme.typography.labelLarge,
        )
        // The width shrinks when there are more pages than fit, and the dots move closer.
        Indicator.DOTS -> Canvas(modifier.width(14.dp * count).height(8.dp)) {
            val step = size.width / count
            val radius = min(3.dp.toPx(), step * 0.35f)
            repeat(count) { i -> drawCircle(if (i == current) strong else faint, radius, Offset(step * (i + 0.5f), size.height / 2f)) }
        }
        Indicator.LINE -> Canvas(modifier.width(96.dp).height(3.dp)) {
            val round = CornerRadius(size.height / 2f)
            drawRoundRect(faint, cornerRadius = round)
            if (current in 0 until count) {
                val part = size.width / count
                drawRoundRect(strong, Offset(part * current, 0f), Size(part, size.height), round)
            }
        }
    }
}
