package com.enzonic.home.ui.home.list

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.apps.AppInfo
import com.enzonic.home.focus.readUsage
import com.enzonic.home.model.AppItem
import com.enzonic.home.model.FolderItem
import com.enzonic.home.model.GestureAction
import com.enzonic.home.model.Item
import com.enzonic.home.model.LayoutOps
import com.enzonic.home.model.ListAlign
import com.enzonic.home.model.PanelItem
import com.enzonic.home.model.PanelKind
import com.enzonic.home.model.Side
import com.enzonic.home.model.StackItem
import com.enzonic.home.ui.AlphabetBar
import com.enzonic.home.ui.AlphabetWidth
import com.enzonic.home.ui.Edge
import com.enzonic.home.ui.hasUsageAccess
import com.enzonic.home.ui.home.HomeState
import com.enzonic.home.ui.home.Overlay
import com.enzonic.home.ui.home.PanelInset
import com.enzonic.home.ui.home.WIDGET_ROW
import com.enzonic.home.ui.home.WideCell
import com.enzonic.home.ui.home.backdropText
import com.enzonic.home.ui.home.layoutLocked
import com.enzonic.home.ui.home.refuseWhenLocked
import com.enzonic.home.ui.onLeft
import com.enzonic.home.ui.onRight
import com.enzonic.home.ui.theme.LocalLook
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The home page of the list style: a header and the favourites in one line, with the alphabet at the edge. */
@Composable
fun ListHome(state: HomeState, modifier: Modifier = Modifier) {
    val graph = state.graph
    val appearance by graph.appearance.state.collectAsStateWithLifecycle()
    val look = appearance.list
    val apps by graph.apps.apps.collectAsStateWithLifecycle()
    val hidden by graph.focus.hidden.collectAsStateWithLifecycle()
    val shownApps = remember(apps, hidden) { apps.orEmpty().filter { it.key !in hidden } }
    val grouped = remember(shownApps) { sections(shownApps) { it.label } }
    val marks = remember(grouped) { marksFor(grouped.map { it.letter }) }

    var letter by remember { mutableStateOf<String?>(null) }
    var visible by remember { mutableStateOf(true) }
    val list = rememberLazyListState()
    // Where each section's heading sits in the lazy list.
    val starts = remember(grouped) { grouped.runningFold(0) { at, section -> at + section.entries.size + 1 } }
    val current by remember(grouped) {
        derivedStateOf {
            if (letter == null) null else grouped.getOrNull(starts.indexOfLast { it <= list.firstVisibleItemIndex })?.letter
        }
    }
    // Counts touches, so that the same letter again brings its apps back after scrolling away.
    var jump by remember { mutableIntStateOf(0) }
    LaunchedEffect(jump) {
        val mark = letter ?: return@LaunchedEffect
        if (grouped.isNotEmpty()) list.scrollToItem(starts[sectionFor(grouped.map { it.letter }, marks, mark)])
    }
    LaunchedEffect(state.homePresses) { letter = null }
    // Without the bar there is nothing to leave the letters with.
    LaunchedEffect(look.letters) { if (!look.letters) letter = null }
    val lettersOpen = letter != null
    SideEffect { state.lettersOpen = lettersOpen }
    DisposableEffect(state) { onDispose { state.lettersOpen = false } }
    // Coming back from an app opened here shows the favourites, as closing the drawer would.
    LifecycleStartEffect(Unit) {
        onStopOrDispose { if (state.graph.appearance.value.drawer.close) letter = null }
    }
    BackHandler(letter != null && visible && state.isAtRest) { letter = null }

    val alphabet = state.graph.appearance.value.gestures.alphabet
    val doubleTap: (() -> Unit)? = if (alphabet.kind != GestureAction.NONE && alphabet.isComplete) {
        { letter = null; state.perform(alphabet) }
    } else {
        null
    }
    val left = look.letters && look.alphabet.onLeft
    val right = look.letters && look.alphabet.onRight
    val color = LocalLook.current.onBackdrop
    val cornerRoom = if (look.showCorner) 88.dp else 0.dp
    // The favourites leave while a letter shows, and a stack should still be at the same widget afterwards.
    val kept = rememberSaveableStateHolder()

    Box(
        modifier
            .onGloballyPositioned { visible = abs(it.positionInRoot().x) < it.size.width / 2 }
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction("Home options") { state.overlay = Overlay.HomeMenu; true },
                    CustomAccessibilityAction("All apps") { state.openDrawer(); true },
                    CustomAccessibilityAction("Search") { state.overlay = Overlay.Search; true },
                )
            }
            // The empty parts behave like those of any other page; children have had their turn first.
            .pointerInput(Unit) {
                detectTapGestures(
                    onLongPress = { state.overlay = Overlay.HomeMenu },
                    onDoubleTap = { state.perform(state.graph.appearance.value.gestures.doubleTap) },
                )
            },
    ) {
        val inside = Modifier.fillMaxSize()
            .absolutePadding(left = if (left) AlphabetWidth else Edge, right = if (right) AlphabetWidth else Edge)
        if (letter == null) {
            Favourites(state, shownApps, cornerRoom, kept, inside)
        } else {
            Column(inside) {
                SmallClock({ letter = null })
                AllApps(state, grouped, list, look.icons, Modifier.weight(1f))
            }
        }
        val bar = @Composable { side: Side, at: Modifier ->
            AlphabetBar(
                letters = marks,
                current = current,
                // The finger is on the letters: Home must not open all apps under it.
                onLetter = { state.gestureTaken = true; letter = it; jump++ },
                onRelease = {},
                modifier = at.fillMaxHeight().padding(bottom = cornerRoom),
                side = side,
                wave = look.wave,
                haptics = look.haptics,
                onDoubleTap = doubleTap,
                color = color,
                speed = appearance.motion.speed,
                present = grouped.mapTo(mutableSetOf()) { it.letter },
                onStar = if (look.star) ({ state.gestureTaken = true; letter = null }) else null,
            )
        }
        if (left) bar(Side.LEFT, Modifier.align(AbsoluteAlignment.CenterLeft))
        if (right) bar(Side.RIGHT, Modifier.align(AbsoluteAlignment.CenterRight))
        if (look.showCorner) {
            val corner = if (look.alphabet == Side.LEFT) AbsoluteAlignment.BottomLeft else AbsoluteAlignment.BottomRight
            CornerButton(state, look, Modifier.align(corner).padding(horizontal = 16.dp, vertical = 16.dp))
        }
    }
}

/** Every app under its letter, with room below so the last letters can come to the top too. */
@Composable
private fun AllApps(state: HomeState, grouped: List<Section<AppInfo>>, list: LazyListState, icons: Boolean, modifier: Modifier) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        LazyColumn(state = list, contentPadding = PaddingValues(bottom = (maxHeight - 56.dp).coerceAtLeast(0.dp))) {
            grouped.forEach { section ->
                item(key = "letter:${section.letter}") {
                    Text(
                        section.letter,
                        Modifier.padding(top = 16.dp, bottom = 4.dp).semantics { heading() },
                        style = LocalLook.current.backdropText(MaterialTheme.typography.titleSmall),
                    )
                }
                items(section.entries, key = { "app:${it.key}" }) { app ->
                    ListRow(state, remember(app.key) { AppItem(app = app.key) }, icons, placed = false)
                }
            }
        }
    }
}

/** Minutes of use per package over the past week, read each time Home comes back; empty without usage access. */
@Composable
private fun rememberUse(on: Boolean): Map<String, Long> {
    val context = LocalContext.current
    var starts by remember { mutableStateOf(0) }
    LifecycleStartEffect(Unit) {
        starts++
        onStopOrDispose {}
    }
    return produceState(emptyMap<String, Long>(), on, starts) {
        value = if (!on) {
            emptyMap()
        } else {
            withContext(Dispatchers.IO) {
                if (!context.hasUsageAccess()) return@withContext emptyMap()
                val total = mutableMapOf<String, Long>()
                context.readUsage(7).forEach { day -> day.apps?.forEach { (pkg, ms) -> total[pkg] = (total[pkg] ?: 0L) + ms } }
                total
            }
        }
    }.value
}

/** The one place for widgets on this home. The same one is above the dock in other styles. */
@Composable
private fun ListWidget(state: HomeState, item: Item, rows: Int, kept: SaveableStateHolder) = key(item.id) {
    // A swipe that turned a stack ends there: what is left of it must not also scroll the list or open all apps.
    val turning = remember {
        object : NestedScrollConnection {
            private var turned = false

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                if (consumed.y != 0f) turned = true
                return if (turned) Offset(0f, available.y) else Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                turned = false
                return Velocity.Zero
            }
        }
    }
    // Without a card there is no edge to keep text away from, so it lines up with the clock and the apps.
    fun isText(it: Item) = it is PanelItem && it.kind != PanelKind.SEARCH
    val bare = !LocalLook.current.spec.cards && (isText(item) || item is StackItem && item.items.all(::isText))
    Box(
        Modifier
            .nestedScroll(turning)
            // Presses that nothing in the widget takes end here, or holding it would open the home menu as well as its own.
            .pointerInput(Unit) { detectTapGestures { } }
            .then(if (bare) Modifier.outdent(PanelInset) else Modifier),
    ) {
        kept.SaveableStateProvider("widget:${item.id}") {
            WideCell(state, item, Modifier.fillMaxWidth().height(WIDGET_ROW * rows))
        }
    }
}

/** Starts [by] before where it would. */
private fun Modifier.outdent(by: Dp) = layout { measurable, constraints ->
    val extra = by.roundToPx()
    val inside = measurable.measure(constraints.offset(horizontal = extra))
    layout((inside.width - extra).coerceAtLeast(0), inside.height) { inside.placeRelative(-extra, 0) }
}

@Composable
private fun Favourites(
    state: HomeState,
    apps: List<AppInfo>,
    bottomRoom: Dp,
    kept: SaveableStateHolder,
    modifier: Modifier,
) {
    val graph = state.graph
    val appearance by graph.appearance.state.collectAsStateWithLifecycle()
    val look = appearance.list
    val layout by graph.layout.state.collectAsStateWithLifecycle()
    val hidden by graph.focus.hidden.collectAsStateWithLifecycle()
    val notices by graph.notifications.notices.collectAsStateWithLifecycle()
    val use = rememberUse(look.sortByUse)
    val ordered = remember(layout, hidden, apps, use, look.sortByUse) {
        val all = LayoutOps.favourites(layout).mapNotNull { item ->
            withoutHidden(item, hidden) { graph.apps.findSamePackage(it)?.key ?: it }
        }
        if (look.sortByUse) byUse(all, use) else all
    }
    val headphones = rememberHeadphoneApps(state).filter { it.key !in hidden }
    val open = remember { mutableStateMapOf<String, Boolean>() }
    val drag = remember { RowDrag() }
    drag.show(if (look.sortByUse) emptyList() else ordered.map { it.id })
    var adding by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()
    val density = LocalDensity.current

    // A list that scrolls takes the swipe up from Home, so carrying on past its end stands in for it.
    val pullUp = remember(state, density) {
        object : NestedScrollConnection {
            private val far = with(density) { 56.dp.toPx() }
            private var past = 0f

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput) past = pushedPast(past, available.y)
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (-past > far && state.graph.appearance.value.gestures.up.kind == GestureAction.DRAWER) state.openDrawer()
                past = 0f
                return Velocity.Zero
            }
        }
    }

    EdgeScroll(drag, scroll)

    fun move(id: String, to: Int) {
        if (state.refuseWhenLocked()) return
        val visibleIds = ordered.map { it.id }
        state.edit { moveFavourite(it, id, visibleIds, to) }
    }

    BoxWithConstraints(modifier.then(drag.view())) {
        val room = maxHeight
        Column(
            Modifier
                .fillMaxWidth()
                .nestedScroll(pullUp)
                // Only when there is more than fits, so that otherwise a swipe up or down stays a home gesture.
                .verticalScroll(scroll, enabled = scroll.maxValue > 0)
                .heightIn(min = room)
                .padding(top = 16.dp, bottom = bottomRoom),
            verticalArrangement = when (look.align) {
                ListAlign.TOP -> Arrangement.spacedBy(16.dp)
                ListAlign.CENTER -> Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
                ListAlign.BOTTOM -> Arrangement.SpaceBetween
            },
        ) {
            // One child of this column, so that a list at the bottom leaves the widget up here with the clock.
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                ListHeader(state, look)
                layout.dockWidget?.let { ListWidget(state, it, layout.dockWidgetRows, kept) }
            }
            Column(Modifier.fillMaxWidth()) {
                if (headphones.isNotEmpty()) {
                    Text(
                        "Headphones connected",
                        Modifier.semantics { heading() },
                        style = LocalLook.current.backdropText(MaterialTheme.typography.labelMedium),
                    )
                    headphones.forEach { app ->
                        key("music:${app.key}") {
                            ListRow(state, remember(app.key) { AppItem(app = app.key) }, look.icons, placed = false)
                        }
                    }
                }
                if (ordered.isEmpty()) {
                    Text("No favourites yet", style = LocalLook.current.backdropText(MaterialTheme.typography.titleMedium))
                    TextButton({ if (!state.refuseWhenLocked()) adding = true }, Modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(0.dp)) {
                        Text("Add apps", style = LocalLook.current.backdropText(MaterialTheme.typography.labelLarge))
                    }
                }
                ordered.forEachIndexed { index, item ->
                    key(item.id) {
                        // A pop-up stays one row: a tap opens its app and a swipe the rest.
                        val folds = item is FolderItem && !item.cover && item.items.isNotEmpty()
                        // Stays open during a drag: closing it would move the rows away from the finger.
                        val expanded = folds && open[item.id] == true
                        val reorder = if (look.sortByUse) {
                            null
                        } else {
                            Reorder(
                                onDrag = { if (!state.layoutLocked) drag.drag(item.id, it) },
                                onDrop = {
                                    val to = drag.drop(item.id)
                                    // A locked layout never picks the row up, so say why here.
                                    if (to >= 0) move(item.id, to) else state.refuseWhenLocked()
                                },
                                onCancel = { drag.cancel(item.id) },
                                up = if (index > 0) ({ move(item.id, index - 1) }) else null,
                                down = if (index < ordered.lastIndex) ({ move(item.id, index + 1) }) else null,
                            )
                        }
                        Column(drag.row(item.id)) {
                            ListRow(
                                state,
                                item,
                                look.icons,
                                notice = if (look.notices) newestNotice(notices, packagesOf(item)) else null,
                                expanded = expanded,
                                onToggle = if (folds) ({ open[item.id] = !expanded }) else null,
                                reorder = reorder,
                            )
                            if (expanded && item is FolderItem) FolderRows(state, item.items, look.icons)
                        }
                    }
                }
                if (look.suggestions) HomeSuggestions(state, apps, layout, look.icons)
            }
        }
    }

    if (adding) FavouritesPicker(graph, { adding = false }, state)
}

@Composable
private fun FolderRows(state: HomeState, items: List<Item>, icons: Boolean) {
    items.forEach { inner -> key(inner.id) { ListRow(state, inner, icons, nested = true, placed = false) } }
}

/** Music and podcast apps to show first while headphones are connected. */
@Composable
private fun rememberHeadphoneApps(state: HomeState): List<AppInfo> {
    val headphones = state.graph.headphones
    val connected by headphones.connected.collectAsStateWithLifecycle()
    val apps by state.graph.apps.apps.collectAsStateWithLifecycle()
    // offers() reads these, so a changed setting, hidden app or quiet app must work it out again.
    val prefs by headphones.state.collectAsStateWithLifecycle()
    val hidden by state.graph.focus.hidden.collectAsStateWithLifecycle()
    val quiet by state.graph.focus.quiet.collectAsStateWithLifecycle()
    return remember(connected, apps, prefs, hidden, quiet) {
        if (connected) headphones.offers(apps.orEmpty()) else emptyList()
    }
}
