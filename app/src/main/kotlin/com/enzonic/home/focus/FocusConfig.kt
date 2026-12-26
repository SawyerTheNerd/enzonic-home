package com.enzonic.home.focus

import com.enzonic.home.model.AppKey
import kotlinx.serialization.Serializable

/** Why Home stops to ask before opening an app. In the order it asks. */
enum class GateReason { LOCKED, FOCUS, LIMIT }

/** [days] are 1 (Monday) to 7 and name the day a window starts. [start] and [end] are minutes after midnight. */
@Serializable
data class Schedule(
    val days: Set<Int> = (1..7).toSet(),
    val start: Int = 9 * 60,
    val end: Int = 17 * 60,
    val enabled: Boolean = true,
)

@Serializable
data class FocusMode(
    val id: String,
    val name: String,
    val icon: String = "focus",
    val allowed: Set<AppKey> = emptySet(),
    val schedule: Schedule? = null,
)

/** A mode started by hand. [until] is epoch milliseconds, null until it is turned off. */
@Serializable
data class ManualOn(val mode: String, val until: Long? = null)

@Serializable
data class AppLimit(val app: AppKey, val minutes: Int)

/** Leave to go past a limit on [day] only: up to [allowed] milliseconds of use, or [ignored] altogether. */
@Serializable
data class LimitPass(val pkg: String, val user: Long, val day: String, val allowed: Long = 0, val ignored: Boolean = false)

val PresetModes = listOf(
    FocusMode("work", "Work", "work", schedule = Schedule(days = (1..5).toSet(), enabled = false)),
    FocusMode("sleep", "Sleep", "sleep", schedule = Schedule(start = 22 * 60 + 30, end = 7 * 60, enabled = false)),
    FocusMode("personal", "Personal time", "personal"),
)

/** Stays on this phone: it says which apps someone hides, locks or limits. */
@Serializable
data class FocusConfig(
    val hidden: Set<AppKey> = emptySet(),
    val locked: Set<AppKey> = emptySet(),
    val modes: List<FocusMode> = PresetModes,
    val on: ManualOn? = null,
    /** Scheduled modes turned off by hand, by mode id, until that epoch millisecond. */
    val offUntil: Map<String, Long> = emptyMap(),
    val limits: List<AppLimit> = emptyList(),
    val passes: List<LimitPass> = emptyList(),
)

/**
 * Whether one of these is the same app as [key]. The activity name is left out on purpose:
 * updates rename it and shortcuts may not know it, and neither should get around a lock.
 */
fun Collection<AppKey>.covers(key: AppKey) = any { it.pkg == key.pkg && it.user == key.user }

fun FocusConfig.limitFor(key: AppKey) = limits.firstOrNull { it.app.pkg == key.pkg && it.app.user == key.user }
