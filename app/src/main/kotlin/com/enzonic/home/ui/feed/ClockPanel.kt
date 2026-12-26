package com.enzonic.home.ui.feed

import android.app.AlarmManager
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.home.HomeState
import com.enzonic.home.ui.theme.LocalLook

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ClockPanel(state: HomeState, modifier: Modifier) {
    val context = LocalContext.current
    val now = rememberNow()
    val alarm = remember(now) {
        runCatching { context.getSystemService(AlarmManager::class.java)?.nextAlarmClock?.triggerTime }.getOrNull()
    }
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
        // "10:45 PM" is wider than "22:45".
        val perEm = if (DateFormat.is24HourFormat(context)) 2.8f else 4.6f
        // Sized from the panel, not the font setting, so large text can't push the time out of it.
        val dateLine = MaterialTheme.typography.titleSmall.lineHeight
        val size = with(LocalDensity.current) {
            // A line of the time is as tall as its font needs, up to 1.3 of its size.
            // The time gives up a little height so the date fits under it, but not so much that it stops being the big thing.
            val beside = (maxHeight - dateLine.toDp() - 6.dp) / 1.3f
            val tall = if (beside >= maxHeight * 0.45f) min(maxHeight * 0.6f, beside) else maxHeight * 0.6f
            min(tall, maxWidth / perEm).toSp()
        }
        Fit(centred = true) {
            Text(
                formatTime(context, now),
                Modifier.clickable(onClickLabel = "Open the clock", role = Role.Button) { openClock(state) },
                style = MaterialTheme.typography.displayLarge
                    .copy(fontFamily = LocalLook.current.spec.display, fontSize = size, lineHeight = size * 1.1f)
                    .onPanel(),
                maxLines = 1,
                softWrap = false,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val style = MaterialTheme.typography.titleSmall.onPanel()
                Text(
                    formatDate(today(now), if (alarm == null) "EEEEdMMMM" else "EEEdMMM"),
                    Modifier
                        .clickable(onClickLabel = "Open the calendar", role = Role.Button) { openCalendar(state) }
                        .padding(vertical = 2.dp),
                    style = style,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (alarm != null) {
                    Row(
                        Modifier
                            .clickable(onClickLabel = "Open the clock", role = Role.Button) { openClock(state) }
                            .padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Glyphs.Clock, "Next alarm", Modifier.size(16.dp))
                        Text(
                            (if (alarm - now > 86_400_000L) formatDate(today(alarm), "EEE") + " " else "") + formatTime(context, alarm),
                            style = style,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

private fun openClock(state: HomeState) {
    val intent = Intent(AlarmClock.ACTION_SHOW_ALARMS)
    val pkg = runCatching {
        state.activity.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
    }.getOrNull()
    val app = state.graph.apps.apps.value.orEmpty().firstOrNull { !it.isWork && it.key.pkg == pkg }
    if (app != null) state.open(app.key) else state.openIntent(intent, "No clock app found")
}

internal fun openCalendar(state: HomeState) {
    val uri = CalendarContract.CONTENT_URI.buildUpon().appendPath("time").appendPath(System.currentTimeMillis().toString()).build()
    state.openIntent(Intent(Intent.ACTION_VIEW, uri), "No calendar app found")
}
