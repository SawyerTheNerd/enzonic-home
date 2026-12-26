package com.enzonic.home.ui.home.list

import com.enzonic.home.apps.Match
import com.enzonic.home.apps.PackageKey
import com.enzonic.home.model.ActionItem
import com.enzonic.home.model.AppItem
import com.enzonic.home.model.AppKey
import com.enzonic.home.model.FolderItem
import com.enzonic.home.model.IconItem
import com.enzonic.home.model.Item
import com.enzonic.home.model.Layout
import com.enzonic.home.model.LayoutOps
import com.enzonic.home.model.LinkItem
import com.enzonic.home.model.ShortcutItem
import com.enzonic.home.notifications.Notice
import kotlin.math.abs

/** The marks the edge always shows, so each letter stays where the thumb learned it. */
val Alphabet: List<String> = listOf("#") + ('A'..'Z').map { it.toString() }

/** The mark an app is filed under: its first letter without accents, or # for anything else. */
fun letterOf(label: String): String =
    Match.fold(label).firstOrNull()?.takeIf { it.isLetter() }?.uppercaseChar()?.toString() ?: "#"

data class Section<T>(val letter: String, val entries: List<T>)

/** Apps by mark, in the order of [marksFor]. Grouping, because the sort order and the folded letter can disagree. */
fun <T> sections(items: List<T>, label: (T) -> String): List<Section<T>> {
    val groups = items.groupBy { letterOf(label(it)) }
    return marksFor(groups.keys).mapNotNull { mark -> groups[mark]?.let { Section(mark, it) } }
}

/** The alphabet, plus the initials of other scripts after it. */
fun marksFor(present: Collection<String>): List<String> = Alphabet + present.filter { it !in Alphabet }.sorted()

/** Which section a mark leads to: its own, or the next one when no app starts with it. */
fun sectionFor(sections: List<String>, marks: List<String>, mark: String): Int {
    val at = marks.indexOf(mark)
    val found = sections.indexOfFirst { marks.indexOf(it) >= at }
    return if (found >= 0) found else sections.lastIndex
}

/** The apps whose notifications belong under an item. */
fun packagesOf(item: Item): Set<PackageKey> = when (item) {
    is AppItem -> setOf(PackageKey(item.app.pkg, item.app.user))
    is ShortcutItem -> setOf(PackageKey(item.pkg, item.user))
    is LinkItem -> setOf(PackageKey(item.pkg, item.user))
    is FolderItem -> item.items.flatMapTo(mutableSetOf()) { packagesOf(it) }
    else -> emptySet()
}

/** The notification to show under a row. Locked apps arrive masked and show nothing. */
fun newestNotice(notices: List<Notice>, packages: Set<PackageKey>): Notice? {
    val mine = notices.filter { it.pkg in packages && !it.isOngoing && it.media == null && !it.masked }
    val grouped = mine.filter { !it.isGroupSummary }.mapTo(mutableSetOf()) { it.pkg to it.group }
    return mine.filter { (!it.isGroupSummary || (it.pkg to it.group) !in grouped) && (it.title.isNotBlank() || it.text.isNotBlank()) }
        .maxByOrNull { it.time }
}

/** Most used first. Ties keep the order of the layout. */
fun byUse(items: List<Item>, used: Map<String, Long>): List<Item> =
    items.sortedByDescending { item -> packagesOf(item).sumOf { used[it.pkg] ?: 0L } }

/**
 * How many single steps move [id] to the place of the row at [to]. Counted in [full], because hidden items take places
 * there that the rows on screen do not show.
 */
fun reorderSteps(full: List<String>, visible: List<String>, id: String, to: Int): Int {
    val target = visible.getOrNull(to) ?: return 0
    val from = full.indexOf(id)
    val there = full.indexOf(target)
    return if (from < 0 || there < 0) 0 else there - from
}

/**
 * Moves the favourite [id] to the place of the row at [to]. It changes places with one row of [visible] after another, so
 * whatever has no row there (a folder, a hidden app, a widget) stays exactly where it is.
 */
fun moveFavourite(layout: Layout, id: String, visible: List<String>, to: Int): Layout {
    val from = visible.indexOf(id)
    if (from < 0 || to !in visible.indices) return layout
    val passed = if (to > from) from + 1..to else from - 1 downTo to
    return passed.fold(layout) { now, next ->
        // No steps past a row that has gone from the layout meanwhile.
        val steps = reorderSteps(LayoutOps.favourites(now).map { it.id }, visible, id, next)
        LayoutOps.nudge(now, id, steps, across = true)
    }
}

/**
 * An app among the favourites. [app] is what it is called now and [stored] what the layout has, which differ once an
 * update renamed it. [place] says where it is when it has no place of its own in the order.
 */
data class ChosenFavourite(val id: String, val app: AppKey, val stored: AppKey, val place: String? = null)

/** The apps with a place of their own, in the order of the list, then those inside folders. */
fun chosenFavourites(layout: Layout, hidden: Set<AppKey>, resolve: (AppKey) -> AppKey = { it }): List<ChosenFavourite> {
    val items = LayoutOps.favourites(layout).mapNotNull { withoutHidden(it, hidden, resolve) }
    val own = items.filterIsInstance<AppItem>().map { ChosenFavourite(it.id, resolve(it.app), it.app) }
    val inside = items.filterIsInstance<FolderItem>().flatMap { folder ->
        folder.items.filterIsInstance<AppItem>().map { ChosenFavourite(it.id, resolve(it.app), it.app, placeIn(folder, it)) }
    }
    return own + inside
}

private fun placeIn(folder: FolderItem, app: AppItem) = when {
    folder.name.isBlank() || folder.name == "Folder" -> "In a folder"
    // A pop-up is named after its first app, which would then be in itself.
    folder.cover && folder.items.first().id == app.id -> "Has a pop-up"
    else -> "In ${folder.name}"
}

/** Where a row dragged by [offset] pixels from place [from] would land: past the middle of a neighbour takes its place. */
fun dropIndex(heights: List<Int>, from: Int, offset: Float): Int {
    var at = from
    var left = abs(offset)
    val step = if (offset < 0) -1 else 1
    while (at + step in heights.indices && left > heights[at + step] / 2f) {
        at += step
        left -= heights[at]
    }
    return at
}

/** The item without anything that opens a hidden app, or null when nothing is left of it. */
fun withoutHidden(item: Item, hidden: Set<AppKey>, resolve: (AppKey) -> AppKey = { it }): Item? {
    fun gone(pkg: String, user: Long) = hidden.any { it.pkg == pkg && it.user == user }
    return when (item) {
        // An app whose activity was renamed by an update is still the hidden one.
        is AppItem -> item.takeIf { it.app !in hidden && resolve(it.app) !in hidden }
        is ShortcutItem -> item.takeIf { !gone(it.pkg, it.user) }
        is LinkItem -> item.takeIf { !gone(it.pkg, it.user) }
        is ActionItem -> item.takeIf { it.action.app !in hidden }
        is FolderItem -> item.items.mapNotNull { withoutHidden(it, hidden, resolve) as IconItem? }
            .takeIf { it.isNotEmpty() || item.wide.isNotEmpty() }?.let {
                // A pop-up carries the name of the app it was made for.
                val named = item.cover && item.items.isNotEmpty() && it.firstOrNull()?.id != item.items.first().id
                item.copy(items = it, name = if (named) "Folder" else item.name)
            }
        else -> item
    }
}

/** The apps a set of favourites already leads to, also from inside folders. */
fun appsIn(items: List<Item>, resolve: (AppKey) -> AppKey = { it }): Set<AppKey> = items.flatMapTo(mutableSetOf()) { item ->
    when (item) {
        is AppItem -> listOf(item.app, resolve(item.app))
        is ActionItem -> listOfNotNull(item.action.app, item.action.app?.let(resolve))
        is FolderItem -> appsIn(item.items, resolve)
        else -> emptyList()
    }
}

/** Up to five suggestions, fewer when the row is too narrow to give each a 48 dp target and its padding. */
fun suggestionSlots(widthDp: Float): Int = (widthDp / 52f).toInt().coerceIn(1, 5)

/** How to reach all apps without the alphabet, which depends on what a swipe up is set to. */
fun allAppsHint(swipeUpOpens: Boolean): String = if (swipeUpOpens) {
    "Swipe up on Home for all apps, from the end of the list if it scrolls. This works with the corner button off too."
} else {
    "For all apps, touch and hold an empty part of Home, then tap All apps."
}

/**
 * How far a finger has pushed up past the end of the favourites, as a negative number. [leftover] is what the list could
 * not scroll; anything else starts the count again.
 */
fun pushedPast(total: Float, leftover: Float): Float = if (leftover < 0f) total + leftover else 0f

/**
 * How far to scroll in one frame while a row is dragged, so that a long list can be reordered. [rowTop] is where the
 * row shows in the view and [moved] how far the finger has moved; it only scrolls the way the finger went.
 */
fun edgeScroll(rowTop: Float, rowHeight: Int, viewHeight: Int, moved: Float, zone: Float, max: Float): Float = when {
    moved < 0 && rowTop < zone -> -max * ((zone - rowTop) / zone).coerceAtMost(1f)
    moved > 0 && rowTop + rowHeight > viewHeight - zone ->
        max * ((rowTop + rowHeight - (viewHeight - zone)) / zone).coerceAtMost(1f)
    else -> 0f
}
