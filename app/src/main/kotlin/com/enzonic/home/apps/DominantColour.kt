package com.enzonic.home.apps

private const val HUES = 12
private const val SEEN = 128
private const val COLOURFUL = 0.25f

private class Sum {
    var weight = 0f
    var red = 0f
    var green = 0f
    var blue = 0f

    fun add(r: Int, g: Int, b: Int, w: Float) {
        weight += w
        red += r * w
        green += g * w
        blue += b * w
    }

    fun colour() = 0xFF shl 24 or ((red / weight).toInt() shl 16) or ((green / weight).toInt() shl 8) or (blue / weight).toInt()
}

/**
 * The colour an icon reads as, from its ARGB [pixels]: the strongest hue, or the plain average when the icon is grey.
 * Null when there is nothing to see. A mean of everything would turn most icons brown.
 */
fun dominantColour(pixels: IntArray): Int? {
    val hues = Array(HUES) { Sum() }
    val all = Sum()
    for (pixel in pixels) {
        if (pixel ushr 24 < SEEN) continue
        val r = pixel shr 16 and 0xFF
        val g = pixel shr 8 and 0xFF
        val b = pixel and 0xFF
        all.add(r, g, b, 1f)
        val max = maxOf(r, g, b)
        val range = max - minOf(r, g, b)
        if (max == 0 || range.toFloat() / max < COLOURFUL) continue
        val sixth = when (max) {
            r -> ((g - b).toFloat() / range + 6f) % 6f
            g -> (b - r).toFloat() / range + 2f
            else -> (r - g).toFloat() / range + 4f
        }
        hues[(sixth * HUES / 6f).toInt().coerceIn(0, HUES - 1)].add(r, g, b, range / 255f)
    }
    if (all.weight == 0f) return null
    val best = hues.maxBy { it.weight }
    // A few coloured pixels on a grey icon don't make it that colour.
    return if (best.weight > all.weight * 0.05f) best.colour() else all.colour()
}
