package com.enzonic.home.ui.home.list

import android.Manifest
import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.feed.AgendaEvent
import com.enzonic.home.feed.WeatherCache
import com.enzonic.home.feed.agenda
import com.enzonic.home.feed.calendarEvents
import com.enzonic.home.feed.currentPoint
import com.enzonic.home.feed.degrees
import com.enzonic.home.feed.describeSymbol
import com.enzonic.home.feed.forecastUrl
import com.enzonic.home.model.Action
import com.enzonic.home.model.GestureAction
import com.enzonic.home.model.ListLook
import com.enzonic.home.ui.GlyphButton
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.feed.WhileVisible
import com.enzonic.home.ui.feed.dayName
import com.enzonic.home.ui.feed.formatDate
import com.enzonic.home.ui.feed.formatTime
import com.enzonic.home.ui.feed.inFahrenheit
import com.enzonic.home.ui.feed.openCalendar
import com.enzonic.home.ui.feed.openIntent
import com.enzonic.home.ui.feed.rememberNow
import com.enzonic.home.ui.feed.today
import com.enzonic.home.ui.home.HomeState
import com.enzonic.home.ui.home.backdropText
import com.enzonic.home.ui.notifications.Artwork
import com.enzonic.home.ui.rememberPermission
import com.enzonic.home.ui.theme.LocalLook
import java.time.ZoneId

/** The clock and what matters next, as plain lines on the wallpaper. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ListHeader(state: HomeState, look: ListLook, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val now = rememberNow()
    val type = MaterialTheme.typography
    Column(modifier.fillMaxWidth()) {
        if (look.clock) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                // "10:45 PM" is much wider than "22:45", and a large font setting must not cut the time off.
                val perEm = if (DateFormat.is24HourFormat(context)) 3f else 4.8f
                val style = type.displayLarge
                val size = with(LocalDensity.current) { minOf(style.fontSize.toDp(), maxWidth / perEm).toSp() }
                Line(formatTime(context, now), style.copy(fontSize = size, lineHeight = size * 1.1f), "Open alarms", { openClock(state) })
            }
        }
        if (look.date || look.weather) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                if (look.date) Line(formatDate(today(now), "EEEdMMM"), type.titleMedium, "Open calendar", { openCalendar(state) })
                if (look.weather) WeatherLine(state, now, type.titleMedium)
            }
        }
        if (look.event) EventLine(state, now, type.titleMedium)
        if (look.alarm || look.battery) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                if (look.alarm) AlarmLine(state, now, type.bodyLarge)
                if (look.battery) BatteryLine(state, type.bodyLarge)
            }
        }
        if (look.media) MediaLine(state, type.bodyLarge)
    }
}

/** The clock of the letter view, small and pinned: a tap goes back to the favourites. */
@Composable
fun SmallClock(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val now = rememberNow()
    Line(formatTime(LocalContext.current, now), MaterialTheme.typography.headlineMedium, "Back to favourites", onClick, modifier)
}

@Composable
private fun Line(
    text: String,
    style: TextStyle,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    lines: Int = 1,
) {
    Text(
        text,
        modifier.clickable(onClickLabel = label, role = Role.Button, onClick = onClick).heightIn(min = 48.dp)
            .wrapContentHeight(),
        style = LocalLook.current.backdropText(style),
        maxLines = lines,
        overflow = TextOverflow.Ellipsis,
    )
}


@Composable
private fun WeatherLine(state: HomeState, now: Long, style: TextStyle) {
    val feed = state.graph.feed
    val config by feed.config.state.collectAsStateWithLifecycle()
    val cache by feed.weather.collectAsStateWithLifecycle(null as WeatherCache?)
    val place = config.place ?: return
    WhileVisible(place) { feed.refreshWeather() }
    val point = cache?.takeIf { it.key == forecastUrl(place.lat, place.lon) }?.let { currentPoint(it.points, now) } ?: return
    val fahrenheit = config.inFahrenheit()
    Line("${degrees(point.temp, fahrenheit)} ${describeSymbol(point.symbol)}", style, "Open the forecast", {
        if (state.graph.appearance.value.pages.feed) state.perform(Action(GestureAction.FEED)) else state.openSettings("feed")
    })
}

/** Nothing without calendar access: the header never asks. Settings does. */
@Composable
private fun EventLine(state: HomeState, now: Long, style: TextStyle) {
    if (!rememberPermission(Manifest.permission.READ_CALENDAR).granted) return
    val context = LocalContext.current
    val config by state.graph.feed.config.state.collectAsStateWithLifecycle()
    val flow = remember(config.hiddenCalendars, today(now)) { calendarEvents(context, config.hiddenCalendars) }
    val raw by flow.collectAsStateWithLifecycle(null)
    val next: AgendaEvent = remember(raw, now) { raw?.let { agenda(it, ZoneId.systemDefault(), now) }?.firstOrNull() }
        ?: return
    val event = next.event
    val day = if (next.day == today(now)) "" else "${dayName(next.day, today(now))}, "
    val time = when {
        event.allDay -> "all day"
        // It began on an earlier day, so its start time would read as today's.
        next.first < next.day && next.last > next.day -> "until ${formatDate(next.last, "EEEd")}"
        next.first < next.day -> "until ${formatTime(context, event.end)}"
        else -> formatTime(context, event.begin)
    }
    // "all day" and "until" can start the line.
    val starts = "$day$time".replaceFirstChar { it.uppercase() }
    Line("$starts, ${event.title.ifBlank { "Event" }}", style, "Open this event", {
        val intent = Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, event.id))
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, event.begin)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, event.end)
        state.openIntent(intent, "No calendar app found")
    }, lines = 2) // The time comes first, so a long title is what gets cut short.
}

@Composable
private fun AlarmLine(state: HomeState, now: Long, style: TextStyle) {
    val context = LocalContext.current
    // Read again with every minute and alarm change, which is what moves [now].
    val alarm = remember(now) { context.getSystemService(AlarmManager::class.java)?.nextAlarmClock?.triggerTime } ?: return
    val day = today(alarm)
    val prefix = when (day) {
        today(now) -> ""
        // In the middle of a line, unlike [dayName].
        today(now).plusDays(1) -> "tomorrow "
        else -> "${dayName(day, today(now))} "
    }
    Line("Alarm $prefix${formatTime(context, alarm)}", style, "Open alarms", { openClock(state) })
}

@Composable
private fun BatteryLine(state: HomeState, style: TextStyle) {
    val context = LocalContext.current
    var text by remember { mutableStateOf<String?>(null) }
    LifecycleStartEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                val charging = intent.getIntExtra(BatteryManager.EXTRA_STATUS, 0) == BatteryManager.BATTERY_STATUS_CHARGING
                if (level >= 0 && scale > 0) text = "Battery ${level * 100 / scale}%" + if (charging) ", charging" else ""
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        onStopOrDispose { context.unregisterReceiver(receiver) }
    }
    Line(text ?: return, style, "Open battery use", {
        state.openIntent(Intent(Intent.ACTION_POWER_USAGE_SUMMARY), "No battery page found")
    })
}

/** What is playing, with a pause button. A locked app's title never shows. */
@Composable
private fun MediaLine(state: HomeState, style: TextStyle) {
    val media by state.graph.notifications.media.collectAsStateWithLifecycle()
    val now = media ?: return
    val playing = listOf(now.title, now.artist).filter { it.isNotBlank() }.joinToString(", ")
    val name = if (now.masked || now.title.isBlank()) now.appName else playing
    val label = "Open ${now.appName}"
    val open = {
        state.graph.apps.apps.value?.firstOrNull { it.key.pkg == now.pkg.pkg && it.key.user == now.pkg.user }
            ?.let { state.open(it.key, null) }
        Unit
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        // Without a cover the name is enough: a stand-in would only say that there is none.
        // The name beside it does the same, so a screen reader gets only that one. Clearing comes first to cover the tap too.
        now.art?.let {
            Artwork(it, 40.dp, Modifier.clearAndSetSemantics {}.clickable(onClickLabel = label, role = Role.Button, onClick = open))
            Spacer(Modifier.width(8.dp))
        }
        Line(name, style, label, open, Modifier.weight(1f, fill = false))
        if (now.canToggle) {
            CompositionLocalProvider(LocalContentColor provides LocalLook.current.onBackdrop) {
                val verb = if (now.playing) "Pause" else "Play"
                GlyphButton(if (now.playing) Glyphs.Pause else Glyphs.Play, verb, {
                    if (now.playing) now.controls?.pause() else now.controls?.play()
                })
            }
        }
    }
}

private fun openClock(state: HomeState) {
    val intent = Intent(AlarmClock.ACTION_SHOW_ALARMS)
    val pkg = runCatching { state.activity.packageManager.resolveActivity(intent, 0)?.activityInfo?.packageName }.getOrNull()
    val app = state.graph.apps.apps.value?.firstOrNull { it.key.pkg == pkg && !it.isWork }
    if (app != null) state.open(app.key, null) else state.openIntent(intent, "No clock app found")
}
