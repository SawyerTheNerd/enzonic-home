package com.enzonic.home.focus

import com.enzonic.home.model.AppKey
import com.enzonic.home.model.FolderItem
import com.enzonic.home.model.IconItem
import com.enzonic.home.model.Item
import com.enzonic.home.model.Layout
import com.enzonic.home.model.LayoutOps
import com.enzonic.home.ui.home.shownItems

/**
 * [layout] without what opens the hidden app [key], wherever it sits. Only pages this empties are dropped.
 * The same instance comes back when there was nothing to take out.
 */
fun withoutHiddenApp(layout: Layout, key: AppKey, resolve: (AppKey) -> AppKey = { it }): Layout {
    val hidden = setOf(key)
    fun gone(item: IconItem) = shownItems(listOf(item), hidden, resolve).isEmpty()
    if (layout.allItems().none { it is IconItem && gone(it) }) return layout
    return layout.takeOut { it is IconItem && gone(it) }
}

/** This layout without the items that are [gone], and without the pages that empties. */
fun Layout.takeOut(gone: (Item) -> Boolean): Layout {
    // A pop-up carries the name of the app it was made for, and it stays when it holds something else too.
    val unnamed = mapItems {
        if (it is FolderItem && it.cover && it.items.firstOrNull()?.let(gone) == true) it.copy(name = "Folder") else it
    }
    return LayoutOps.dropEmptied(this, LayoutOps.tidy(unnamed.mapItems { if (gone(it)) null else it }))
}

/**
 * [hidden] with entries whose activity an update has renamed moved to the app's name in [installed],
 * so the app stays hidden. Entries for apps that are not there are kept as they are.
 */
fun followRenamed(hidden: Set<AppKey>, installed: List<AppKey>): Set<AppKey> = hidden.map { key ->
    if (key in installed) key else installed.firstOrNull { it.pkg == key.pkg && it.user == key.user } ?: key
}.toSet()
