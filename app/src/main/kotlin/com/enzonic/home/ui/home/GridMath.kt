package com.enzonic.home.ui.home

import com.enzonic.home.model.PlateShape
import com.enzonic.home.model.StyleId
import kotlin.math.abs

/* The sums behind the grid and the dock, apart from the screen so that they can be tested. */

/** Where something dragged over the dock would go: at [index] of the whole dock, or into the icon at [over]. */
data class DockSpot(val index: Int, val over: Int?)

/**
 * [count] icons are in the dock without the dragged one, [columns] to a page. [fraction] is how far along the showing
 * [page] the finger is. A page spreads its icons evenly, and the middle of an icon takes the dragged one in.
 */
fun dockSpot(count: Int, columns: Int, page: Int, fraction: Float): DockSpot {
    val first = (page * columns).coerceIn(0, count)
    val shown = (count - first).coerceAtMost(columns)
    val at = fraction.coerceIn(0f, 1f) * shown.coerceAtLeast(1)
    val slot = at.toInt()
    val over = if (slot < shown && abs(at - slot - 0.5f) < 0.2f) first + slot else null
    return DockSpot(first + (at + 0.5f).toInt().coerceAtMost(shown), over)
}

/**
 * How many pages the dock shows for [shown] icons. While an icon is dragged and every page is full without it
 * ([others] icons), one more is offered to drop onto, up to [max].
 */
fun dockPageCount(shown: Int, others: Int, columns: Int, max: Int, dragging: Boolean): Int {
    val used = ((shown + columns - 1) / columns).coerceAtLeast(1)
    if (!dragging || others == 0 || others % columns != 0) return used
    return maxOf(used, minOf(others / columns + 1, max))
}

/** An icon of the chosen size, made smaller where its cell has no room for it and the [label] under it. All in dp. */
fun fitIcon(wanted: Float, cellWidth: Float, cellHeight: Float, label: Float): Float =
    minOf(wanted, cellWidth - 4f, cellHeight - label - 4f).coerceAtLeast(minOf(wanted, 20f))

/** How many of [wanted] label lines still leave room for an icon in a cell this tall. None means no label. All in dp. */
fun labelLines(cellHeight: Float, lineHeight: Float, wanted: Int): Int =
    (wanted downTo 1).firstOrNull { cellHeight - lineHeight * it - 5f - 4f >= 20f } ?: 0

/** What is drawn behind the dock. Left to the style, only the styles that are built on surfaces get a plate. */
fun dockPlate(chosen: PlateShape, style: StyleId): PlateShape = when {
    chosen != PlateShape.STYLE -> chosen
    style == StyleId.DASHBOARD -> PlateShape.CARD
    style == StyleId.MATERIAL_YOU -> PlateShape.PILL
    else -> PlateShape.NONE
}
