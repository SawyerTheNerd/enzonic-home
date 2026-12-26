package com.enzonic.home.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.Graph
import com.enzonic.home.model.AppItem
import com.enzonic.home.model.BadgeColour
import com.enzonic.home.model.BadgeLook
import com.enzonic.home.model.BadgeStyle
import com.enzonic.home.model.Corner
import com.enzonic.home.model.FolderItem
import com.enzonic.home.model.Item
import com.enzonic.home.model.StyleId
import com.enzonic.home.ui.theme.Ink
import com.enzonic.home.ui.theme.LocalLook

/** The main colour of an item's icon. Null until the icon has been drawn. */
@Composable
private fun appColour(graph: Graph, item: Item): Int? {
    val key = when (item) {
        is AppItem -> item.app
        is FolderItem -> (item.items.firstOrNull() as? AppItem)?.app
        else -> null
    } ?: return null
    val app = graph.apps.findSamePackage(key) ?: return null
    val look = LocalLook.current.icons
    val version by graph.icons.version.collectAsStateWithLifecycle()
    // Looked up once per change: an icon with no colour of its own isn't remembered, and would be read again every time.
    val known = remember(app.key, look, version) { graph.icons.dominantColour(app.key, look) }
    return produceState(known, app, look, version) {
        value = graph.icons.loadDominantColour(app, look)
    }.value
}

private val Red = Color(0xFFC62828)

/** The notification mark on an icon. */
@Composable
fun BoxScope.ItemBadge(graph: Graph, item: Item, count: Int, size: Dp) {
    val look = LocalLook.current.choice.badges
    if (!look.show || count <= 0) return
    val colour = if (look.colour == BadgeColour.APP) appColour(graph, item) else null
    // The corners are the ones on the glass: they don't swap in right-to-left languages.
    val (corner, x, y) = when (look.corner) {
        Corner.TOP_RIGHT -> Triple(AbsoluteAlignment.TopRight, 1, -1)
        Corner.TOP_LEFT -> Triple(AbsoluteAlignment.TopLeft, -1, -1)
        Corner.BOTTOM_RIGHT -> Triple(AbsoluteAlignment.BottomRight, 1, 1)
        Corner.BOTTOM_LEFT -> Triple(AbsoluteAlignment.BottomLeft, -1, 1)
    }
    // A dot sits on the icon's edge; a number hangs out further.
    val out = if (look.style == BadgeStyle.DOT) size * 0.02f else 5.dp * look.scale
    Mark(count, look, colour, Modifier.align(corner).absoluteOffset(out * x, out * y))
}

/** Unread notifications for an app, or for everything in a folder. Zero when marks are switched off. */
@Composable
fun unread(graph: Graph, item: Item): Int {
    if (!LocalLook.current.choice.badges.show) return 0
    val counts by graph.notifications.counts.collectAsStateWithLifecycle()
    return when (item) {
        is AppItem -> unreadTotal(listOf(item), counts)
        is FolderItem -> unreadTotal(rememberShown(graph, item.items), counts)
        else -> 0
    }
}

@Composable
fun Badge(count: Int, modifier: Modifier = Modifier) {
    if (count > 0) Mark(count, LocalLook.current.choice.badges, null, modifier)
}

@Composable
private fun Mark(count: Int, look: BadgeLook, appColour: Int?, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    // The schemes keep the colour of marks as the third one, seen on light and dark; the phone's own colours lead with the first.
    val own = LocalLook.current.choice.style == StyleId.MATERIAL_YOU
    val accent = if (own) scheme.primary else scheme.tertiary
    val onAccent = if (own) scheme.onPrimary else scheme.onTertiary
    val fill = when {
        look.colour == BadgeColour.RED -> Red
        look.colour == BadgeColour.APP && appColour != null -> Color(appColour)
        else -> accent
    }
    val words = when {
        look.colour == BadgeColour.RED -> Color.White
        look.colour == BadgeColour.APP && appColour != null -> if (whiteReadsOn(appColour)) Color.White else Ink
        else -> onAccent
    }
    // A mark in the icon's own colour needs an edge to stand apart from it.
    val edge = if (look.colour == BadgeColour.APP) Modifier.border(1.5.dp, scheme.surface, CircleShape) else Modifier
    // The count is already part of the icon's description.
    val quiet = modifier.clearAndSetSemantics {}
    if (look.style == BadgeStyle.DOT) {
        Box(quiet.size(11.dp * look.scale).clip(CircleShape).background(fill).then(edge))
        return
    }
    Box(
        quiet.defaultMinSize(18.dp * look.scale, 18.dp * look.scale).clip(CircleShape).background(fill).then(edge)
            .padding(horizontal = 4.dp * look.scale),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            badgeText(count),
            color = words,
            fontSize = 10.sp * look.scale,
            lineHeight = 12.sp * look.scale,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}
