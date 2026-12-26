package com.enzonic.home.focus

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import java.time.LocalDate
import java.time.ZoneId

/** Sessions longer than this that run into a day are not seen. */
private const val LOOK_BACK = 24 * 60 * 60_000L

internal fun Context.usageEvents(from: Long, to: Long): List<UsageEvent> = runCatching {
    val events = getSystemService(UsageStatsManager::class.java).queryEvents(from, to)
    val event = UsageEvents.Event()
    buildList {
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val kind = when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> UsageKind.RESUMED
                UsageEvents.Event.ACTIVITY_PAUSED -> UsageKind.PAUSED
                UsageEvents.Event.ACTIVITY_STOPPED -> UsageKind.STOPPED
                UsageEvents.Event.SCREEN_NON_INTERACTIVE, UsageEvents.Event.DEVICE_SHUTDOWN -> UsageKind.SCREEN_OFF
                UsageEvents.Event.DEVICE_STARTUP -> UsageKind.STARTUP
                else -> continue
            }
            add(UsageEvent(event.timeStamp, kind, event.packageName.orEmpty(), event.className.orEmpty()))
        }
    }
}.getOrDefault(emptyList())

/** One day's use by package. [apps] is null when Android no longer remembers anything about that day. */
data class DayUsage(val date: LocalDate, val apps: Map<String, Long>?)

/** The last [days] days, oldest first and today last. Slow: call off the main thread. */
fun Context.readUsage(days: Int, now: Long = System.currentTimeMillis()): List<DayUsage> {
    val zone = ZoneId.systemDefault()
    val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val dates = (days - 1L downTo 0L).map { today.minusDays(it) }
    fun start(date: LocalDate) = date.atStartOfDay(zone).toInstant().toEpochMilli()
    val events = usageEvents(start(dates.first()) - LOOK_BACK, now)
    return dates.map { date ->
        val from = start(date)
        val to = minOf(start(date.plusDays(1)), now)
        val known = date == today || events.any { it.time in from until to }
        DayUsage(date, if (known) foregroundTime(events, from, to) else null)
    }
}
