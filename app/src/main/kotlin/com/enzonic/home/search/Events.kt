package com.enzonic.home.search

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.CalendarContract
import com.enzonic.home.apps.Match
import com.enzonic.home.feed.AgendaEvent
import com.enzonic.home.feed.NO_TITLE
import com.enzonic.home.feed.RawEvent
import com.enzonic.home.feed.agenda
import com.enzonic.home.feed.readEvents
import java.time.ZoneId

const val EVENT_SEARCH_DAYS = 60L
private const val EVENT_LIMIT = 3
private const val MOST_READ = 3000

/**
 * Events named like [query] that are still to come in the next [EVENT_SEARCH_DAYS] days, soonest first.
 * A repeating event is listed once, at its next time.
 */
fun matchEvents(events: List<RawEvent>, query: String, zone: ZoneId, now: Long): List<AgendaEvent> {
    if (query.trim().length < 2) return emptyList()
    // A repeating event comes many times over, so each title is scored once.
    val scored = HashMap<String, Boolean>()
    val named = events.filter { it.title != NO_TITLE && scored.getOrPut(it.title) { Match.score(it.title, query) > 0 } }
    return agenda(named, zone, now, EVENT_SEARCH_DAYS).distinctBy { it.event.id }.take(EVENT_LIMIT)
}

/**
 * Whether events may show in search. [openers] are the apps that would open one, [kept] the hidden and locked apps:
 * a title alone can tell what the lock is there to keep.
 */
fun eventsMayShow(openers: Collection<String>, kept: Set<String>): Boolean = openers.none { it in kept }

/** Opens one event in the calendar app. */
fun eventIntent(id: Long): Intent = Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id))

/** The packages Android would open an event with: the one chosen for it, or all that can. Call off the main thread. */
fun eventOpeners(context: Context): List<String> = runCatching {
    val manager = context.packageManager
    // Any number will do: Android picks the app by the kind of thing, not by which event.
    val intent = eventIntent(1)
    val all = manager.queryIntentActivities(intent, 0).map { it.activityInfo.packageName }
    val chosen = manager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
    // With nothing chosen Android answers with its own chooser, which is not in the list.
    if (chosen != null && chosen in all) listOf(chosen) else all
}.getOrDefault(emptyList())

/** The events [matchEvents] looks through. Needs calendar access. Call off the main thread. */
fun searchableEvents(context: Context, hidden: Set<Long>): List<RawEvent> =
    readEvents(context, hidden, EVENT_SEARCH_DAYS, MOST_READ).orEmpty()
