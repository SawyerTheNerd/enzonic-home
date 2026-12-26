package com.enzonic.home.focus

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** The mode that is on, and when it ends by itself (null when it stays until turned off). */
data class ActiveMode(val mode: FocusMode, val until: Instant?)

private fun instantOf(date: LocalDate, minutes: Int, zone: ZoneId): Instant =
    date.atTime(LocalTime.of(minutes / 60 % 24, minutes % 60)).atZone(zone).toInstant()

/** Start and end of the window that begins on [date], if there is one. */
private fun Schedule.windowOn(date: LocalDate, zone: ZoneId): Pair<Instant, Instant>? {
    if (!enabled || date.dayOfWeek.value !in days) return null
    val endDate = if (end <= start) date.plusDays(1) else date
    return instantOf(date, start, zone) to instantOf(endDate, end, zone)
}

/** When the window covering [now] ends, or null outside the schedule. */
private fun Schedule.endsAt(now: ZonedDateTime): Instant? {
    val time = now.toInstant()
    val today = now.toLocalDate()
    return listOf(today.minusDays(1), today)
        .mapNotNull { windowOn(it, now.zone) }
        .filter { (from, to) -> time >= from && time < to }
        .maxOfOrNull { it.second }
}

/** Worked out from stored data and the clock alone, so it is right after a restart. */
fun activeMode(config: FocusConfig, now: ZonedDateTime): ActiveMode? {
    val millis = now.toInstant().toEpochMilli()
    config.on?.takeIf { it.until == null || millis < it.until }?.let { on ->
        config.modes.firstOrNull { it.id == on.mode }?.let { return ActiveMode(it, on.until?.let(Instant::ofEpochMilli)) }
    }
    return config.modes.firstNotNullOfOrNull { mode ->
        if (millis < (config.offUntil[mode.id] ?: 0)) return@firstNotNullOfOrNull null
        mode.schedule?.endsAt(now)?.let { ActiveMode(mode, it) }
    }
}

/** The next moment at which the answer of [activeMode] may differ. */
fun nextChange(config: FocusConfig, now: ZonedDateTime): Instant? {
    val time = now.toInstant()
    val today = now.toLocalDate()
    val manual = listOfNotNull(config.on?.until) + config.offUntil.values
    // A week ahead reaches every weekday of a schedule.
    val windows = config.modes.mapNotNull { it.schedule }.flatMap { schedule ->
        (-1L..8L).mapNotNull { schedule.windowOn(today.plusDays(it), now.zone) }.flatMap { listOf(it.first, it.second) }
    }
    return (manual.map(Instant::ofEpochMilli) + windows).filter { it > time }.minOrNull()
}

fun turnOn(config: FocusConfig, id: String, minutes: Int?, now: ZonedDateTime): FocusConfig = config.copy(
    on = ManualOn(id, minutes?.let { now.toInstant().toEpochMilli() + it * 60_000L }),
    offUntil = config.offUntil - id,
)

/** Turns everything off. Scheduled modes whose window is running stay off until it ends. */
fun turnOff(config: FocusConfig, now: ZonedDateTime): FocusConfig {
    val millis = now.toInstant().toEpochMilli()
    val running = config.modes.mapNotNull { mode -> mode.schedule?.endsAt(now)?.let { mode.id to it.toEpochMilli() } }
    return config.copy(on = null, offUntil = config.offUntil.filterValues { it > millis } + running)
}
