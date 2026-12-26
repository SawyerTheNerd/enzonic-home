package com.enzonic.home.account

import com.enzonic.home.model.Action
import com.enzonic.home.model.ActionItem
import com.enzonic.home.model.AppItem
import com.enzonic.home.model.AppKey
import com.enzonic.home.model.Appearance
import com.enzonic.home.model.FolderItem
import com.enzonic.home.model.Gesture
import com.enzonic.home.model.IconItem
import com.enzonic.home.model.Item
import com.enzonic.home.model.Layout
import com.enzonic.home.model.LayoutOps
import com.enzonic.home.model.Placed
import com.enzonic.home.model.StackItem
import com.enzonic.home.model.WideItem
import com.enzonic.home.model.children
import com.enzonic.home.model.isIcon

/**
 * [incoming] with what [syncDoc] keeps out of the account copy given back from [raw], this phone's own layout.
 * The account can't have changed what it never saw, so a pull must not delete it.
 */
fun mergeBack(incoming: SyncDoc, raw: SyncDoc, hidden: Set<AppKey>): SyncDoc {
    val sent = syncDoc(raw.layout, raw.appearance, hidden)
    return incoming.copy(
        layout = returnItems(returnActions(incoming.layout, raw.layout, sent.layout), raw.layout, sent.layout),
        appearance = returnActions(incoming.appearance, raw.appearance, sent.appearance),
    )
}

/** [old] where the account says nothing only because the filter made it so. */
private fun returned(theirs: Action, old: Action, sent: Action) =
    if (theirs == Action.NONE && sent == Action.NONE) old else theirs

private fun returnActions(incoming: Appearance, raw: Appearance, sent: Appearance): Appearance {
    val gestures = Gesture.entries.fold(incoming.gestures) { all, g ->
        all.with(g, returned(all[g], raw.gestures[g], sent.gestures[g]))
    }
    val list = incoming.list.copy(
        corner = returned(incoming.list.corner, raw.list.corner, sent.list.corner),
        cornerUp = returned(incoming.list.cornerUp, raw.list.cornerUp, sent.list.cornerUp),
    )
    return incoming.copy(gestures = gestures, list = list)
}

private fun returnActions(incoming: Layout, raw: Layout, sent: Layout): Layout {
    val before = raw.allItems().associateBy { it.id }
    val after = sent.allItems().associateBy { it.id }
    return incoming.mapItems { item ->
        val old = before[item.id]
        val filtered = after[item.id]
        when {
            item is AppItem && old is AppItem && filtered is AppItem &&
                item.swipe == Action.NONE && filtered.swipe == Action.NONE -> item.copy(swipe = old.swipe)
            item is FolderItem && old is FolderItem && filtered is FolderItem &&
                item.swipe == Action.NONE && filtered.swipe == Action.NONE -> item.copy(swipe = old.swipe)
            item is ActionItem && old is ActionItem && filtered is ActionItem ->
                item.copy(action = returned(item.action, old.action, filtered.action))
            else -> item
        }
    }
}

/** Where something was on this phone, in the steps of its grid. [page] is null for the dock and for the place [aboveDock]. */
private data class Spot(
    val unit: Int, val page: String?, val x: Int, val y: Int, val w: Int, val h: Int, val index: Int, val aboveDock: Boolean = false,
)

private fun returnItems(incoming: Layout, raw: Layout, sent: Layout): Layout {
    val kept = sent.allItems().map { it.id }.toSet()
    var result = incoming
    // Old places first, so that what lost its own does not take the next one's.
    for (gaps in listOf(false, true)) {
        for (page in raw.pages) {
            page.items.forEachIndexed { i, p ->
                result = returnFrom(result, p.item, kept, Spot(raw.unit, page.id, p.x, p.y, p.w, p.h, i), gaps)
            }
        }
        raw.dock.forEachIndexed { i, item ->
            result = returnFrom(result, item, kept, Spot(1, null, 0, 0, 1, 1, i), gaps)
        }
        raw.dockWidget?.let {
            result = returnFrom(result, it, kept, Spot(1, null, 0, 0, raw.columns, raw.dockWidgetRows, 0, aboveDock = true), gaps)
        }
    }
    return result
}

/** Gives back [item], or what was inside it, wherever the filter took it out. [kept] are the ids that were sent. */
private fun returnFrom(layout: Layout, item: Item, kept: Set<String>, from: Spot, gaps: Boolean): Layout {
    val have = layout.allItems().map { it.id }.toSet()
    val survivor = item.children.firstOrNull { it.id in kept }
    // Nothing of it was sent, so it comes back whole.
    if (item.id !in kept && survivor == null) return if (item.id in have) layout else place(layout, item, from, gaps)
    val lost = item.children.filter { it.id !in kept && it.id !in have }
    if (lost.isEmpty()) return layout
    val ids = lost.map { it.id }.toSet()

    val there = layout.topLevel(item.id)
    if (there != null && ((there is FolderItem && item is FolderItem) || (there is StackItem && item is StackItem))) {
        return layout.replaceTop(item.id, there.withReturned(item, ids))
    }
    // A folder or stack left with one thing was sent as that thing: build it again around it.
    if (item.id !in kept && item.id !in have && survivor != null) {
        val alone = layout.topLevel(survivor.id)
        val again = alone?.let { item.around(it) }
        if (again != null) return layout.replaceTop(survivor.id, again.withReturned(item, ids))
    }
    return lost.fold(layout) { l, child ->
        // A widget from a folder had no size of its own there, so it gets two cells each way.
        val cells = if (child.isIcon) 1 else 2
        val spot = if (!child.isIcon && item is StackItem) from else from.copy(w = cells * from.unit, h = cells * from.unit)
        place(l, child, spot, gaps)
    }
}

private fun Item.around(only: Item): Item? = when {
    this is FolderItem && only is IconItem -> copy(items = listOf(only), wide = emptyList())
    this is FolderItem && only is WideItem -> copy(items = emptyList(), wide = listOf(only))
    this is StackItem && only is WideItem -> copy(items = listOf(only))
    else -> null
}

private fun Item.withReturned(old: Item, ids: Set<String>): Item = when {
    this is FolderItem && old is FolderItem -> copy(items = items.withOld(old.items, ids), wide = wide.withOld(old.wide, ids))
    this is StackItem && old is StackItem -> copy(items = items.withOld(old.items, ids))
    else -> this
}

/** Puts those of [old] named in [ids] back, each as near its earlier position as there is room for. */
private fun <T : Item> List<T>.withOld(old: List<T>, ids: Set<String>): List<T> =
    old.foldIndexed(this) { i, list, child ->
        if (child.id !in ids) list else list.toMutableList().apply { add(i.coerceAtMost(size), child) }
    }

/**
 * The old page and place when still free. Else, with [gaps], the first gap from that page on, else a new page at the end;
 * without, nothing changes.
 */
private fun place(layout: Layout, item: Item, from: Spot, gaps: Boolean): Layout {
    if (from.aboveDock && !item.isIcon && layout.dockWidget == null) {
        return layout.copy(dockWidget = item, dockWidgetRows = from.h.coerceIn(Layout.DOCK_WIDGET_ROWS))
    }
    if (from.page == null && item.isIcon && layout.dock.size < layout.dockCapacity) {
        val at = from.index.coerceAtMost(layout.dock.size)
        return layout.copy(dock = layout.dock.toMutableList().apply { add(at, item) })
    }
    fun size(steps: Int, most: Int) = ((steps * layout.unit + from.unit - 1) / from.unit).coerceIn(1, most)
    val w = size(from.w, layout.gridW)
    val h = size(from.h, layout.gridH)
    val page = layout.pages.indexOfFirst { it.id == from.page }
    if (page >= 0) {
        val spot = Placed(item, from.x * layout.unit / from.unit, from.y * layout.unit / from.unit, w, h)
        val free = spot.x + w <= layout.gridW && spot.y + h <= layout.gridH && layout.pages[page].items.none {
            it.overlaps(spot) && (!layout.overlap || (it.item.isIcon && item.isIcon))
        }
        if (free) return layout.copy(pages = layout.pages.mapIndexed { i, p -> if (i != page) p else {
            // At its old position in the list, which is also what lies on top where widgets overlap.
            p.copy(items = p.items.toMutableList().apply { add(from.index.coerceAtMost(size), spot) })
        } })
    }
    if (!gaps) return layout
    return LayoutOps.add(layout, item, w, h, if (page >= 0) page else layout.pages.lastIndex)
}

private fun Layout.topLevel(id: String): Item? =
    pages.firstNotNullOfOrNull { p -> p.items.firstOrNull { it.item.id == id }?.item } ?: dock.firstOrNull { it.id == id }
        ?: dockWidget?.takeIf { it.id == id }

private fun Layout.replaceTop(id: String, next: Item): Layout = copy(
    pages = pages.map { p -> p.copy(items = p.items.map { if (it.item.id == id) it.copy(item = next) else it }) },
    dock = dock.map { if (it.id == id) next else it },
    dockWidget = if (dockWidget?.id == id) next else dockWidget,
)
