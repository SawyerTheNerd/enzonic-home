package com.enzonic.home.ui.feed

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.feed.AgendaEvent
import com.enzonic.home.feed.RawEvent
import com.enzonic.home.feed.agenda
import com.enzonic.home.feed.calendarEvents
import com.enzonic.home.feed.eventWhen
import com.enzonic.home.ui.Access
import com.enzonic.home.ui.home.HomeState
import com.enzonic.home.ui.rememberPermission
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map

/** [events] is null when the calendar could not be read. */
private class Read(val events: List<RawEvent>?)

/** What the calendar says, held apart from the list so the feed keeps it while the list is scrolled away. */
internal class Upcoming(val access: Access, val read: Boolean, val events: List<AgendaEvent>?, val today: LocalDate)

@Composable
internal fun rememberUpcoming(state: HomeState): Upcoming {
    val access = rememberPermission(Manifest.permission.READ_CALENDAR)
    val config by state.graph.feed.config.state.collectAsStateWithLifecycle()
    val context = LocalContext.current.applicationContext
    val now = rememberNow()
    val today = today(now)
    val flow = remember(access.granted, config.hiddenCalendars, today) {
        if (access.granted) calendarEvents(context, config.hiddenCalendars).map(::Read) else emptyFlow()
    }
    val read by flow.collectAsStateWithLifecycle(null as Read?)
    val raw = read?.events
    val events = remember(raw, now) { raw?.let { agenda(it, ZoneId.systemDefault(), now) } }
    return Upcoming(access, read != null, events, today)
}

/** The coming events: as many as fit in a panel, up to eight in the feed. */
@Composable
internal fun Agenda(state: HomeState, full: Boolean, modifier: Modifier = Modifier, upcoming: Upcoming = rememberUpcoming(state)) {
    val box = if (full) modifier.fillMaxWidth() else modifier.fillMaxSize()
    val events = upcoming.events
    when {
        !upcoming.access.granted -> PanelNote("Allow the calendar to see your next events", box, "Allow", upcoming.access.ask)
        !upcoming.read -> PanelNote("Loading events", box)
        events == null -> PanelNote("Couldn't read the calendar. Check that a calendar app is set up.", box)
        events.isEmpty() -> PanelNote("Nothing in the next 7 days", box, "Open calendar") { openCalendar(state) }
        full -> Column(box) { events.take(8).forEach { EventRow(state, it, upcoming.today) } }
        else -> BoxWithConstraints(box) {
            // No heading here, so one row is enough to show an event as it is.
            if (maxWidth < 120.dp || maxHeight < 48.dp) {
                val next = events.first()
                val time = whenText(LocalContext.current, next, upcoming.today)
                Glance(next.event.title, time, "Open the calendar") { openCalendar(state) }
            } else {
                Fit { events.take(20).forEach { EventRow(state, it, upcoming.today) } }
            }
        }
    }
}

private fun whenText(context: Context, item: AgendaEvent, today: LocalDate): String =
    eventWhen(item, { dayName(it, today) }, { formatDate(it, "dMMM") }, { formatTime(context, it) })

@Composable
private fun EventRow(state: HomeState, item: AgendaEvent, today: LocalDate) {
    val context = LocalContext.current
    val event = item.event
    val time = whenText(context, item, today)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Open the event", role = Role.Button) {
                val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, event.id)
                val intent = Intent(Intent.ACTION_VIEW, uri)
                    .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, event.begin)
                    .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, event.end)
                state.openIntent(intent, "No calendar app found")
            }
            .heightIn(min = 48.dp)
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(4.dp).height(32.dp).clip(CircleShape).background(Color(event.color or 0xFF000000.toInt())))
        Column(Modifier.weight(1f)) {
            Text(event.title, style = MaterialTheme.typography.bodyMedium.onPanel(), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(time, event.place).joinToString(", "),
                style = MaterialTheme.typography.bodySmall.onPanel(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
