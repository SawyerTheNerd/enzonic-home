package com.enzonic.home.notifications

import com.enzonic.home.apps.PackageKey

/** Which apps Home leaves out ([quiet], [ignored]) or shows without content ([locked]). */
data class NoticeFilters(
    val quiet: Set<PackageKey> = emptySet(),
    val ignored: Set<PackageKey> = emptySet(),
    val locked: Set<PackageKey> = emptySet(),
)

/** One app's notifications, in the order they are listed. */
data class AppNotices(val pkg: PackageKey, val notices: List<Notice>)

/** What gets listed, counted and dismissed. */
object NoticeRules {
    fun visible(all: List<Notice>, filters: NoticeFilters): List<Notice> = all
        .filter { it.pkg !in filters.quiet && it.pkg !in filters.ignored }
        .map { if (it.pkg in filters.locked) mask(it) else it }

    private fun mask(n: Notice) =
        n.copy(title = "", text = "", actions = emptyList(), largeIcon = null, number = 0, masked = true)

    /** A summary only stands for its group while it has nothing under it. */
    private fun withoutCoveredSummaries(all: List<Notice>): List<Notice> {
        val covered = all.filterNot { it.isGroupSummary }.map { it.group }.toSet()
        return all.filterNot { it.isGroupSummary && it.group in covered }
    }

    /**
     * Leaves out a summary whose notifications are all [asleep]: it has nothing to say until they wake, and snoozing
     * it would give the whole group, sleepers included, a new wake-up time.
     */
    fun withoutEmptied(all: List<Notice>, asleep: List<Notice>): List<Notice> {
        val sleeping = asleep.filterNot { it.isGroupSummary }.map { it.group }.toSet()
        val awake = all.filterNot { it.isGroupSummary }.map { it.group }.toSet()
        return all.filterNot { it.isGroupSummary && it.group in sleeping && it.group !in awake }
    }

    /** Unread per app. An app's own total is only trusted when it has a single notification. */
    fun counts(all: List<Notice>): Map<PackageKey, Int> = withoutCoveredSummaries(all)
        .filter { it.isClearable && !it.isOngoing && it.canShowBadge }
        .groupBy { it.pkg }
        .mapValues { (_, list) -> list.singleOrNull()?.number?.takeIf { it > 0 } ?: list.size }

    /** By app, the one with the newest news first. Ongoing notifications go last. */
    fun grouped(all: List<Notice>): List<AppNotices> = withoutCoveredSummaries(all)
        .sortedWith(compareBy<Notice> { it.isOngoing }.thenByDescending { it.time })
        .groupBy { it.pkg }
        .map { (pkg, list) -> AppNotices(pkg, list) }
        .sortedWith(
            compareBy<AppNotices> { it.notices.first().isOngoing }.thenByDescending { it.notices.first().time },
        )

    /**
     * What to cancel to clear [keys]. A summary left with no children would show up again on its own,
     * so it goes with the last of them.
     */
    fun dismissKeys(all: List<Notice>, keys: Collection<String>): List<String> {
        val going = all.filter { it.key in keys && it.isClearable }
        val gone = going.map { it.key }.toSet()
        val groups = going.map { it.group }.toSet()
        val orphaned = all.filter { s ->
            s.isGroupSummary && s.isClearable && s.key !in gone && s.group in groups &&
                all.none { it.group == s.group && !it.isGroupSummary && it.key !in gone }
        }
        return (going + orphaned).map { it.key }
    }
}
