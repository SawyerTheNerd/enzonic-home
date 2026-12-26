package com.enzonic.home.ui.focus

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.enzonic.home.focus.ActiveMode
import com.enzonic.home.focus.Schedule
import com.enzonic.home.ui.Glyphs
import kotlinx.coroutines.delay
import java.time.DayOfWeek
import java.time.Instant
import java.time.format.TextStyle
import java.util.Calendar
import java.util.Locale

/** The icons a focus mode can have, by the id that is stored. */
val ModeIcons: Map<String, ImageVector> = mapOf(
    "focus" to Glyphs.Timer,
    "work" to Glyphs.Work,
    "sleep" to Glyphs.Moon,
    "personal" to Glyphs.Person,
    "home" to Glyphs.Home,
    "goal" to Glyphs.Flag,
)

fun modeIcon(id: String) = ModeIcons[id] ?: Glyphs.Timer

fun duration(millis: Long): String {
    val minutes = millis / 60_000
    return when {
        minutes < 1 -> if (millis > 0) "Under 1 min" else "0 min"
        minutes < 60 -> "$minutes min"
        minutes % 60 == 0L -> "${minutes / 60} h"
        else -> "${minutes / 60} h ${minutes % 60} min"
    }
}

fun dayName(day: Int, style: TextStyle = TextStyle.SHORT): String = DayOfWeek.of(day).getDisplayName(style, Locale.getDefault())

/** A time of day as this phone writes it, 24-hour or not. */
@Composable
fun clockTime(minutes: Int): String {
    val context = LocalContext.current
    val time = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, minutes / 60)
        set(Calendar.MINUTE, minutes % 60)
    }.time
    return DateFormat.getTimeFormat(context).format(time)
}

@Composable
fun clockTime(at: Instant): String = DateFormat.getTimeFormat(LocalContext.current).format(java.util.Date.from(at))

@Composable
fun scheduleText(schedule: Schedule?): String {
    if (schedule == null || !schedule.enabled || schedule.days.isEmpty()) return "Starts when you turn it on"
    val days = if (schedule.days.size == 7) "Every day" else schedule.days.sorted().joinToString { dayName(it) }
    return "$days, ${clockTime(schedule.start)} to ${clockTime(schedule.end)}"
}

/** "On until 17:00, 32 min left". */
@Composable
fun onText(active: ActiveMode): String {
    val until = active.until ?: return "On until you turn it off"
    val left = (until.toEpochMilli() - rememberNow()).coerceAtLeast(0)
    return "On until ${clockTime(until)}, ${duration(left + 59_999)} left"
}

/** The time, moving while the screen is visible. */
@Composable
private fun rememberNow(): Long {
    val owner = LocalLifecycleOwner.current
    val now by produceState(System.currentTimeMillis(), owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = System.currentTimeMillis()
                delay(10_000)
            }
        }
    }
    return now
}
