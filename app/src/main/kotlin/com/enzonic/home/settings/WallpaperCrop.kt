package com.enzonic.home.settings

import kotlin.math.sqrt

/** How far a photo can be zoomed in, against the size at which it just fills the screen. */
const val MOST_ZOOM = 4f

/** Pixels kept of a photo. Android refuses to draw more than 100 MB at once, and a photo in deep colour takes 8 bytes each. */
private const val MOST_PIXELS = 12_000_000L

/** Which part of a photo fills the screen: its middle as a share of the photo, and how far it is zoomed in. */
data class PhotoCut(val x: Float = 0.5f, val y: Float = 0.5f, val zoom: Float = 1f)

/** A part of a photo, in the photo's own pixels. */
data class PhotoArea(val left: Float, val top: Float, val width: Float, val height: Float) {
    val right get() = left + width
    val bottom get() = top + height
}

/**
 * Lays a photo over a screen so that no edge is ever left bare. It knows the screen only by its shape and size, so the
 * small preview and the wallpaper itself are cut alike.
 */
class PhotoFit(val width: Int, val height: Int, screenWidth: Int, screenHeight: Int) {
    private val cover = maxOf(screenWidth.toFloat() / width, screenHeight.toFloat() / height)
    private val widest = (screenWidth / cover).coerceAtMost(width.toFloat())
    private val tallest = (screenHeight / cover).coerceAtMost(height.toFloat())

    fun area(cut: PhotoCut): PhotoArea {
        val zoom = cut.zoom.coerceIn(1f, MOST_ZOOM)
        val w = widest / zoom
        val h = tallest / zoom
        return PhotoArea(
            (cut.x * width - w / 2).coerceIn(0f, width - w),
            (cut.y * height - h / 2).coerceIn(0f, height - h),
            w, h,
        )
    }

    /**
     * [cut] after two fingers around [atX], [atY] zoomed by [zoomBy] and moved by [byX], [byY], all as shares of the
     * screen. What was under the fingers stays under them, up to the photo's edges.
     */
    fun change(cut: PhotoCut, zoomBy: Float = 1f, byX: Float = 0f, byY: Float = 0f, atX: Float = 0.5f, atY: Float = 0.5f): PhotoCut {
        val before = area(cut)
        val zoom = (cut.zoom * zoomBy).coerceIn(1f, MOST_ZOOM)
        val w = widest / zoom
        val h = tallest / zoom
        val left = before.left + atX * before.width - (atX + byX) * w
        val top = before.top + atY * before.height - (atY + byY) * h
        // Kept as it is shown and not as it was asked for, so the way back from an edge starts at once.
        val after = area(PhotoCut((left + w / 2) / width, (top + h / 2) / height, zoom))
        return PhotoCut((after.left + w / 2) / width, (after.top + h / 2) / height, zoom)
    }
}

/**
 * The size to open a photo at: enough to zoom in to twice without loss, but never larger than it is and never more than
 * fits in memory.
 */
fun photoSize(width: Int, height: Int, screenWidth: Int, screenHeight: Int): Pair<Int, Int> {
    val cover = maxOf(screenWidth.toDouble() / width, screenHeight.toDouble() / height)
    // Long arithmetic, since the pixels of a large panorama overflow an Int.
    val fits = sqrt(MOST_PIXELS.toDouble() / (width.toLong() * height))
    val scale = minOf(1.0, cover * 2, fits)
    return (width * scale).toInt().coerceAtLeast(1) to (height * scale).toInt().coerceAtLeast(1)
}
