package com.enzonic.home.notifications

import com.enzonic.home.apps.PackageKey
import java.time.LocalTime
import java.time.ZonedDateTime

/** How long a person can put one notification to sleep for. */
enum class SnoozeChoice(val label: String) {
    QUARTER("15 minutes"),
    HOUR("1 hour"),
    THREE_HOURS("3 hours"),
    MORNING("Tomorrow morning (8:00)");

    fun until(now: ZonedDateTime): Long {
        val end = when (this) {
            QUARTER -> now.plusMinutes(15)
            HOUR -> now.plusHours(1)
            THREE_HOURS -> now.plusHours(3)
            MORNING -> now.toLocalDate().plusDays(1).atTime(LocalTime.of(8, 0)).atZone(now.zone)
        }
        return end.toInstant().toEpochMilli()
    }
}

/**
 * One line of the list of sleeping notifications. [title] is null where the app is locked, and [due] where Home does not
 * know the time, as for one snoozed from Android's own shade. [keys] is what "Show now" wakes for this line.
 */
data class HeldRow(val keys: List<String>, val pkg: PackageKey, val appName: String, val title: String?, val due: Long?)

object HeldRules {
    /** A sleeping notification this far past its time was taken back by its app: Android drops it without a word. */
    const val LATE = 5_000L

    fun snoozable(n: Notice): Boolean = !n.isOngoing && n.isClearable && n.media == null

    /**
     * Those of [notices] that can be snoozed without re-timing one already asleep. Android puts a summary's whole group
     * to sleep with it, so a summary waits while [sleepingGroups], those with a child asleep, holds its group.
     */
    fun safeToSnooze(notices: List<Notice>, sleepingGroups: Set<String>): List<Notice> =
        notices.filterNot { it.isGroupSummary && it.group in sleepingGroups }

    /** Takes notices already filtered and masked by [NoticeRules.visible]. The soonest come first, unknown times last. */
    fun rows(notices: List<Notice>, now: Long = 0, dueOf: (String) -> Long?): List<HeldRow> {
        val covered = notices.filterNot { it.isGroupSummary }.map { it.group }.toSet()
        // Never woken along with a child: snoozing a summary again takes its whole group with it, siblings included.
        val shown = notices.filterNot { it.isGroupSummary && it.group in covered }
            .filterNot { n -> dueOf(n.key)?.let { it < now - LATE } == true }
        // A locked app gets one line, so the list does not even tell how much it has to say.
        return shown.groupBy { if (it.masked) it.pkg else it.key }.values.map { list ->
            val first = list.first()
            HeldRow(
                keys = list.map { it.key },
                pkg = first.pkg,
                appName = first.appName,
                title = if (first.masked) null else first.title,
                due = list.mapNotNull { dueOf(it.key) }.minOrNull(),
            )
        }.sortedWith(compareBy<HeldRow, Long?>(nullsLast()) { it.due }.thenBy { it.appName })
    }
}
