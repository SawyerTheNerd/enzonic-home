package com.enzonic.home.ui.home

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntOffset
import kotlin.math.max
import kotlin.math.min

/** Where an item's menu goes. [OVER] is only for something so big that there is no room around it. */
enum class MenuSide { ABOVE, BELOW, LEFT, RIGHT, OVER }

/** The side and the largest size the menu may take there, in px. */
data class MenuRoom(val side: MenuSide, val width: Int, val maxHeight: Int)

/**
 * Chooses a side from the room around [anchor] alone, never from the menu's own height, so the menu does not jump when
 * shortcuts and notifications arrive late. [safe] is the screen without the system bars.
 */
fun menuRoom(anchor: Rect, safe: Rect, width: Int, gap: Int, minHeight: Int, preferred: Int): MenuRoom {
    val fit = min(width, safe.width.toInt())
    val above = (anchor.top - safe.top).toInt() - gap
    val below = (safe.bottom - anchor.bottom).toInt() - gap
    if (max(above, below) >= minHeight) {
        return if (above >= preferred || above >= below) MenuRoom(MenuSide.ABOVE, fit, above) else MenuRoom(MenuSide.BELOW, fit, below)
    }
    val left = (anchor.left - safe.left).toInt() - gap
    val right = (safe.right - anchor.right).toInt() - gap
    // Beside the item the menu may be narrower, but not so narrow that words break apart.
    if (max(left, right) >= fit * 2 / 3) {
        return MenuRoom(if (right >= left) MenuSide.RIGHT else MenuSide.LEFT, min(fit, max(left, right)), safe.height.toInt())
    }
    return MenuRoom(MenuSide.OVER, fit, safe.height.toInt())
}

/** The top left corner of a menu of [width] by [height] in [room]. */
fun menuOffset(room: MenuRoom, anchor: Rect, safe: Rect, width: Int, height: Int, gap: Int): IntOffset {
    fun inside(value: Int, from: Float, to: Float, size: Int) = value.coerceIn(from.toInt(), max(from.toInt(), to.toInt() - size))
    val centred = inside(anchor.center.x.toInt() - width / 2, safe.left, safe.right, width)
    val level = inside(anchor.top.toInt(), safe.top, safe.bottom, height)
    return when (room.side) {
        MenuSide.ABOVE -> IntOffset(centred, anchor.top.toInt() - gap - height)
        MenuSide.BELOW -> IntOffset(centred, anchor.bottom.toInt() + gap)
        MenuSide.LEFT -> IntOffset(anchor.left.toInt() - gap - width, level)
        MenuSide.RIGHT -> IntOffset(anchor.right.toInt() + gap, level)
        MenuSide.OVER -> IntOffset(centred, inside(anchor.center.y.toInt() - height / 2, safe.top, safe.bottom, height))
    }
}
