package com.enzonic.home.feed

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** One row of the calendar provider's Instances table. */
data class RawEvent(
    val id: Long,
    val title: String,
    val begin: Long,
    val end: Long,
    val allDay: Boolean,
    val place: String?,
    val color: Int,
)

/** [day] is the date to list it under: its first day, or today when it started earlier. */
data class AgendaEvent(val event: RawEvent, val day: LocalDate, val first: LocalDate, val last: LocalDate)

const val AGENDA_DAYS = 7L

/** What an event without a title is called. */
const val NO_TITLE = "No title"

private fun date(millis: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()

/**
 * What is still to come in the next [days] days.
 * All-day events are stored from midnight to midnight UTC with the end not included, whatever the phone's zone.
 */
fun agenda(events: List<RawEvent>, zone: ZoneId, now: Long, days: Long = AGENDA_DAYS): List<AgendaEvent> {
    val today = date(now, zone)
    val until = today.plusDays(days)
    return events.mapNotNull { e ->
        val first: LocalDate
        val last: LocalDate
        if (e.allDay) {
            first = date(e.begin, ZoneOffset.UTC)
            last = maxOf(first, date(e.end, ZoneOffset.UTC).minusDays(1))
            if (last < today) return@mapNotNull null
        } else {
            if (e.end <= now && e.begin < now) return@mapNotNull null
            first = date(e.begin, zone)
            last = date(maxOf(e.begin, e.end - 1), zone)
        }
        if (first >= until) null else AgendaEvent(e, maxOf(first, today), first, last)
    }.sortedWith(compareBy({ it.day }, { !it.event.allDay }, { it.event.begin }, { it.event.title }))
}
