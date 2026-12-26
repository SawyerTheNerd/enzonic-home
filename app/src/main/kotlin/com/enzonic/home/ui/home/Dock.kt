package com.enzonic.home.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.model.Indicator
import com.enzonic.home.model.Item
import com.enzonic.home.model.Layout
import com.enzonic.home.model.PanelItem
import com.enzonic.home.model.PlateShape
import com.enzonic.home.model.StackItem
import com.enzonic.home.model.WidgetItem
import com.enzonic.home.model.isIcon
import com.enzonic.home.ui.theme.LocalLook
import kotlinx.coroutines.delay

/** Virtual rounds of an endless dock: more than anyone swipes through. */
private const val ROUNDS = 2_000

/** One row of the widget above the dock. Not a page's row: how tall those are depends on how much the dock leaves them. */
internal val WIDGET_ROW = 88.dp

/**
 * What stays put while pages turn: a widget, at most [widgetRoom] tall, above a row of icons. [vertical] stands the icons
 * at the side, for a phone held sideways, where there is no room for the widget.
 */
@Composable
fun Dock(state: HomeState, items: List<Item>, modifier: Modifier = Modifier, vertical: Boolean = false, widgetRoom: Dp = 0.dp) {
    // The saved one, not the preview of a drag: a dock that grew under the finger would move the pages it is over.
    val layout by state.graph.layout.state.collectAsStateWithLifecycle()
    if (vertical) return DockIcons(state, layout, items, modifier, vertical = true)
    Column(modifier.fillMaxWidth()) {
        layout.dockWidget?.let {
            DockWidget(state, it, Modifier.fillMaxWidth().height((WIDGET_ROW * layout.dockWidgetRows).coerceAtMost(widgetRoom)))
        }
        DockIcons(state, layout, items, Modifier, vertical = false)
    }
}

/** The widget, panel or stack above the icons. */
@Composable
private fun DockWidget(state: HomeState, item: Item, modifier: Modifier) {
    val drag = state.drag
    DisposableEffect(Unit) { onDispose { drag.dockWidgetBounds = Rect.Zero } }
    val held = drag.active && drag.item?.id == item.id
    // Android updates only the view made last for a widget. The one here goes while a page shows it, to be made anew after.
    val onPage = drag.preview?.pages.orEmpty().any { page -> page.items.any { it.item.id == item.id } }
    Box(
        modifier.padding(horizontal = 12.dp)
            .onGloballyPositioned { drag.dockWidgetBounds = Rect(it.positionInRoot(), it.size.toSize()) },
    ) {
        // Another widget can take the place of this one without the dock going away.
        if (!onPage) key(item.id) {
            Box(Modifier.fillMaxSize().alpha(if (held) 0.25f else 1f)) {
                WideCell(state, item, Modifier.fillMaxSize())
            }
        }
        if (drag.mergeTarget == item.id) TakesIt()
    }
}

/** A widget, a panel or a stack of them, where it isn't on a page. */
@Composable
internal fun WideCell(state: HomeState, item: Item, modifier: Modifier) = when (item) {
    is WidgetItem -> WidgetCell(state, item, modifier)
    is PanelItem -> PanelCell(state, item, modifier)
    is StackItem -> StackCell(state, item, modifier)
    else -> Unit
}

/** The frame and tint of a place that will take the widget in the hand. */
@Composable
internal fun BoxScope.TakesIt() {
    val corner = MaterialTheme.shapes.large
    val colour = MaterialTheme.colorScheme.primary
    Box(
        Modifier.matchParentSize().padding(4.dp).background(colour.copy(alpha = 0.25f), corner)
            .border(BorderStroke(3.dp, colour), corner),
    )
}

/** The icons, on their plate. */
@Composable
private fun DockIcons(state: HomeState, layout: Layout, items: List<Item>, modifier: Modifier, vertical: Boolean) {
    val look = LocalLook.current
    val dragging = state.drag.active
    if (items.isEmpty() && !dragging) return
    val dock = look.choice.dock
    val columns = layout.dockColumns
    val dragged = state.drag.item
    val others = layout.dock.count { it.id != dragged?.id }
    val pages = dockPageCount(items.size, others, columns, layout.dockPages, dragging && dragged?.isIcon == true)

    val plate = dockPlate(dock.background, look.spec.id)
    val surface = MaterialTheme.colorScheme.surfaceContainer
    // Names take the surface's colour only once the plate hides enough of the wallpaper to read against.
    val onPlate = MaterialTheme.colorScheme.onSurface.takeIf { plate != PlateShape.NONE && dock.opacity >= 0.5f }
    val shape = when (plate) {
        PlateShape.CARD -> MaterialTheme.shapes.large
        PlateShape.PILL -> CircleShape
        else -> RectangleShape
    }
    val floating = plate == PlateShape.CARD || plate == PlateShape.PILL

    val style = look.iconLabelStyle(MaterialTheme.typography.labelMedium, onPlate)
    val line = with(LocalDensity.current) { style.lineHeight.toDp() }
    val lines = look.choice.labels.lines
    val textOnly = look.spec.textOnly
    val labels = dock.labels && !textOnly
    val label = if (labels) line * lines + 5.dp else 0.dp
    val wanted = look.iconSize * dock.iconScale

    SideEffect { state.drag.dockPages = pages }
    DisposableEffect(Unit) { onDispose { state.drag.dockBounds = Rect.Zero } }

    // The plate's margins run along the dock. At the side it is only as wide as an icon, so they go above and below.
    val margin = if (floating) 12.dp else 0.dp
    val thin = if (floating) 4.dp else 0.dp
    val inset = if (plate == PlateShape.PILL) 16.dp else if (floating) 4.dp else 12.dp
    Box(
        modifier.then(if (vertical) Modifier.fillMaxHeight() else Modifier.fillMaxWidth())
            .padding(if (vertical) thin else margin, if (vertical) margin else thin)
            .then(if (plate == PlateShape.NONE) Modifier else Modifier.background(surface.copy(alpha = dock.opacity), shape))
            .padding(if (vertical) 0.dp else inset, if (vertical) inset else 0.dp),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val endless = dock.endless && pages > 1
            key(endless, pages) {
                val count = if (endless) pages * ROUNDS else pages
                val first = (if (endless) pages * (ROUNDS / 2) else 0) + state.drag.dockPage.coerceIn(0, pages - 1)
                val pager = rememberPagerState(first) { count }
                FollowDrag(state, pager, pages)
                val area = Modifier.onGloballyPositioned { state.drag.dockBounds = Rect(it.positionInRoot(), it.size.toSize()) }
                BoxWithConstraints(if (vertical) Modifier.weight(1f) else Modifier.fillMaxWidth()) {
                    // Icons shrink where this many of the chosen size would not fit, and the dock's thickness follows them.
                    val slot = (if (vertical) maxHeight else maxWidth) / columns
                    // At the side the names share the slot's height with the icon, so a short screen may have no room.
                    val named = if (vertical) labelLines(slot.value, line.value, lines) else lines
                    val size = fitIcon(
                        wanted.value,
                        if (vertical) maxWidth.value else slot.value,
                        if (vertical) slot.value else Float.MAX_VALUE,
                        if (!vertical) label.value else if (labels && named > 0) (line * named + 5.dp).value else 0f,
                    ).dp
                    val page: @Composable (Int) -> Unit = { index ->
                        val from = (index % pages) * columns
                        val shown = items.subList(from.coerceAtMost(items.size), (from + columns).coerceAtMost(items.size))
                        val effect = if (vertical) Modifier else Modifier.pageEffect(look.choice.pages.effect, pager, index)
                        DockPage(state, shown, vertical, effect) { item ->
                            if (textOnly) {
                                TextCell(state, item, inDock = true, onPlate = onPlate)
                            } else {
                                // The whole slot takes the touch, however small the icon.
                                IconCell(
                                    state, item, Modifier.fillMaxSize(), label = labels && named > 0,
                                    labelStyle = style, size = size, lines = named.coerceAtLeast(1),
                                )
                            }
                        }
                    }
                    val scroll = dragged == null && pages > 1
                    if (vertical) {
                        val across = if (textOnly) 96.dp else size + if (labels) 40.dp else 24.dp
                        VerticalPager(pager, area.width(across).fillMaxHeight(), userScrollEnabled = scroll) { page(it) }
                    } else {
                        val height = if (textOnly) maxOf(56.dp, line + 16.dp) else size + 24.dp + label
                        HorizontalPager(pager, area.fillMaxWidth().height(height), userScrollEnabled = scroll) { page(it) }
                    }
                }
                // Room is kept whenever there can be a second page, so the grid doesn't shift when a drag brings one.
                if (layout.dockPages > 1) {
                    val marks = look.choice.pages.indicator
                    // A number is taller than dots or a line, and more so with large text.
                    val number = with(LocalDensity.current) { MaterialTheme.typography.labelLarge.lineHeight.toDp() }
                    Box(Modifier.height(if (marks == Indicator.NUMBER) number else 12.dp), contentAlignment = Alignment.Center) {
                        if (pages > 1) {
                            PageMarks(marks, pages, pager.currentPage % pages, onPlate ?: look.onBackdrop)
                        }
                    }
                }
            }
        }
        val coming = dragged?.takeIf { dragging && !it.isIcon && layout.dockWidget == null }
        if (coming != null && state.drag.preview?.dockWidget?.id == coming.id) TakesIt()
    }
}

/** Tells the drag which page shows, and turns pages while the dragged icon rests at an end of the dock. */
@Composable
private fun FollowDrag(state: HomeState, pager: PagerState, pages: Int) {
    LaunchedEffect(pager.currentPage) {
        state.drag.dockPage = pager.currentPage % pages
        state.drag.pageChanged()
    }
    val edge = state.drag.dockEdge
    val still = LocalLook.current.choice.motion.speed <= 0f
    LaunchedEffect(edge) {
        if (edge == 0) return@LaunchedEffect
        while (true) {
            delay(650)
            val next = (pager.currentPage + edge).coerceIn(0, pager.pageCount - 1)
            if (still) pager.scrollToPage(next) else pager.animateScrollToPage(next)
        }
    }
}

/** One page of the dock, its icons spread evenly. */
@Composable
private fun DockPage(state: HomeState, items: List<Item>, vertical: Boolean, modifier: Modifier, cell: @Composable (Item) -> Unit) {
    fun faded(item: Item): Modifier = Modifier.alpha(if (state.drag.active && state.drag.item?.id == item.id) 0.25f else 1f)
    if (vertical) {
        Column(modifier.fillMaxSize()) {
            for (item in items) key(item.id) {
                Box(faded(item).weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { cell(item) }
            }
        }
    } else {
        Row(modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            for (item in items) key(item.id) {
                Box(faded(item).weight(1f), contentAlignment = Alignment.Center) { cell(item) }
            }
        }
    }
}
