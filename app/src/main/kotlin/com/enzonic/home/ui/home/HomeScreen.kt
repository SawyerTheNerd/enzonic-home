package com.enzonic.home.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.model.FolderWindow
import com.enzonic.home.model.Backdrop
import com.enzonic.home.model.DockShow
import com.enzonic.home.model.FolderItem
import com.enzonic.home.model.GestureAction
import com.enzonic.home.model.Indicator
import com.enzonic.home.model.Item
import com.enzonic.home.model.Layout
import com.enzonic.home.model.Page
import com.enzonic.home.model.PageEffect
import com.enzonic.home.model.Pages
import com.enzonic.home.model.SearchBarPlace
import com.enzonic.home.model.StackItem
import com.enzonic.home.model.StyleId
import com.enzonic.home.model.WidgetItem
import com.enzonic.home.model.isIcon
import com.enzonic.home.ui.BarIcons
import com.enzonic.home.ui.Edge
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.drawer.Drawer
import com.enzonic.home.ui.feed.FeedPage
import com.enzonic.home.ui.focus.FocusPanel
import com.enzonic.home.ui.focus.GateDialog
import com.enzonic.home.ui.home.list.ListHome
import com.enzonic.home.ui.notifications.NotificationCenter
import com.enzonic.home.ui.quietClick
import com.enzonic.home.ui.search.SearchOverlay
import com.enzonic.home.ui.theme.LocalLook
import com.enzonic.home.ui.theme.Look
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private val PagePadding = 12.dp

/** Everything between the wallpaper and the finger. */
@Composable
fun HomeScreen(state: HomeState) {
    val graph = state.graph
    val saved by graph.layout.state.collectAsStateWithLifecycle()
    val appearance by graph.appearance.state.collectAsStateWithLifecycle()
    val drag = state.drag
    val layout = drag.preview ?: saved
    val pages = appearance.pages
    val look = LocalLook.current
    // The list home is a single page without a dock or marks.
    val list = look.spec.id == StyleId.LIST
    // An empty page to drop on, unless the last one is empty already.
    val spare = if (!list && drag.active && saved.pages.lastOrNull()?.items?.isNotEmpty() == true) 1 else 0
    val count = if (list) 1 else maxOf(layout.pages.size, saved.pages.size + spare)
    // No wrapping while something is in the hand: dragging past the last page leads to a new one.
    val slots = PageSlots(pages.feed, count, pages.endless && !drag.active)
    val pager = rememberPagerState(initialPage = slots.indexOf(if (list) 0 else saved.mainPage)) { slots.size }
    val still = drag.item == null && state.resizing == null
    val instant = motionOff()
    KeepPagerInStep(state, pager, slots, list, instant)
    state.dark = look.dark
    SystemBarIcons(state)
    HiddenStatusBar(state, pages.hideStatusBar)
    WallpaperScroll(pager, slots, pages.wallpaperScroll)

    Box(Modifier.fillMaxSize().pointerInput(Unit) { drag.track(this) }.pointerInput(Unit) { trackHomeGestures(state) }) {
        BackdropLayer()
        EdgeShadows(pages.shadowTop, pages.shadowBottom)
        BoxWithConstraints(
            Modifier.fillMaxSize()
                .graphicsLayer {
                    // The pages step back as all apps comes up.
                    val open = state.drawer.value
                    alpha = 1f - open
                    scaleX = 1f - open * 0.05f
                    scaleY = 1f - open * 0.05f
                }
                .verticalSwipes(state, still)
                .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout)),
        ) {
            // A phone held sideways: little height, so the dock goes to the side and rows share what's left.
            val side = maxWidth > maxHeight && maxHeight < 480.dp
            val bar = look.searchBar
            val dockWanted = state.dockShown ?: (appearance.dock.show == DockShow.ALWAYS)
            val dock = !list && dockWanted && (layout.dock.isNotEmpty() || (saved.dockWidget != null && !side) || drag.active)
            SideEffect {
                drag.dockVertical = side
                if (!dock) drag.dockBounds = Rect.Zero
            }
            // On a short screen the pages still get most of the height.
            val widgetRoom = maxHeight * 0.35f
            val top = @Composable {
                if (bar == SearchBarPlace.TOP) SearchPill(state, Modifier.padding(start = Edge, end = Edge, top = 10.dp, bottom = 6.dp))
            }
            val effect = if (instant) PageEffect.SLIDE else pages.effect
            if (side) {
                Row(Modifier.fillMaxSize()) {
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        top()
                        HomePager(state, pager, slots, layout, pages, effect, side = true, still, Modifier.weight(1f))
                        // One row for both, to leave the grid as much height as possible.
                        Row(Modifier.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (!list && pages.indicator != Indicator.NONE) Marks(state, pager, slots, pages.indicator, Modifier.weight(1f))
                            if (bar == SearchBarPlace.ABOVE_DOCK || bar == SearchBarPlace.BELOW_DOCK) {
                                SearchPill(state, Modifier.weight(1f).padding(horizontal = 12.dp))
                            }
                        }
                    }
                    if (dock) Dock(state, layout.dock, Modifier.width(look.iconSize + 24.dp).fillMaxHeight(), vertical = true)
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    top()
                    HomePager(state, pager, slots, layout, pages, effect, side = false, still, Modifier.weight(1f))
                    if (!list && pages.indicator != Indicator.NONE) Marks(state, pager, slots, pages.indicator, Modifier.fillMaxWidth())
                    if (bar == SearchBarPlace.ABOVE_DOCK) SearchPill(state, Modifier.padding(horizontal = Edge, vertical = 6.dp))
                    if (dock) Dock(state, layout.dock, widgetRoom = widgetRoom)
                    if (bar == SearchBarPlace.BELOW_DOCK) {
                        SearchPill(state, Modifier.padding(start = Edge, end = Edge, top = 6.dp, bottom = 10.dp))
                    } else {
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        }

        Drawer(state)

        AnimatedContent(
            state.overlay,
            transitionSpec = {
                // A folder grows out of its own icon. No size change: it would uncover a new overlay from the top left corner.
                if (initialState is Overlay.Folder || targetState is Overlay.Folder) EnterTransition.None togetherWith ExitTransition.None using null
                else fadeIn(tween(160)) togetherWith fadeOut(tween(120)) using null
            },
            contentKey = { it?.javaClass },
            label = "overlay",
        ) { overlay ->
            when (overlay) {
                null -> Unit
                Overlay.Search -> SearchOverlay(state)
                Overlay.Notifications -> NotificationCenter(state)
                Overlay.Focus -> FocusPanel(state)
                Overlay.HomeMenu -> HomeMenu(state)
                Overlay.WidgetPicker -> WidgetPicker(state)
                Overlay.Pages -> PageOverview(state)
                Overlay.ScreenControlNeeded -> ScreenControlDialog(state)
                is Overlay.Folder -> {
                    val folder = saved.find(overlay.id) as? FolderItem
                    if (folder != null) FolderOverlay(state, folder) else LaunchedEffect(Unit) { state.overlay = null }
                }
            }
        }
        state.menu?.let { ItemMenuView(state, it) }
        if (drag.active) {
            DropZones(state)
            DragGhost(state)
        }
        SnackBar(state)
        RenameDialog(state)
        state.gate?.let { GateDialog(state, it) }
    }
}

@Composable
private fun HomePager(
    state: HomeState,
    pager: PagerState,
    slots: PageSlots,
    layout: Layout,
    pages: Pages,
    effect: PageEffect,
    side: Boolean,
    still: Boolean,
    modifier: Modifier,
) {
    val look = LocalLook.current
    val list = look.spec.id == StyleId.LIST
    val density = LocalDensity.current
    // Not state: the position changes on every frame while all apps slides up. Only the height is read while composing.
    val area = remember { arrayOf(Rect.Zero) }
    var height by remember { mutableIntStateOf(0) }
    val inX = pages.padH.dp
    val inY = pages.padV.dp
    // Where drops land: exactly the rectangle the grid is drawn in.
    fun placeDrops() = with(density) {
        val x = (PagePadding + inX).toPx()
        val box = area[0]
        state.drag.pageBounds = Rect(box.left + x, box.top + inY.toPx(), box.right - x, box.bottom - inY.toPx())
    }
    SideEffect { placeDrops() }
    val cell = with(density) { (height.toDp() - inY * 2).value } / layout.rows
    val fit = if (side && height > 0) {
        val base = if (look.spec.id == StyleId.DASHBOARD) 48f else 56f
        fitIcons(cell, look.choice.iconScale, base, look.labels)
    } else null
    val fitted = remember(look, fit) {
        if (fit == null) look else {
            val choice = look.choice.copy(iconScale = fit.first, labels = look.choice.labels.copy(show = fit.second))
            Look(look.spec, choice, look.dark, look.icons, look.onBackdrop)
        }
    }
    CompositionLocalProvider(LocalLook provides fitted) {
        HorizontalPager(
            pager,
            modifier.fillMaxWidth().onGloballyPositioned {
                area[0] = Rect(it.positionInRoot(), it.size.toSize())
                height = it.size.height
                placeDrops()
            },
            beyondViewportPageCount = 1,
            userScrollEnabled = still,
            key = { i ->
                if (slots.isFeed(i)) "feed" else {
                    val id = if (list) "list" else layout.pages.getOrNull(slots.pageAt(i))?.id ?: "spare"
                    if (!slots.isCopy(i)) id else if (i == 0) "before $id" else "after $id"
                }
            },
        ) { i ->
            Box(Modifier.fillMaxSize().pageEffect(effect, pager, i).focusOnlyWhenShown { pager.currentPage == i }) {
                if (slots.isFeed(i)) {
                    FeedPage(state, Modifier.fillMaxSize())
                } else if (list) {
                    ListHome(state, Modifier.fillMaxSize().padding(horizontal = inX, vertical = inY))
                } else {
                    val real = layout.pages.getOrNull(slots.pageAt(i)) ?: Page("spare")
                    val page = if (slots.isCopy(i)) real.withoutWidgets() else real
                    val inside = Modifier.padding(horizontal = PagePadding + inX, vertical = inY)
                    if (look.spec.textOnly) TextPage(state, page, layout, inside)
                    else PageGrid(state, page, layout.gridW, layout.gridH, inside)
                }
            }
        }
    }
}

/** A copy of a page shows no widgets: Android draws each one into a single view at a time. */
private fun Page.withoutWidgets() = copy(items = items.filterNot { it.item.holdsWidget() })

private fun Item.holdsWidget() = this is WidgetItem || (this is StackItem && items.any { it is WidgetItem })

/** The marks under the pages. Tapping them opens all apps. */
@Composable
private fun Marks(state: HomeState, pager: PagerState, slots: PageSlots, style: Indicator, modifier: Modifier) {
    val color = LocalLook.current.onBackdrop
    val onFeed = slots.isFeed(pager.currentPage)
    val current = if (onFeed) -1 else slots.pageAt(pager.currentPage)
    Row(
        modifier.height(48.dp).quietClick("Open all apps") { state.openDrawer() }.semantics {
            contentDescription = if (onFeed) "Daily feed" else "Page ${current + 1} of ${slots.pages}"
        },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (slots.feed && style == Indicator.DOTS) {
            val mark = color.copy(alpha = if (onFeed) 0.95f else 0.4f)
            Box(Modifier.padding(end = 4.dp).size(14.dp, 4.dp).clip(CircleShape).background(mark))
            // A lone page still needs its dot beside the feed's mark.
            if (slots.pages == 1) {
                Box(Modifier.padding(start = 4.dp).size(6.dp).clip(CircleShape).background(color.copy(alpha = if (onFeed) 0.4f else 0.95f)))
            }
        }
        PageMarks(style, slots.pages, current, color)
    }
}

/**
 * When search closes, Android gives focus to the first item it finds. On a page beside this one that would scroll the
 * pager over there. Arrow keys and Tab may still go to it.
 */
private fun Modifier.focusOnlyWhenShown(shown: () -> Boolean) = focusProperties {
    onEnter = {
        val moving = requestedFocusDirection in setOf(FocusDirection.Left, FocusDirection.Right, FocusDirection.Next, FocusDirection.Previous)
        if (!moving && !shown()) cancelFocusChange()
    }
}.focusGroup()

@Composable
private fun KeepPagerInStep(state: HomeState, pager: PagerState, slots: PageSlots, list: Boolean, instant: Boolean) {
    val now by rememberUpdatedState(slots)
    val single by rememberUpdatedState(list)
    val jump by rememberUpdatedState(instant)

    suspend fun turnTo(index: Int) = if (jump) pager.scrollToPage(index) else pager.animateScrollToPage(index)

    fun slotOf(page: Int) = now.indexOf(if (single) 0 else page)

    LaunchedEffect(pager.currentPage, slots, list) {
        state.onFeed = slots.isFeed(pager.currentPage)
        state.page = if (list) state.graph.layout.value.mainPage else slots.pageAt(pager.currentPage)
        state.drag.pageChanged()
    }
    // Endless scrolling: once a copy has come to rest, step over to the page it is a copy of.
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage.takeUnless { pager.isScrollInProgress } }.collect { i ->
            if (i == null || !now.isCopy(i)) return@collect
            try {
                pager.scrollToPage(now.indexOf(now.pageAt(i)))
            } catch (e: CancellationException) {
                // A swipe took over. Only stop listening when this screen itself is going away.
                currentCoroutineContext().ensureActive()
            }
        }
    }
    LaunchedEffect(state.homePresses) { if (state.homePresses > 0) turnTo(slotOf(state.graph.layout.value.mainPage)) }
    val request = state.pageRequest
    LaunchedEffect(request) {
        if (request == null) return@LaunchedEffect
        try {
            if (request == HomeState.FEED_PAGE) {
                if (now.feed) turnTo(0)
            } else {
                // The page may have been added a moment ago.
                if (!single) withTimeoutOrNull(1000) { snapshotFlow { now.pages }.first { it > request } }
                turnTo(slotOf(request))
            }
        } finally {
            // Also after a swipe cut it short, or asking for the same page again would do nothing.
            if (state.pageRequest == request) state.pageRequest = null
        }
    }
    LaunchedEffect(state.drag.edge) {
        while (state.drag.edge != 0) {
            delay(650)
            val to = pager.currentPage + state.drag.edge
            if (now.canDragTo(to)) turnTo(to)
        }
    }
}

/** Swiping up brings all apps along with the finger; other actions run once the finger has gone far enough. */
@Composable
private fun Modifier.verticalSwipes(state: HomeState, enabled: Boolean): Modifier {
    var height by remember { mutableIntStateOf(1) }
    var moved by remember { mutableFloatStateOf(0f) }
    val far = with(LocalDensity.current) { 56.dp.toPx() }
    val drags = rememberDraggableState { delta ->
        moved += delta
        if (!state.gestureTaken && state.graph.appearance.value.gestures.up.kind == GestureAction.DRAWER) {
            state.scope.launch { state.drawer.snapTo((-moved / height).coerceIn(0f, 1f)) }
        }
    }
    return onSizeChanged { height = it.height.coerceAtLeast(1) }.draggable(
        drags,
        Orientation.Vertical,
        enabled = enabled,
        onDragStarted = { moved = 0f },
        onDragStopped = { velocity ->
            val a = state.graph.appearance.value.gestures
            // On a busy phone the last moves can go missing, so judge by where the finger really ended.
            val travel = state.drag.travel
            val speed = if (velocity == 0f) state.drag.pace else velocity
            when {
                state.gestureTaken -> if (state.drawer.value > 0f) state.closeDrawer()
                travel < 0 && a.up.kind == GestureAction.DRAWER -> state.settleDrawer(speed, -travel / height > 0.3f)
                // Swiped up and back down again.
                state.drawer.value > 0f -> state.closeDrawer()
                travel < -far -> state.perform(a.up)
                travel > far -> state.perform(a.down)
            }
        },
    )
}

@Composable
private fun BackdropLayer() {
    val look = LocalLook.current
    val color = when (look.backdrop) {
        Backdrop.WALLPAPER -> Color.Transparent
        Backdrop.DIMMED -> MaterialTheme.colorScheme.background.copy(alpha = if (look.dark) 0.58f else 0.66f)
        Backdrop.SOLID -> MaterialTheme.colorScheme.background
    }
    Box(Modifier.fillMaxSize().background(color))
}

/** Dark status bar icons on a light background and the other way round. */
@Composable
private fun SystemBarIcons(state: HomeState) {
    val look = LocalLook.current
    val covered = state.drawer.targetValue > 0.5f || state.overlay == Overlay.Search || state.overlay == Overlay.Notifications ||
        state.overlay == Overlay.WidgetPicker || state.overlay == Overlay.Pages ||
        (state.overlay is Overlay.Folder && look.choice.folders.window == FolderWindow.FULL)
    val light = if (covered) !look.dark else look.onBackdrop.luminance() < 0.5f
    BarIcons(dark = light)
}


@Composable
private fun BoxScope.DropZones(state: HomeState) {
    val drag = state.drag
    val item = drag.item ?: return
    DisposableEffect(Unit) { onDispose { drag.zoneBounds = emptyMap() } }
    Row(
        Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout))
            .padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        for (zone in DropZone.entries) {
            if (zone == DropZone.UNINSTALL && !drag.canUninstall(item)) continue
            val over = drag.zone == zone
            val danger = zone == DropZone.UNINSTALL
            Surface(
                Modifier.weight(1f).height(52.dp).onGloballyPositioned {
                    drag.zoneBounds += zone to Rect(it.positionInRoot(), it.size.toSize())
                },
                shape = CircleShape,
                color = when {
                    over && danger -> MaterialTheme.colorScheme.error
                    over -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.surfaceContainerHigh
                },
                contentColor = when {
                    over && danger -> MaterialTheme.colorScheme.onError
                    over -> MaterialTheme.colorScheme.onPrimary
                    else -> MaterialTheme.colorScheme.onSurface
                },
            ) {
                Row(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterVertically) {
                    Icon(if (danger) Glyphs.Trash else Glyphs.Close, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(if (danger) "Uninstall" else if (drag.placed) "Remove" else "Cancel", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun DragGhost(state: HomeState) {
    val drag = state.drag
    val item = drag.item ?: return
    val density = LocalDensity.current
    Box(
        Modifier.offset { IntOffset(drag.topLeft.x.roundToInt(), drag.topLeft.y.roundToInt()) }
            .size(with(density) { drag.size.width.toDp() }, with(density) { drag.size.height.toDp() }),
        contentAlignment = Alignment.Center,
    ) {
        if (item.isIcon) {
            ItemIcon(state.graph, item, LocalLook.current.iconSize, Modifier.scale(1.12f).alpha(if (drag.zone != null) 0.6f else 1f))
        } else {
            Surface(
                Modifier.fillMaxSize().alpha(0.85f),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shadowElevation = 8.dp,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    val picture = drag.picture
                    if (picture != null) {
                        Image(picture, null, Modifier.fillMaxSize().padding(8.dp), contentScale = ContentScale.Fit)
                    } else {
                        Text(itemLabel(state.graph, item), style = MaterialTheme.typography.titleSmall, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun BoxScope.SnackBar(state: HomeState) {
    var last by remember { androidx.compose.runtime.mutableStateOf(state.snack) }
    state.snack?.let { last = it }
    AnimatedVisibility(
        state.snack != null,
        Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp).widthIn(max = 480.dp),
        enter = slideInVertically { it / 2 } + fadeIn(),
        exit = slideOutVertically { it / 2 } + fadeOut(),
    ) {
        val snack = last ?: return@AnimatedVisibility
        Surface(
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        ) {
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 18.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(snack.text, Modifier.weight(1f).padding(vertical = 10.dp), style = MaterialTheme.typography.bodyMedium)
                if (snack.action != null) {
                    TextButton({
                        // The bar is still there while it slides out; only the current one answers.
                        if (state.snack === snack) {
                            state.dismissSnack()
                            snack.onAction()
                        }
                    }) { Text(snack.action, color = MaterialTheme.colorScheme.inversePrimary) }
                }
            }
        }
    }
}
