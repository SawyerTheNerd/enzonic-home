package com.enzonic.home.ui.home

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import com.enzonic.home.model.AppItem
import com.enzonic.home.model.Drop
import com.enzonic.home.model.FolderItem
import com.enzonic.home.model.IconItem
import com.enzonic.home.model.Item
import com.enzonic.home.model.Layout
import com.enzonic.home.model.LayoutOps
import com.enzonic.home.model.PanelItem
import com.enzonic.home.model.StackItem
import com.enzonic.home.model.StyleId
import com.enzonic.home.model.WideItem
import com.enzonic.home.model.WidgetItem
import com.enzonic.home.model.children
import com.enzonic.home.model.isIcon
import com.enzonic.home.ui.theme.Styles
import kotlin.math.abs
import kotlin.math.hypot
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Whether a dragged widget's centre ([x], [y]) is over the middle of a target, where dropping stacks the two.
 * Its edges still mean "next to it".
 */
internal fun overMiddle(x: Float, y: Float, left: Float, top: Float, width: Float, height: Float): Boolean =
    abs(x - (left + width / 2)) < width * 0.2f && abs(y - (top + height / 2)) < height * 0.2f

/**
 * The widget or stack on [page] whose middle the dragged one, centred at [center], is over. None where widgets may
 * overlap, since letting go over another is how one is placed there, or when Home draws [noGrid] to aim at.
 */
internal fun stackUnder(base: Layout, page: Int, dragged: String, center: Offset, bounds: Rect, noGrid: Boolean): String? {
    if (base.overlap || noGrid) return null
    val cellW = bounds.width / base.gridW
    val cellH = bounds.height / base.gridH
    return base.pages.getOrNull(page)?.items?.lastOrNull {
        it.item.id != dragged && (it.item is WideItem || it.item is StackItem) && overMiddle(
            center.x, center.y,
            bounds.left + it.x * cellW, bounds.top + it.y * cellH, it.w * cellW, it.h * cellH,
        )
    }?.item?.id
}

/** How long a widget rests on another before they stack. */
private const val STACK_DWELL_MS = 500L

/** The two strips at the top of the screen while something is being dragged. */
enum class DropZone { REMOVE, UNINSTALL }

/**
 * Follows a finger from long press to drop.
 *
 * The item that was pressed can leave the screen halfway (its page scrolls away, the all-apps list closes),
 * so the root of the home screen tracks the finger and items only report the long press.
 */
@Stable
class DragState(private val home: HomeState) {
    var item by mutableStateOf<Item?>(null)
        private set
    var active by mutableStateOf(false)
        private set
    var pointer by mutableStateOf(Offset.Zero)
        private set
    var size by mutableStateOf(Size.Zero)
        private set
    var zone by mutableStateOf<DropZone?>(null)
        private set

    /** The icon, folder, widget or stack that would take the dragged item in. */
    var mergeTarget by mutableStateOf<String?>(null)
        private set

    /** The layout as it would be after dropping here. */
    var preview by mutableStateOf<Layout?>(null)
        private set

    /** -1 or 1 while the finger rests at a screen edge and pages should turn. */
    var edge by mutableStateOf(0)
        private set

    /** -1 or 1 while the finger rests at an end of the dock and its pages should turn. */
    var dockEdge by mutableStateOf(0)
        private set

    /** The showing dock page and how many there are. Set by the dock. */
    var dockPage = 0
    var dockPages = 1

    /** Whether the dock stands at the side, where it has no room for a widget. Set by the home screen. */
    var dockVertical = false

    /** Where the pages and dock are on screen. Set by the home screen as it lays out. */
    var pageBounds = Rect.Zero
    var dockBounds = Rect.Zero

    /** Where the widget above the dock is; empty without one. Set by the dock. */
    var dockWidgetBounds = Rect.Zero
    var zoneBounds: Map<DropZone, Rect> = emptyMap()

    private var grab = Offset.Zero
    private var start = Offset.Zero
    private var last = Offset.Zero
    private var span = 1 to 1
    private var drop: Drop? = null
    private var shuffle: Job? = null

    /** The widget or stack whose middle the finger is over, and the wait before the two stack. */
    private var aim: String? = null
    private var dwell: Job? = null

    /** Set for a drag that adds something in its own way, instead of editing the layout here. */
    private var add: ((Drop, Pair<Int, Int>) -> Unit)? = null

    /** What the thing in the hand looks like, for a widget that isn't on Home yet. */
    var picture by mutableStateOf<ImageBitmap?>(null)
        private set
    private var down = false
    private var refused = false
    private var pressedAt = Offset.Zero
    private var pressedTime = 0L
    private var lastTime = 0L

    /** How far down the finger has gone since it touched the screen, and how fast on average in px per second. */
    val travel: Float get() = last.y - pressedAt.y
    val pace: Float get() = travel * 1000 / (lastTime - pressedTime).coerceAtLeast(1)

    /** False for apps dragged out of the all-apps list. */
    var placed = false
        private set

    val center: Offset get() = pointer - grab + Offset(size.width / 2, size.height / 2)
    val topLeft: Offset get() = pointer - grab

    /** Called on long press. Moving starts the drag; lifting leaves the item's menu open. */
    fun arm(item: Item, bounds: Rect, placed: Boolean) {
        // A second finger held on a widget must not take over the drag in hand.
        if (this.item != null) return
        home.menu = ItemMenu(item, bounds, placed)
        val list = home.graph.listHome
        // List style has no grid on screen, so a drag from all apps would drop onto something unseen.
        if (list && !placed && item.isIcon) return
        if (!down) return // A long press from a screen reader has no finger to follow.
        // Home would give away what is in the private space, here and in a synced layout.
        if (item is AppItem && home.graph.apps.inPrivateSpace(item.app.user)) return
        // The all-apps list keeps one item per app, and each drop from it has to be a new icon.
        val held = if (!placed && item is AppItem) AppItem(app = item.app) else item
        this.item = held
        this.placed = placed
        // A widget has one place on the list, so it stays put, but the touch still ends without tapping what is in it.
        refused = list && !item.isIcon
        size = bounds.size
        start = last
        pointer = last
        grab = last - bounds.topLeft
        val layout = home.graph.layout.value
        span = layout.pages.firstNotNullOfOrNull { p -> p.items.firstOrNull { it.item.id == held.id } }
            ?.let { it.w to it.h }
            ?: layout.dockWidgetSpan().takeIf { layout.dockWidget?.id == held.id }
            ?: ownSpan(held, layout)
    }

    /**
     * Long press in the widget picker. Nothing is on Home yet, so there is no menu, and the drag starts centred on the
     * finger at the size it will have: [columns] by [rows] cells. [add] takes over the drop.
     */
    fun armNew(item: WideItem, columns: Int, rows: Int, picture: ImageBitmap? = null, add: ((Drop, Pair<Int, Int>) -> Unit)? = null) {
        if (this.item != null) return
        if (!down || pageBounds.width <= 0f || home.graph.appearance.value.style == StyleId.LIST) return
        if (item is WidgetItem && home.graph.apps.inPrivateSpace(item.user)) return
        val layout = home.graph.layout.value
        span = columns.coerceAtMost(layout.columns) * layout.unit to rows.coerceAtMost(layout.rows) * layout.unit
        size = Size(pageBounds.width * span.first / layout.gridW, pageBounds.height * span.second / layout.gridH)
        grab = Offset(size.width / 2, size.height / 2)
        start = last
        pointer = last
        this.item = item
        this.picture = picture
        this.add = add
        placed = false
    }

    /** The room something needs that comes from a folder, a stack or all apps. */
    private fun ownSpan(item: Item, layout: Layout): Pair<Int, Int> {
        val cells = when (item) {
            is PanelItem -> item.kind.w to item.kind.h
            is WidgetItem -> item.widgetId?.let(home.graph.widgets::info)?.let {
                home.graph.widgets.span(
                    it,
                    (pageBounds.width / layout.columns).coerceAtLeast(1f),
                    (pageBounds.height / layout.rows).coerceAtLeast(1f),
                )
            }
            else -> null
        } ?: (1 to 1)
        return cells.first.coerceAtMost(layout.columns) * layout.unit to cells.second.coerceAtMost(layout.rows) * layout.unit
    }

    fun cancel() {
        shuffle?.cancel()
        dwell?.cancel()
        aim = null
        add = null
        picture = null
        item = null
        active = false
        preview = null
        mergeTarget = null
        zone = null
        edge = 0
        dockEdge = 0
        drop = null
        refused = false
    }

    suspend fun track(scope: PointerInputScope) = with(scope) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull() ?: continue
                last = change.position
                lastTime = change.uptimeMillis
                if (change.changedToDownIgnoreConsumed()) {
                    pressedAt = last
                    pressedTime = lastTime
                }
                down = event.changes.any { it.pressed }
                if (item == null) continue
                if (!down) {
                    if (active) finish() else cancel()
                    // Otherwise a widget would take the end of the long press as a tap.
                    event.changes.forEach { it.consume() }
                    continue
                }
                pointer = change.position
                if (!active && !refused && (pointer - start).let { hypot(it.x, it.y) } > viewConfiguration.touchSlop) {
                    // A locked layout keeps the item armed, so the touch still ends without tapping what is under it.
                    if (home.refuseWhenLocked()) {
                        refused = true
                        home.menu = null // It would lie over the message that says how to unlock.
                    } else {
                        begin()
                    }
                }
                if (active) hover()
                event.changes.forEach { it.consume() }
            }
        }
    }

    private fun begin() {
        active = true
        home.menu = null
        home.resizing = null
        home.overlay = null
        home.closeDrawer()
        if (home.onFeed) home.goTo(0)
    }

    /** Turning a page moves what is under a finger that hasn't moved. */
    fun pageChanged() {
        if (active) {
            drop = null
            shuffle?.cancel()
            dwell?.cancel()
            aim = null
            mergeTarget = null
            hover()
            // Nothing to drop onto here, so what was shown for the last page has to go.
            if (drop == null) preview = null
        }
    }

    private fun hover() {
        val item = item ?: return
        val base = home.graph.layout.value
        zone = zoneBounds.entries.firstOrNull { it.value.inflate(home.graph.app.resources.displayMetrics.density * 20).contains(pointer) }?.key
            ?.takeIf { it != DropZone.UNINSTALL || canUninstall(item) }
        dockEdge = if (zone != null || !item.isIcon || dockPages < 2) 0 else dockTurn()
        edge = when {
            zone != null || dockBounds.contains(pointer) || dockWidgetBounds.contains(pointer) || dockEdge != 0 -> 0
            pointer.x < pageBounds.left + pageBounds.width * 0.06f -> -1
            pointer.x > pageBounds.right - pageBounds.width * 0.06f -> 1
            else -> 0
        }
        val next = if (zone != null) null else target(base, item)
        val under = if (next is Drop.Cell && item is WideItem) {
            val style = home.graph.appearance.value.style
            val noGrid = style == StyleId.LIST || Styles.getValue(style).textOnly
            stackUnder(base, home.page, item.id, center, pageBounds, noGrid)
        } else {
            null
        }
        // Timed by the target, not the cell, so moving about over its middle doesn't start the wait again.
        if (under != aim) {
            aim = under
            dwell?.cancel()
            shuffle?.cancel()
            preview = null
            mergeTarget = null
            drop = null
            if (under != null && next != null) {
                // Where the drop can't go anyway, there is nothing to mistake stacking for.
                val room = LayoutOps.drop(base, item, next, span.first, span.second) != null
                dwell = home.scope.launch {
                    delay(if (room) STACK_DWELL_MS else 150L)
                    drop = Drop.Merge(under)
                    mergeTarget = under
                }
            }
        }
        // The others keep still meanwhile, or the target would slide out from under the finger.
        if (under != null) {
            if (drop !is Drop.Merge) drop = next
            return
        }
        if (next == drop) return
        drop = next
        shuffle?.cancel()
        mergeTarget = (next as? Drop.Merge)?.targetId
        when (next) {
            null, is Drop.Merge -> preview = null
            else -> shuffle = home.scope.launch {
                // A short rest first, so icons don't scatter while the finger is only passing over them.
                delay(120)
                preview = LayoutOps.drop(base, item, next, span.first, span.second)
            }
        }
    }

    /** The margins beside the dock count too, since its plate and padding leave some. */
    private fun dockTurn(): Int {
        val r = dockBounds
        if (r.isEmpty) return 0
        val across = if (dockVertical) pointer.x in r.left..r.right else pointer.y in r.top..r.bottom
        if (!across) return 0
        val at = if (dockVertical) (pointer.y - r.top) / r.height else (pointer.x - r.left) / r.width
        return if (at < 0.04f) -1 else if (at > 0.96f) 1 else 0
    }

    private fun target(base: Layout, item: Item): Drop? {
        if (dockBounds.contains(center) && item.isIcon) {
            val others = base.dock.filter { it.id != item.id }
            val along = if (dockVertical) {
                (center.y - dockBounds.top) / dockBounds.height
            } else {
                (center.x - dockBounds.left) / dockBounds.width
            }
            val spot = dockSpot(others.size, base.dockColumns, dockPage, along)
            val into = spot.over?.let(others::getOrNull)?.takeUnless(::nothingShown)
            if (item is IconItem && into != null) return Drop.Merge(into.id)
            return Drop.Dock(spot.index)
        }
        // A tall widget held by its lower end has its middle far above the finger, so either will do.
        if (!item.isIcon && !dockVertical && listOf(dockWidgetBounds, dockBounds).any { it.contains(center) || it.contains(pointer) }) {
            val there = base.dockWidget?.id
            return when {
                there == null || there == item.id -> Drop.Dock(0)
                item is WideItem -> Drop.Merge(there)
                else -> null // A stack can't go into another.
            }
        }
        if (pageBounds.width <= 0f || !pageBounds.contains(center)) return null
        val cellW = pageBounds.width / base.gridW
        val cellH = pageBounds.height / base.gridH
        if (item is IconItem) {
            // Where widgets may lie on each other, the one drawn last is on top.
            val under = base.pages.getOrNull(home.page)?.items?.lastOrNull {
                val middle = Offset(pageBounds.left + (it.x + it.w / 2f) * cellW, pageBounds.top + (it.y + it.h / 2f) * cellH)
                it.item.id != item.id && it.item.isIcon && !nothingShown(it.item) && (center - middle).getDistance() < cellW * it.w * 0.3f
            }
            if (under != null) return Drop.Merge(under.item.id)
        }
        return Drop.Cell(
            home.page,
            Math.round((topLeft.x - pageBounds.left) / cellW).coerceIn(0, (base.gridW - span.first).coerceAtLeast(0)),
            Math.round((topLeft.y - pageBounds.top) / cellH).coerceIn(0, (base.gridH - span.second).coerceAtLeast(0)),
        )
    }

    /** An all-hidden folder looks like empty space, so nothing is dropped into it unseen. */
    private fun nothingShown(item: Item) = item is FolderItem && allHidden(
        item,
        shownItems(item.items, home.graph.focus.hidden.value) { home.graph.apps.findSamePackage(it)?.key ?: it },
    )

    fun canUninstall(item: Item) = item is AppItem && home.graph.apps.find(item.app)?.isSystem == false

    private fun finish() {
        val item = item
        val drop = drop
        val zone = zone
        val wasPlaced = placed
        val span = span
        val add = add
        cancel()
        if (item == null) return
        when (zone) {
            DropZone.REMOVE -> if (wasPlaced) home.remove(item)
            DropZone.UNINSTALL -> if (item is AppItem) home.graph.apps.uninstall(item.app)
            null -> if (drop != null) {
                if (add != null) add(drop, span) else place(item, drop, span)
            }
        }
    }

    private fun place(item: Item, drop: Drop, span: Pair<Int, Int>) {
        val before = home.graph.layout.value
        var fits = false
        home.edit { now ->
            LayoutOps.drop(now, item, drop, span.first, span.second)?.let { LayoutOps.dropEmptied(now, it) }
                .also { fits = it != null } ?: now
        }
        if (!fits) {
            home.show(Snack("No room there"))
            return
        }
        val after = home.graph.layout.value
        // A page made or emptied by the drop changes the pager's pages, so say which one to stay on.
        if (after.pages.map { it.id } != before.pages.map { it.id }) {
            val at = after.pages.indexOfFirst { page ->
                page.items.any { p -> p.item.id == item.id || p.item.children.any { it.id == item.id } }
            }
            if (at >= 0) home.goTo(at)
        }
        // A drop can push neighbours, end a folder or take a page away, so any change can be taken back.
        if (!LayoutOps.sameSpots(before, after)) {
            val done = when {
                drop is Drop.Merge -> if (item is WideItem) "Added to stack" else "Added to folder"
                before.find(item.id) == null -> "Added to home"
                else -> "Moved"
            }
            // Only undo if nothing else changed since, or the undo would throw that change away.
            home.show(Snack(done, "Undo") { home.edit { if (it == after) before else it } })
        }
    }
}
