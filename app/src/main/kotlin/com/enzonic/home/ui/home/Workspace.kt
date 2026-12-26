package com.enzonic.home.ui.home

import android.content.ComponentName
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.zIndex
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.focus.covers
import com.enzonic.home.model.AppKey
import com.enzonic.home.model.FolderItem
import com.enzonic.home.model.IconItem
import com.enzonic.home.model.Item
import com.enzonic.home.model.Layout
import com.enzonic.home.model.LayoutOps
import com.enzonic.home.model.Page
import com.enzonic.home.model.PanelItem
import com.enzonic.home.model.PanelKind
import com.enzonic.home.model.Placed
import com.enzonic.home.model.StackItem
import com.enzonic.home.model.WidgetItem
import com.enzonic.home.model.isIcon
import com.enzonic.home.ui.feed.PanelContent
import com.enzonic.home.ui.onHold
import com.enzonic.home.ui.theme.LocalLook
import com.enzonic.home.widgets.HostedWidgetView
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** One home page. Items glide to new cells when the page changes under them. */
@Composable
fun PageGrid(state: HomeState, page: Page, columns: Int, rows: Int, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val cellW = constraints.maxWidth.toFloat() / columns
        val cellH = constraints.maxHeight.toFloat() / rows
        val density = LocalDensity.current

        PageBackground(state)
        for (p in page.items) key(p.item.id) {
            val target = IntOffset((p.x * cellW).roundToInt(), (p.y * cellH).roundToInt())
            // The motion speed multiplies how long a glide takes, and a spring's length goes with one over the root of its stiffness.
            val speed = LocalLook.current.choice.motion.speed
            val glide = if (speed <= 0f) snap<IntOffset>() else spring(stiffness = 600f / (speed * speed))
            val at by animateIntOffsetAsState(target, glide, label = "cell")
            val resizing = state.resizing == p.item.id
            val dragged = state.drag.active && state.drag.item?.id == p.item.id
            Box(
                Modifier.zIndex(if (resizing) 1f else 0f).offset { at }
                    .size(with(density) { (p.w * cellW).toDp() }, with(density) { (p.h * cellH).toDp() }),
                contentAlignment = Alignment.Center,
            ) {
                if (dragged && state.drag.preview != null) {
                    val corner = MaterialTheme.shapes.large
                    Box(Modifier.fillMaxSize().padding(6.dp).border(BorderStroke(2.dp, LocalLook.current.onBackdrop.copy(alpha = 0.5f)), corner))
                }
                Box(Modifier.fillMaxSize().alpha(if (dragged) 0f else 1f)) { ItemView(state, p) }
                // Icons grow to say they will take what is held; a widget gets a frame and a tint.
                if (!p.item.isIcon && state.drag.mergeTarget == p.item.id) TakesIt()
                if (resizing) ResizeFrame(state, p, cellW, cellH)
            }
        }
    }
}

/** The empty parts of a page: long press for the home menu, double tap for the chosen action. */
@Composable
fun PageBackground(state: HomeState) {
    Box(
        Modifier.fillMaxSize()
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction("Home options") { state.overlay = Overlay.HomeMenu; true },
                    CustomAccessibilityAction("All apps") { state.openDrawer(); true },
                    CustomAccessibilityAction("Search") { state.overlay = Overlay.Search; true },
                )
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onLongPress = { state.overlay = Overlay.HomeMenu },
                    onDoubleTap = { state.perform(state.graph.appearance.value.gestures.doubleTap) },
                    onTap = { state.resizing = null },
                )
            },
    )
}

@Composable
fun ItemView(state: HomeState, placed: Placed) {
    when (val item = placed.item) {
        is IconItem, is FolderItem -> GridIcon(state, item)
        is WidgetItem -> WidgetCell(state, item, Modifier.fillMaxSize())
        is PanelItem -> PanelCell(state, item, Modifier.fillMaxSize())
        is StackItem -> StackCell(state, item, Modifier.fillMaxSize())
    }
}

/** An icon on the grid, in the user's label style, made smaller where a dense grid has no room for it. */
@Composable
private fun GridIcon(state: HomeState, item: Item) {
    val look = LocalLook.current
    val labels = look.choice.labels
    val style = look.iconLabelStyle(MaterialTheme.typography.labelMedium)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val line = with(LocalDensity.current) { style.lineHeight.toDp() }
        // A low cell (many rows, large text) takes fewer lines, then none, so names don't run into the next row.
        val lines = if (look.labels) labelLines(maxHeight.value, line.value, labels.lines) else 0
        val text = if (lines > 0) line * lines + 5.dp else 0.dp
        val size = fitIcon(look.iconSize.value, maxWidth.value, maxHeight.value, text.value)
        IconCell(state, item, Modifier.fillMaxSize(), label = lines > 0, labelStyle = style, size = size.dp, lines = lines.coerceAtLeast(1))
    }
}

/** What a screen reader can do with a widget or panel, in place of holding and dragging it. */
@Composable
private fun Modifier.cellSemantics(
    state: HomeState,
    held: Item,
    name: String,
    bounds: BoundsHolder,
    extra: List<CustomAccessibilityAction>,
): Modifier {
    // A text page has no grid to move around on.
    val textOnly = LocalLook.current.spec.textOnly
    return semantics {
        contentDescription = name
        onLongClick("Options") {
            state.drag.arm(held, bounds.rect, true)
            true
        }
        customActions = extra + if (textOnly) emptyList() else state.moveActions(held.id, resizable = true)
    }
}

@Composable
fun WidgetCell(
    state: HomeState,
    item: WidgetItem,
    modifier: Modifier = Modifier,
    held: Item = item,
    actions: List<CustomAccessibilityAction> = emptyList(),
    wantsDrag: (Int) -> Boolean = { false },
) {
    val bounds = remember { BoundsHolder() }
    val context = LocalContext.current
    val host = state.graph.widgets
    // Asking again on each start picks up a widget app that was updated or removed meanwhile.
    val info = remember(item.widgetId, state.homePresses) { item.widgetId?.let(host::info) }
    var attempt by remember { mutableIntStateOf(0) }
    val focus by state.graph.focus.config.state.collectAsStateWithLifecycle()
    // The bound widget knows its profile, which older items don't.
    val owner = remember(item.provider, item.user, info) {
        val pkg = info?.provider?.packageName ?: ComponentName.unflattenFromString(item.provider)?.packageName
        pkg?.let { AppKey(it, "", info?.let { bound -> state.graph.apps.serial(bound.profile) } ?: item.user) }
    }
    BoxWithConstraints(
        modifier.padding(4.dp).then(bounds.modifier)
            .cellSemantics(state, held, "${item.label} widget", bounds, actions)
            .onHold { state.drag.arm(held, bounds.rect, true) },
    ) {
        // A widget shows what is in its app and opens it, so a locked app's is never made.
        if (owner != null && focus.locked.covers(owner)) {
            WidgetNote(item.label, "This app is locked. Tap to open it") {
                state.open(state.graph.apps.findSamePackage(owner)?.key ?: owner)
            }
            return@BoxWithConstraints
        }
        val view = remember(item.widgetId, info != null, attempt) {
            if (info == null || item.widgetId == null) null
            else runCatching { host.createView(context, item.widgetId, info) }.getOrNull()
        }
        val failed = info != null && (view == null || (view as? HostedWidgetView)?.failed == true)
        if (view != null && !failed) {
            val w = maxWidth.value
            val h = maxHeight.value
            key(view) {
                AndroidView(
                    { view.also { (it.parent as? android.view.ViewGroup)?.removeView(it) } },
                    Modifier.fillMaxSize().clip(MaterialTheme.shapes.large),
                )
            }
            LaunchedEffect(view, w, h) { host.setSize(view, w, h) }
            SideEffect { (view as? HostedWidgetView)?.wantsDrag = wantsDrag }
        } else if (failed) {
            WidgetNote(item.label, "This widget didn't load. Tap to try again") { attempt++ }
        } else {
            WidgetPlaceholder(state, item)
        }
    }
}

/** One widget at a time; swiping up or down brings the next, which leaves sideways swipes to the home pages. */
@Composable
fun StackCell(state: HomeState, item: StackItem, modifier: Modifier = Modifier) {
    val pager = rememberPagerState { item.items.size }
    val scope = rememberCoroutineScope()
    val still = LocalLook.current.choice.motion.speed <= 0f
    // One just added goes to the end, where nobody would see it arrive.
    val added = state.widgets.stacked
    LaunchedEffect(added, item.items) {
        val at = item.items.indexOfFirst { it.id == added }
        if (at < 0) return@LaunchedEffect
        pager.scrollToPage(at)
        state.widgets.stacked = null
    }
    fun turn(by: Int): Boolean {
        val next = (pager.currentPage + by + item.items.size) % item.items.size
        scope.launch { if (still) pager.scrollToPage(next) else pager.animateScrollToPage(next) }
        return true
    }
    val actions = listOf(
        CustomAccessibilityAction("Next widget") { turn(1) },
        CustomAccessibilityAction("Previous widget") { turn(-1) },
        CustomAccessibilityAction("Edit stack") {
            state.widgets.editingStack = item.id
            true
        },
    )
    Box(modifier) {
        VerticalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1, key = { item.items[it].id }) { i ->
            when (val inside = item.items[i]) {
                is WidgetItem -> WidgetCell(state, inside, Modifier.fillMaxSize(), held = item, actions = actions) { way ->
                    if (way > 0) pager.canScrollForward else pager.canScrollBackward
                }
                is PanelItem -> PanelCell(state, inside, Modifier.fillMaxSize(), held = item, actions = actions)
            }
        }
        Column(Modifier.align(Alignment.CenterEnd).padding(end = 6.dp)) {
            repeat(item.items.size) { i ->
                Box(
                    Modifier.padding(vertical = 2.dp).size(4.dp).clip(CircleShape)
                        .background(LocalLook.current.onBackdrop.copy(alpha = if (i == pager.currentPage) 0.9f else 0.35f)),
                )
            }
        }
    }
    if (state.widgets.editingStack == item.id) {
        val presses = remember { state.homePresses }
        LaunchedEffect(state.homePresses) { if (state.homePresses != presses) state.widgets.editingStack = null }
        DisposableEffect(Unit) { onDispose { if (state.widgets.editingStack == item.id) state.widgets.editingStack = null } }
        StackEditor(state, item)
    }
}

/** A widget that isn't on this phone yet: restored from another one, or its app is gone. */
@Composable
private fun WidgetPlaceholder(state: HomeState, item: WidgetItem) {
    val host = state.graph.widgets
    val provider = remember(item.provider, state.homePresses) { host.provider(item) }
    val text = if (provider != null) "Tap to set up on this phone" else "The app for this widget isn't installed"
    WidgetNote(item.label, text) {
        if (provider != null) state.widgets.start(provider, item) else state.show(Snack("Install ${item.label} to use this widget"))
    }
}

/** A plain card in a widget's place that says what is wrong with it. */
@Composable
private fun WidgetNote(title: String, text: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxSize(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.9f),
    ) {
        Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.Center) {
            val centred = Modifier.align(Alignment.CenterHorizontally)
            Text(title, centred, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
            Text(
                text,
                Modifier.align(Alignment.CenterHorizontally),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Panels that look right without a card behind them. */
private val bare = setOf(PanelKind.CLOCK, PanelKind.SEARCH)

/** How far in a panel's content starts when it has no card. */
internal val PanelInset = 14.dp

private val CellGap = 6.dp

@Composable
fun PanelCell(
    state: HomeState,
    item: PanelItem,
    modifier: Modifier = Modifier,
    held: Item = item,
    actions: List<CustomAccessibilityAction> = emptyList(),
) {
    val look = LocalLook.current
    val bounds = remember { BoundsHolder() }
    Box(
        modifier.padding(CellGap).then(bounds.modifier)
            .cellSemantics(state, held, item.kind.title, bounds, actions)
            .onHold { state.drag.arm(held, bounds.rect, true) },
    ) {
        if (look.spec.cards && item.kind !in bare) {
            Surface(
                Modifier.fillMaxSize(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f),
            ) { PanelContent(item.kind, state, Modifier.fillMaxSize().padding(14.dp)) }
        } else {
            CompositionLocalProvider(LocalContentColor provides look.onBackdrop) {
                PanelContent(item.kind, state, Modifier.fillMaxSize().padding(horizontal = PanelInset - CellGap))
            }
        }
    }
}

private enum class Edge(val dx: Int, val dy: Int, val align: Alignment) {
    LEFT(-1, 0, Alignment.CenterStart), RIGHT(1, 0, Alignment.CenterEnd),
    TOP(0, -1, Alignment.TopCenter), BOTTOM(0, 1, Alignment.BottomCenter),
}

/** Handles on each side of a widget or panel. Dragging one snaps to whole cells. */
@Composable
private fun ResizeFrame(state: HomeState, placed: Placed, cellW: Float, cellH: Float) {
    val current by rememberUpdatedState(placed)
    val accent = MaterialTheme.colorScheme.primary
    if (state.layoutLocked) {
        LaunchedEffect(Unit) {
            state.refuseWhenLocked()
            state.resizing = null
        }
        return
    }
    Box(Modifier.fillMaxSize().border(2.dp, accent, MaterialTheme.shapes.large)) {
        for (edge in Edge.entries) {
            var start by remember { mutableStateOf(placed) }
            var moved by remember { mutableStateOf(Offset.Zero) }
            var before by remember { mutableStateOf<Layout?>(null) }
            Box(
                Modifier.align(edge.align).size(48.dp)
                    .semantics { contentDescription = "Drag the ${edge.name.lowercase()} edge to resize" }
                    // The cell size changes with a rotation or a new grid, and the drag has to measure with the new one.
                    .pointerInput(edge, cellW, cellH) {
                        detectDragGestures(
                            onDragStart = {
                                start = current
                                moved = Offset.Zero
                                before = state.graph.layout.value
                            },
                            onDragEnd = {
                                // Neighbours that were pushed away don't come back by shrinking it, so offer the way back.
                                val was = before
                                val now = state.graph.layout.value
                                if (was != null && !LayoutOps.sameSpots(was, now)) {
                                    state.show(Snack("Resized", "Undo") { state.edit { if (it == now) was else it } })
                                }
                            },
                        ) { change, delta ->
                            change.consume()
                            moved += delta
                            val dx = (moved.x / cellW).roundToInt()
                            val dy = (moved.y / cellH).roundToInt()
                            val s = start
                            val want = when (edge) {
                                Edge.LEFT -> s.copy(x = s.x + dx, w = s.w - dx)
                                Edge.RIGHT -> s.copy(w = s.w + dx)
                                Edge.TOP -> s.copy(y = s.y + dy, h = s.h - dy)
                                Edge.BOTTOM -> s.copy(h = s.h + dy)
                            }
                            if (want != current) {
                                state.edit { LayoutOps.resize(it, want.item.id, want.x, want.y, want.w, want.h) ?: it }
                            }
                        }
                    },
                contentAlignment = edge.align,
            ) { Box(Modifier.size(14.dp).clip(CircleShape).background(accent)) }
        }
    }
}
