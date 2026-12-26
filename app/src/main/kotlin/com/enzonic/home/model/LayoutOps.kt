package com.enzonic.home.model

/** Where a dragged item would land. */
sealed interface Drop {
    data class Cell(val page: Int, val x: Int, val y: Int) : Drop

    /** Onto an icon or folder, making or extending a folder, or onto a widget or stack, making or extending a stack. */
    data class Merge(val targetId: String) : Drop

    /** An icon goes among the dock's icons at [index], a widget or stack above them. */
    data class Dock(val index: Int) : Drop
}

/** Pure edits. Each returns the new layout, or null when the edit doesn't fit. Sizes are in the grid's own steps. */
object LayoutOps {

    /** Puts [item] at [drop], taking it from wherever it was. Works for new items too. */
    fun drop(layout: Layout, item: Item, drop: Drop, w: Int = layout.unit, h: Int = layout.unit): Layout? {
        if (drop is Drop.Merge) return merge(layout, item, drop.targetId)
        val without = detach(layout, item.id)
        return when (drop) {
            is Drop.Cell -> dropOnPage(without, item, drop, w, h)
            is Drop.Dock -> {
                if (!item.isIcon) return dropAboveDock(layout, without, item, h)
                if (without.dock.size >= layout.dockCapacity) return null
                val at = drop.index.coerceIn(0, without.dock.size)
                without.copy(dock = without.dock.take(at) + item + without.dock.drop(at))
            }
            is Drop.Merge -> null
        }?.let(::tidy)
    }

    /** One that is already there takes [item] into a stack. [h] is the height it had, which it keeps when it can. */
    private fun dropAboveDock(layout: Layout, without: Layout, item: Item, h: Int): Layout? {
        if (layout.dockWidget?.id == item.id) return layout
        val there = without.dockWidget
        return when {
            there == null -> {
                val rows = ((h + layout.unit - 1) / layout.unit).coerceIn(Layout.DOCK_WIDGET_ROWS)
                tidy(without.copy(dockWidget = item, dockWidgetRows = rows))
            }
            item is WideItem -> stack(layout, item, there.id)
            else -> null
        }
    }

    private fun dropOnPage(layout: Layout, item: Item, at: Drop.Cell, w: Int, h: Int): Layout? {
        if (w > layout.gridW || h > layout.gridH || at.page < 0 || at.page > layout.pages.size) return null
        val pages = if (at.page == layout.pages.size) layout.pages + Page() else layout.pages
        val placed = Placed(item, at.x.coerceIn(0, layout.gridW - w), at.y.coerceIn(0, layout.gridH - h), w, h)
        val items = makeRoom(pages[at.page].items, placed, layout) ?: return null
        return layout.copy(pages = pages.replaceAt(at.page) { it.copy(items = items) })
    }

    /**
     * Adds [placed], moving whatever it covers to the nearest free cells. Null when they can't all fit.
     * When widgets may overlap, only an icon pushes another icon away.
     */
    private fun makeRoom(items: List<Placed>, placed: Placed, layout: Layout): List<Placed>? {
        val (pushed, kept) = items.partition {
            it.overlaps(placed) && (!layout.overlap || (it.item.isIcon && placed.item.isIcon))
        }
        val result = (kept + placed).toMutableList()
        for (p in pushed.sortedByDescending { it.w * it.h }) {
            val spot = freeSpots(result, p.w, p.h, layout)
                .minByOrNull { (x, y) -> (x - p.x) * (x - p.x) + (y - p.y) * (y - p.y) } ?: return null
            result += p.copy(x = spot.first, y = spot.second)
        }
        return result
    }

    /** Whole cells first, so that icons line up even when half cells are allowed. */
    private fun freeSpots(items: List<Placed>, w: Int, h: Int, layout: Layout) = sequence {
        val spots = (0..layout.gridH - h).asSequence().flatMap { y -> (0..layout.gridW - w).asSequence().map { x -> x to y } }
        val (whole, half) = spots.partition { (x, y) -> x % layout.unit == 0 && y % layout.unit == 0 }
        for ((x, y) in whole + half) {
            if (items.none { x < it.x + it.w && it.x < x + w && y < it.y + it.h && it.y < y + h }) yield(x to y)
        }
    }

    private fun merge(layout: Layout, item: Item, targetId: String): Layout? {
        if (item.id == targetId) return null
        // Only onto widgets and stacks: a folder would swallow a dragged widget out of sight.
        if (item is WideItem) {
            val target = layout.topLevel(targetId)
            val takes = target is WideItem || (target is StackItem && target.items.none { it.id == item.id })
            return if (takes) stack(layout, item, targetId) else null
        }
        if (item !is IconItem) return null
        val without = detach(layout, item.id)
        val folder = when (val target = without.topLevel(targetId)) {
            is FolderItem -> target.copy(items = target.items + item)
            is IconItem -> FolderItem(items = listOf(target, item))
            else -> return null
        }
        return tidy(without.mapTopLevel { if (it.id == targetId) folder else it })
    }

    /** Puts [item] on the widget, panel or stack [targetId], which keeps its place and size. */
    fun stack(layout: Layout, item: WideItem, targetId: String): Layout? {
        if (item.id == targetId) return null
        val without = detach(layout, item.id)
        val stack = when (val target = without.topLevel(targetId)) {
            is StackItem -> target.copy(items = target.items + item)
            is WideItem -> StackItem(items = listOf(target, item))
            is FolderItem -> target.copy(wide = target.wide + item)
            else -> return null
        }
        return tidy(without.mapTopLevel { if (it.id == targetId) stack else it })
    }

    /** Puts [item] in the first gap at or after [fromPage], adding a page when all are full. */
    fun add(layout: Layout, item: Item, w: Int = layout.unit, h: Int = layout.unit, fromPage: Int = 0): Layout {
        val cw = w.coerceIn(1, layout.gridW)
        val ch = h.coerceIn(1, layout.gridH)
        for (i in fromPage.coerceAtLeast(0) until layout.pages.size) {
            val (x, y) = freeSpots(layout.pages[i].items, cw, ch, layout).firstOrNull() ?: continue
            return layout.copy(pages = layout.pages.replaceAt(i) { it.copy(items = it.items + Placed(item, x, y, cw, ch)) })
        }
        return layout.copy(pages = layout.pages + Page(items = listOf(Placed(item, 0, 0, cw, ch))))
    }

    fun add(layout: Layout, kind: PanelKind, fromPage: Int = 0): Layout =
        add(layout, PanelItem(kind = kind), kind.w * layout.unit, kind.h * layout.unit, fromPage)

    fun remove(layout: Layout, id: String): Layout = tidy(detach(layout, id))

    /** Drops everything that belongs to an uninstalled package. */
    fun removePackage(layout: Layout, pkg: String, user: Long): Layout {
        fun Item.isGone() = when (this) {
            is AppItem -> app.pkg == pkg && app.user == user
            is ShortcutItem -> this.pkg == pkg && this.user == user
            is LinkItem -> this.pkg == pkg && this.user == user
            is ActionItem -> action.app?.let { it.pkg == pkg && it.user == user } == true
            is WidgetItem -> this.user == user && provider.substringBefore('/') == pkg
            else -> false
        }
        val lost = layout.allItems().any { it.isGone() }
        val result = tidy(layout.mapItems { item ->
            if (item.isGone()) null
            else item.mapActions { a -> if (a.app?.pkg == pkg && a.app.user == user) Action.NONE else a }
        })
        return if (lost) dropEmptied(layout, result) else result
    }

    /** Moves and resizes in one step, so either edge can be dragged. */
    fun resize(layout: Layout, id: String, x: Int, y: Int, w: Int, h: Int): Layout? {
        if (w < 1 || h < 1 || x < 0 || y < 0 || x + w > layout.gridW || y + h > layout.gridH) return null
        val page = layout.pages.indexOfFirst { p -> p.items.any { it.item.id == id } }
        if (page < 0) return null
        val current = layout.pages[page].items.first { it.item.id == id }
        val items = makeRoom(layout.pages[page].items - current, Placed(current.item, x, y, w, h), layout) ?: return null
        return layout.copy(pages = layout.pages.replaceAt(page) { it.copy(items = items) })
    }

    /** Moves or resizes [id] on its page by whole grid steps, for controls that aren't a finger. Null when it doesn't fit. */
    fun step(layout: Layout, id: String, dx: Int = 0, dy: Int = 0, dw: Int = 0, dh: Int = 0): Layout? {
        val p = layout.pages.firstNotNullOfOrNull { page -> page.items.firstOrNull { it.item.id == id } } ?: return null
        return resize(layout, id, p.x + dx, p.y + dy, p.w + dw, p.h + dh)
    }

    /** Moves the widget [id] one place earlier or later (by -1 or 1) within the stack [stackId]. */
    fun moveInStack(layout: Layout, stackId: String, id: String, by: Int): Layout = replace(layout, stackId) { stack ->
        if (stack !is StackItem) return@replace stack
        val from = stack.items.indexOfFirst { it.id == id }
        if (from < 0 || from + by !in stack.items.indices) return@replace stack
        stack.copy(items = stack.items.toMutableList().apply { add(from + by, removeAt(from)) })
    }

    fun replace(layout: Layout, id: String, change: (Item) -> Item): Layout =
        tidy(layout.mapItems { if (it.id == id) change(it) else it })

    /**
     * Swaps an item with the icon before or after it in reading order.
     * The text-only home uses this instead of dragging, and it is the way to move things with a screen reader.
     * With [across], the order runs over all pages and then the dock, as the list style shows them.
     */
    fun nudge(layout: Layout, id: String, by: Int, across: Boolean = false): Layout {
        val pages = if (across) layout.pages else layout.pages.filter { p -> p.items.any { it.item.id == id } }
        val order = favourites(layout.copy(pages = pages, dock = if (across) layout.dock else emptyList()))
        val from = order.indexOfFirst { it.id == id }
        val a = order.getOrNull(from) ?: return layout
        val b = order.getOrNull(from + by) ?: return layout
        return layout.mapTopLevel {
            when (it.id) {
                a.id -> b
                b.id -> a
                else -> it
            }
        }
    }

    /** Every icon and folder in one row: the pages in reading order, then the dock. */
    fun favourites(layout: Layout): List<Item> =
        layout.pages.flatMap { p -> readingOrder(p).map { it.item } }.filter { it.isIcon } + layout.dock

    fun readingOrder(page: Page) = page.items.sortedWith(compareBy({ it.y }, { it.x }))

    /** Changes the grid size, keeping items where they are when they still fit and flowing the rest onwards. */
    fun regrid(layout: Layout, columns: Int, rows: Int): Layout {
        if (columns == layout.columns && rows == layout.rows) return layout
        val next = layout.copy(columns = columns, rows = rows)
        return refit(next) { it.takeIf { p -> p.x + p.w <= next.gridW && p.y + p.h <= next.gridH } }
    }

    /** Allows or stops placing on half cells. Things on whole cells don't move either way. */
    fun halfCells(layout: Layout, on: Boolean): Layout = when {
        on == (layout.unit == 2) -> layout
        on -> refit(layout.copy(unit = 2)) { it.copy(x = it.x * 2, y = it.y * 2, w = it.w * 2, h = it.h * 2) }
        else -> refit(layout.copy(unit = 1)) { it.copy(x = it.x / 2, y = it.y / 2, w = (it.w + 1) / 2, h = (it.h + 1) / 2) }
    }

    /** Allows or stops widgets lying on each other. */
    fun overlap(layout: Layout, on: Boolean): Layout = refit(layout.copy(overlap = on)) { it }

    /** Changes the dock's size. Icons that no longer fit go to the pages. */
    fun dockSize(layout: Layout, columns: Int, pages: Int): Layout {
        val next = layout.copy(dockColumns = columns, dockPages = pages)
        val spill = next.dock.drop(next.dockCapacity)
        return spill.fold(next.copy(dock = next.dock.take(next.dockCapacity))) { l, item -> add(l, item) }
    }

    /** Gives every item the place [move] names. Items it leaves out, or whose place is taken, flow to the next gap. */
    private fun refit(next: Layout, move: (Placed) -> Placed?): Layout {
        val left = mutableListOf<Pair<Int, Placed>>()
        val pages = next.pages.mapIndexed { i, page ->
            val kept = mutableListOf<Placed>()
            for (p in page.items) {
                val moved = move(p)
                val fits = moved != null && moved.x + moved.w <= next.gridW && moved.y + moved.h <= next.gridH &&
                    (next.overlap || kept.none(moved::overlaps))
                if (fits) kept += moved!! else left += i to (moved ?: p)
            }
            page.copy(items = kept)
        }
        return left.sortedWith(compareBy({ it.first }, { it.second.y }, { it.second.x }))
            .fold(next.copy(pages = pages)) { l, (page, p) -> add(l, p.item, p.w, p.h, page) }
    }

    fun dropEmptyPages(layout: Layout): Layout =
        layout.copy(pages = layout.pages.filter { it.items.isNotEmpty() }.ifEmpty { listOf(Page()) })

    /** [after] without the pages the change from [before] emptied. A page that was already empty was added on purpose. */
    fun dropEmptied(before: Layout, after: Layout): Layout {
        val kept = before.pages.filter { it.items.isEmpty() }.map { it.id }.toSet()
        return after.copy(pages = after.pages.filter { it.items.isNotEmpty() || it.id in kept }.ifEmpty { listOf(Page()) })
    }

    /** Whether both show the same things in the same places, whatever order they are kept in. */
    fun sameSpots(a: Layout, b: Layout): Boolean {
        fun sorted(l: Layout) = l.copy(pages = l.pages.map { p -> p.copy(items = p.items.sortedBy { it.item.id }) })
        return sorted(a) == sorted(b)
    }

    fun movePage(layout: Layout, from: Int, to: Int): Layout {
        if (from !in layout.pages.indices || to !in layout.pages.indices || from == to) return layout
        val pages = layout.pages.toMutableList()
        pages.add(to, pages.removeAt(from))
        return layout.copy(pages = pages)
    }

    /** Removes a page and everything on it. The last page is emptied instead. */
    fun removePage(layout: Layout, id: String): Layout =
        layout.copy(pages = layout.pages.filter { it.id != id }.ifEmpty { listOf(Page()) })

    private fun detach(layout: Layout, id: String): Layout = layout.mapItems { if (it.id == id) null else it }

    /**
     * A folder with one app becomes that app and a stack with one widget that widget; empty ones disappear.
     * A folder that is an app's pop-up, or that shows widgets, stays.
     */
    fun tidy(layout: Layout): Layout = layout.mapItems { item ->
        when {
            item is FolderItem && item.items.isEmpty() && item.wide.isEmpty() -> null
            item is FolderItem && item.items.size == 1 && item.wide.isEmpty() && !item.cover -> item.items.single()
            item is StackItem && item.items.size < 2 -> item.items.firstOrNull()
            else -> item
        }
    }

    private fun Layout.topLevel(id: String): Item? =
        pages.firstNotNullOfOrNull { p -> p.items.firstOrNull { it.item.id == id }?.item } ?: dock.firstOrNull { it.id == id }
            ?: dockWidget?.takeIf { it.id == id }

    private fun Layout.mapTopLevel(f: (Item) -> Item) = copy(
        pages = pages.map { p -> p.copy(items = p.items.map { it.copy(item = f(it.item)) }) },
        dock = dock.map(f),
        dockWidget = dockWidget?.let(f),
    )

    private inline fun <T> List<T>.replaceAt(index: Int, f: (T) -> T) = mapIndexed { i, t -> if (i == index) f(t) else t }
}
