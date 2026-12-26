package com.enzonic.home.notifications

import kotlinx.serialization.Serializable
import java.security.MessageDigest
import java.time.LocalTime
import java.time.ZonedDateTime

/** An app in one profile, as the attention settings save it. */
@Serializable
data class ChosenApp(val pkg: String, val user: Long = 0)

/** Which apps wait, and until when. [everyHours] above zero counts from midnight; otherwise [times] (minutes into the day) count. */
@Serializable
data class DigestPrefs(
    val enabled: Boolean = false,
    val apps: Set<ChosenApp> = emptySet(),
    val everyHours: Int = 0,
    val times: Set<Int> = setOf(9 * 60, 18 * 60),
)

/**
 * A notification Home put to sleep. Names the app, never anything it said. [passed] is when it came back, or 0.
 * [byPerson] marks a snooze the owner chose, which batches leave alone.
 */
@Serializable
data class Held(val due: Long, val pkg: String = "", val user: Long = 0, val passed: Long = 0, val byPerson: Boolean = false)

/** Kept on disk so a notification that comes back after Home restarted still gets through. Keyed by a hash of its key. */
@Serializable
data class HeldBook(val held: Map<String, Held> = emptyMap())

/** What decides whether a notification may be held. */
data class NoticeFacts(
    val app: ChosenApp,
    val category: String? = null,
    val ongoing: Boolean = false,
    val clearable: Boolean = true,
    val foregroundService: Boolean = false,
    val media: Boolean = false,
    val fullScreen: Boolean = false,
    val importantConversation: Boolean = false,
    val groupSummary: Boolean = false,
)

object DigestRules {
    /** A notification Android wakes this much early still counts as back from its wait. */
    const val SLACK = 60_000L
    const val MAX_TIMES = 4
    val HOURS = listOf(1, 2, 4)

    /** Calls, alarms, reminders, directions and playback. The values of Notification.CATEGORY_*, some newer than Android 10. */
    private val URGENT = setOf("call", "missed_call", "alarm", "reminder", "event", "navigation", "stopwatch", "transport")

    // Group summaries are left alone: Android puts a summary's whole group to sleep with it, urgent ones included.
    fun holds(facts: NoticeFacts, apps: Set<ChosenApp>, own: String): Boolean = facts.app in apps && facts.app.pkg != own &&
        facts.category !in URGENT && !facts.ongoing && facts.clearable && !facts.foregroundService && !facts.media &&
        !facts.fullScreen && !facts.importantConversation && !facts.groupSummary

    /**
     * True for a post that goes through: one that has finished its wait, and what its app posts under the same key just
     * after, such as a regroup. Later posts are new messages and wait again.
     */
    fun passes(held: Held?, now: Long): Boolean = when {
        held == null -> false
        held.passed > 0 -> now < held.passed + SLACK
        else -> now >= held.due - SLACK
    }

    /** True for a wait a batch made and may still re-time. One that came back is left alone: the owner may hold it now. */
    fun ownWait(held: Held): Boolean = held.passed == 0L && !held.byPerson

    /** True while the owner's snooze runs. A post seen then was already on its way as they snoozed. */
    fun asleepByPerson(held: Held?, now: Long): Boolean = held != null && held.byPerson && held.passed == 0L && now < held.due - SLACK

    /** The next time held notifications come out, strictly after [now]. Null when no time is set. */
    fun nextRelease(prefs: DigestPrefs, now: ZonedDateTime): Long? {
        val minutes =
            if (prefs.everyHours > 0) (0 until 24 step prefs.everyHours).map { it * 60 } else prefs.times.filter { it in 0 until 24 * 60 }
        val from = now.toInstant().toEpochMilli()
        return (0L..2L).flatMap { day ->
            val date = now.toLocalDate().plusDays(day)
            minutes.map { date.atTime(LocalTime.of(it / 60, it % 60)).atZone(now.zone).toInstant().toEpochMilli() }
        }.filter { it > from }.minOrNull()
    }

    /** True for a held notification these settings no longer keep back, so it should come out now. */
    fun freed(held: Held, prefs: DigestPrefs, now: ZonedDateTime): Boolean =
        !prefs.enabled || nextRelease(prefs, now) == null || ChosenApp(held.pkg, held.user) !in prefs.apps

    /** Forgets waits that ended over a day ago, such as notifications their app took back. */
    fun prune(held: Map<String, Held>, now: Long): Map<String, Held> = held.filterValues { it.due > now - 24 * 60 * 60_000L }

    /** Keys can hold conversation names, so only a hash is saved. */
    fun hash(key: String): String =
        MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).take(8).joinToString("") { "%02x".format(it) }
}
