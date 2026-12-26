package com.enzonic.home.focus

/** The parts of Android's usage events that decide how long an app was in front. */
enum class UsageKind { RESUMED, PAUSED, STOPPED, SCREEN_OFF, STARTUP }

data class UsageEvent(val time: Long, val kind: UsageKind, val pkg: String = "", val cls: String = "")

/**
 * Milliseconds each package was in front between [from] and [to]. [events] are in time order and should
 * start well before [from], so that sessions already running then are seen.
 */
fun foregroundTime(events: List<UsageEvent>, from: Long, to: Long): Map<String, Long> {
    val total = mutableMapOf<String, Long>()
    val open = mutableMapOf<String, MutableSet<String>>()
    val since = mutableMapOf<String, Long>()
    // Screens that paused and still owe their "stopped", which can arrive after they are back.
    val paused = mutableSetOf<Pair<String, String>>()

    fun count(pkg: String, end: Long) {
        val time = minOf(end, to) - maxOf(since.getValue(pkg), from)
        if (time > 0) total[pkg] = (total[pkg] ?: 0) + time
    }

    fun close(pkg: String, cls: String, time: Long) {
        val screens = open[pkg] ?: return
        if (screens.remove(cls) && screens.isEmpty()) {
            count(pkg, time)
            open.remove(pkg)
        }
    }

    for (e in events) {
        when (e.kind) {
            UsageKind.RESUMED -> {
                if (e.pkg !in open) since[e.pkg] = e.time
                open.getOrPut(e.pkg) { mutableSetOf() } += e.cls
            }
            UsageKind.PAUSED -> {
                paused += e.pkg to e.cls
                close(e.pkg, e.cls, e.time)
            }
            UsageKind.STOPPED -> if (!paused.remove(e.pkg to e.cls)) close(e.pkg, e.cls, e.time)
            UsageKind.SCREEN_OFF -> {
                open.keys.forEach { count(it, e.time) }
                open.clear()
                paused.clear()
            }
            // The phone went off without saying so. When the session ended is unknown, so it isn't counted.
            UsageKind.STARTUP -> {
                open.clear()
                paused.clear()
            }
        }
    }
    open.keys.forEach { count(it, to) }
    return total
}

data class AppTime(val pkg: String, val label: String, val time: Long)

data class ScreenTime(val total: Long, val apps: List<AppTime>, val other: Long)

/** [used] ready to show: Home left out, and apps without a name to show (hidden ones too) added up as other. */
fun screenTime(used: Map<String, Long>, labels: Map<String, String>, hidden: Set<String>, own: String): ScreenTime {
    val counted = used - own
    val apps = counted.mapNotNull { (pkg, time) ->
        labels[pkg]?.takeIf { pkg !in hidden }?.let { AppTime(pkg, it, time) }
    }.sortedByDescending { it.time }
    val total = counted.values.sum()
    return ScreenTime(total, apps, total - apps.sumOf { it.time })
}
