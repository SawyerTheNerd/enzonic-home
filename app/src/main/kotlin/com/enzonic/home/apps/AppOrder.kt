package com.enzonic.home.apps

import com.enzonic.home.model.AppItem
import com.enzonic.home.model.AppKey
import com.enzonic.home.model.AppSort
import com.enzonic.home.model.FolderItem
import com.enzonic.home.model.Layout
import com.enzonic.home.model.LayoutOps
import com.enzonic.home.model.Side
import com.enzonic.home.search.Opened

/**
 * Orders apps that already come sorted by name, as [AppRepository.apps] does. Sorting is stable, so apps that tie
 * stay in name order. [opens] is how often an app was opened on this phone.
 */
fun <T> sortApps(byName: List<T>, sort: AppSort, installed: (T) -> Long, opens: (T) -> Int): List<T> = when (sort) {
    AppSort.NAME -> byName
    AppSort.NEWEST -> byName.sortedByDescending(installed)
    AppSort.USE -> byName.sortedByDescending(opens)
}

/** The most opened of [items], the later opened first among equals. [history] is newest first. */
fun <T> suggestedApps(items: List<T>, key: (T) -> AppKey, history: List<Opened>, leftOut: Collection<AppKey>, max: Int): List<T> {
    val byKey = items.associateBy(key)
    val skip = leftOut.toHashSet()
    return history.sortedByDescending { it.count }.filter { it.app !in skip }.mapNotNull { byKey[it.app] }.take(max)
}

/** The letter a name is filed under, "#" for anything that doesn't start with one. */
fun letterOf(name: String): String = Match.fold(name).firstOrNull()?.takeIf { it.isLetter() }?.uppercase() ?: "#"

/** Where each letter first appears in [names], in the order met. [offset] counts the entries in front of them. */
fun letterStarts(names: List<String>, offset: Int = 0): Map<String, Int> {
    val starts = LinkedHashMap<String, Int>()
    names.forEachIndexed { i, name -> starts.getOrPut(letterOf(name)) { i + offset } }
    return starts
}

/** The letter in force at [index], null above the first one. */
fun letterAt(starts: Map<String, Int>, index: Int): String? {
    var found: String? = null
    var best = -1
    for ((letter, start) in starts) {
        if (start in (best + 1)..index) {
            found = letter
            best = start
        }
    }
    return found
}

/** The edges all apps puts its letters on. */
fun letterSides(side: Side): List<Side> = when (side) {
    Side.BOTH -> listOf(Side.LEFT, Side.RIGHT)
    else -> listOf(side)
}

/** An icon for each of [keys], in the first gaps from [fromPage] on. */
fun addedToHome(layout: Layout, keys: List<AppKey>, fromPage: Int): Layout =
    keys.fold(layout) { now, key -> LayoutOps.add(now, AppItem(app = key), fromPage = fromPage) }

/** One folder holding [keys]. Fewer than two make no folder, since Home would turn it back into an icon. */
fun folderOnHome(layout: Layout, keys: List<AppKey>, fromPage: Int): Layout =
    if (keys.size < 2) layout else LayoutOps.add(layout, FolderItem(items = keys.map { AppItem(app = it) }), fromPage = fromPage)

fun pagesFor(entries: Int, perPage: Int): Int {
    val per = perPage.coerceAtLeast(1)
    return if (entries <= 0) 1 else (entries + per - 1) / per
}

/** The page an endless pager is showing, which counts on past the last one and back before the first. */
fun wrapPage(raw: Int, pages: Int): Int = Math.floorMod(raw, pages.coerceAtLeast(1))
