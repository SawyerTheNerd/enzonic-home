package com.enzonic.home.focus

private const val HALF_HOUR = 30 * 60_000L
private const val HOUR = 60 * 60_000L

/** The top of the screen time chart: half an hour for a quiet week, else the next whole hour above the longest day. */
fun chartTop(longest: Long): Long = if (longest <= HALF_HOUR) HALF_HOUR else (longest + HOUR - 1) / HOUR * HOUR

/** How much of the chart's height a day takes. A day with any use at all stays visible. */
fun barFraction(time: Long?, top: Long): Float {
    if (time == null || time <= 0 || top <= 0) return 0f
    return (time.toFloat() / top).coerceIn(0.02f, 1f)
}
