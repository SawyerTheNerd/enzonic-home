package com.enzonic.home.feed

import java.time.LocalDate

/**
 * When an event is, in words. An event that began on an earlier day says when it ends,
 * so yesterday's start time is never read as today's.
 */
fun eventWhen(event: AgendaEvent, day: (LocalDate) -> String, date: (LocalDate) -> String, time: (Long) -> String): String {
    val listed = day(event.day)
    val raw = event.event
    return when {
        raw.allDay && event.last > event.day -> "$listed, all day until ${date(event.last)}"
        raw.allDay -> "$listed, all day"
        event.first < event.day && event.last > event.day -> "$listed, until ${date(event.last)}"
        event.first < event.day -> "$listed, until ${time(raw.end)}"
        else -> "$listed, ${time(raw.begin)}"
    }
}

/** How many of [heights], taken in order, fit whole into [available]. */
fun fitCount(heights: List<Int>, available: Int): Int {
    var used = 0L
    var count = 0
    for (height in heights) {
        used += height
        if (used > available) break
        count++
    }
    return count
}

/** How long ago something happened, in the largest unit that reads well. */
fun agoText(millis: Long): String {
    val minutes = (millis / 60_000).coerceAtLeast(0)
    return when {
        minutes < 60 -> "$minutes min ago"
        minutes < 48 * 60 -> "${minutes / 60} h ago"
        else -> "${minutes / (24 * 60)} days ago"
    }
}
