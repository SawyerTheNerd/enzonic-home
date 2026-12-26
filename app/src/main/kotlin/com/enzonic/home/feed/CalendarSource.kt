package com.enzonic.home.feed

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Instances
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.ZoneId

data class CalendarInfo(val id: Long, val name: String, val account: String, val color: Int)

/** The coming week's events, read again whenever a calendar changes. Null when they can't be read. */
fun calendarEvents(context: Context, hidden: List<Long>): Flow<List<RawEvent>?> = callbackFlow {
    val observer = object : ContentObserver(null) {
        override fun onChange(selfChange: Boolean) {
            trySend(Unit)
        }
    }
    runCatching { context.contentResolver.registerContentObserver(CalendarContract.CONTENT_URI, true, observer) }
    trySend(Unit)
    awaitClose { context.contentResolver.unregisterContentObserver(observer) }
}.conflate().map { readEvents(context, hidden.toSet()) }.flowOn(Dispatchers.IO)

/** Up to [limit] events of the coming [days] days, null when they can't be read. Call off the main thread. */
fun readEvents(context: Context, hidden: Set<Long>, days: Long = AGENDA_DAYS, limit: Int = 200): List<RawEvent>? = try {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    // A day of slack on both sides: all-day events are stored in UTC.
    val from = today.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val to = today.plusDays(days + 1).atStartOfDay(zone).toInstant().toEpochMilli()
    val uri = Instances.CONTENT_URI.buildUpon().also {
        ContentUris.appendId(it, from)
        ContentUris.appendId(it, to)
    }.build()
    val columns = arrayOf(
        Instances.EVENT_ID, Instances.TITLE, Instances.BEGIN, Instances.END, Instances.ALL_DAY,
        Instances.EVENT_LOCATION, Instances.DISPLAY_COLOR, Instances.CALENDAR_ID,
        Instances.SELF_ATTENDEE_STATUS, Instances.STATUS,
    )
    context.contentResolver.query(uri, columns, "${Calendars.VISIBLE} = 1", null, "${Instances.BEGIN} ASC")?.use { c ->
        buildList {
            while (c.moveToNext() && size < limit) {
                if (c.getLong(7) in hidden) continue
                // Declined or called off: not something still to go to. A missing value reads as 0, which is neither.
                if (c.getInt(8) == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED) continue
                if (c.getInt(9) == CalendarContract.Events.STATUS_CANCELED) continue
                add(
                    RawEvent(
                        c.getLong(0),
                        c.getString(1)?.takeIf { it.isNotBlank() } ?: NO_TITLE,
                        c.getLong(2),
                        c.getLong(3),
                        c.getInt(4) == 1,
                        c.getString(5)?.takeIf { it.isNotBlank() },
                        c.getInt(6),
                    ),
                )
            }
        }
    }
} catch (e: RuntimeException) {
    Log.w("Feed", "Could not read the calendar", e)
    null
}

/** Every calendar on the phone, for choosing which to show. Call off the main thread. */
fun calendarList(context: Context): List<CalendarInfo> = try {
    val columns = arrayOf(Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.ACCOUNT_NAME, Calendars.CALENDAR_COLOR)
    context.contentResolver.query(Calendars.CONTENT_URI, columns, "${Calendars.VISIBLE} = 1", null, Calendars.CALENDAR_DISPLAY_NAME)?.use { c ->
        buildList {
            while (c.moveToNext()) add(CalendarInfo(c.getLong(0), c.getString(1) ?: "Calendar", c.getString(2).orEmpty(), c.getInt(3)))
        }
    }.orEmpty()
} catch (e: RuntimeException) {
    Log.w("Feed", "Could not list calendars", e)
    emptyList()
}
