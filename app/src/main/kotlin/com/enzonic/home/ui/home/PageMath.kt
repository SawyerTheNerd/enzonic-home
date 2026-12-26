package com.enzonic.home.ui.home

import com.enzonic.home.model.Layout
import com.enzonic.home.model.PageEffect
import com.enzonic.home.model.children
import kotlin.math.abs

/**
 * Where the feed and the [pages] home pages sit in the pager. Endless scrolling adds a copy of the first page after the
 * last one and, when there is no feed, a copy of the last one before the first. The pager jumps from a copy to the real
 * page once it is still, so it never needs a huge page count.
 */
data class PageSlots(val feed: Boolean, val pages: Int, val endless: Boolean) {
    private val copies = endless && pages > 1
    private val lead = if (feed || copies) 1 else 0
    val size = lead + pages + if (copies) 1 else 0

    fun indexOf(page: Int): Int = lead + page.coerceIn(0, (pages - 1).coerceAtLeast(0))

    fun isFeed(index: Int): Boolean = feed && index == 0

    fun isCopy(index: Int): Boolean = !isFeed(index) && index - lead !in 0 until pages

    /** The home page shown at [index]; the feed counts as the first one. */
    fun pageAt(index: Int): Int = when {
        isFeed(index) -> 0
        !isCopy(index) -> index - lead
        index < lead -> pages - 1
        else -> 0
    }

    /** Where a turn by a dragged item may go: real pages only. */
    fun canDragTo(index: Int): Boolean = index - lead in 0 until pages

    /** How far along the home pages [position] (pager page plus fraction) is, for the wallpaper: 0 to 1. */
    fun wallpaperX(position: Float): Float {
        if (pages < 2) return 0.5f
        val p = position - lead
        val last = pages - 1f
        return when {
            // Between a copy and its neighbour the wallpaper runs all the way back, so the jump doesn't show.
            p > last && copies -> (1f - (p - last)).coerceIn(0f, 1f)
            p < 0f && copies && !feed -> (-p).coerceIn(0f, 1f)
            else -> (p / last).coerceIn(0f, 1f)
        }
    }
}

/** How one page is drawn while it is some way from the front. [shiftX] is a fraction of the width. */
data class PageTransform(
    val alpha: Float = 1f,
    val scale: Float = 1f,
    val rotationY: Float = 0f,
    val rotationZ: Float = 0f,
    val shiftX: Float = 0f,
    val pivotX: Float = 0.5f,
    val pivotY: Float = 0.5f,
)

/** [offset] is positive for a page that has left to the left. A page at rest, or a whole page away, is left alone. */
fun pageTransform(effect: PageEffect, offset: Float): PageTransform {
    val away = abs(offset)
    if (away == 0f || away >= 1f) return PageTransform()
    return when (effect) {
        PageEffect.SLIDE -> PageTransform()
        PageEffect.FADE -> PageTransform(alpha = 1f - away, shiftX = offset)
        PageEffect.ZOOM -> PageTransform(alpha = 1f - away * 0.6f, scale = 1f - away * 0.25f)
        PageEffect.CUBE -> PageTransform(rotationY = -90f * offset, pivotX = if (offset > 0f) 1f else 0f)
        PageEffect.FLIP -> PageTransform(alpha = if (away < 0.5f) 1f else 0f, rotationY = -180f * offset, shiftX = offset)
        // The page on the left stays put and sinks while the next one slides over it.
        PageEffect.CARDS ->
            if (offset > 0f) PageTransform(alpha = 1f - offset, scale = 1f - offset * 0.2f, shiftX = offset) else PageTransform()
        PageEffect.TURN -> PageTransform(rotationZ = -15f * offset, pivotY = 1f)
    }
}

/** Icon scale and whether names fit, for a grid cell [cell] dp high, as on a phone held sideways. */
fun fitIcons(cell: Float, iconScale: Float, baseIcon: Float, labels: Boolean): Pair<Float, Boolean> {
    val named = labels && cell >= baseIcon * iconScale + 22f
    val room = cell - if (named) 22f else 6f
    return (room / baseIcon).coerceAtLeast(0.4f).coerceAtMost(iconScale) to named
}

/** What a change of grid did to the things on it, in words, or null when nothing had to give way. */
fun whatMoved(before: Layout, after: Layout): String? {
    fun places(layout: Layout) = layout.pages.flatMap { page -> page.items.map { it.item.id to (page.id to it) } }.toMap()
    val old = places(before)
    var moved = 0
    var smaller = 0
    for ((id, place) in places(after)) {
        val (page, now) = place
        val (was, then) = old[id] ?: continue
        fun cells(n: Int, layout: Layout) = n.toFloat() / layout.unit
        if (page != was || cells(now.x, after) != cells(then.x, before) || cells(now.y, after) != cells(then.y, before)) moved++
        if (cells(now.w, after) < cells(then.w, before) || cells(now.h, after) < cells(then.h, before)) smaller++
    }
    // Nothing should ever leave the pages; if it did, saying nothing would hide it.
    val kept = after.allItems().flatMap { listOf(it) + it.children }.map { it.id }.toSet()
    val lost = old.keys.count { it !in kept }
    val added = after.pages.size - before.pages.size
    val parts = listOfNotNull(
        if (moved > 0) "Moved ${count(moved, "thing")} to fit." else null,
        if (smaller > 0) "${count(smaller, "item")} got smaller." else null,
        if (added > 0) "Added ${count(added, "page")}." else null,
        if (lost > 0) "${count(lost, "thing")} didn't fit." else null,
    )
    return parts.joinToString(" ").ifEmpty { null }
}

private fun count(n: Int, word: String) = if (n == 1) "1 $word" else "$n ${word}s"
