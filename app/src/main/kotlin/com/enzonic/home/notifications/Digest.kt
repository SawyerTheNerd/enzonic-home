package com.enzonic.home.notifications

import android.app.Notification
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.enzonic.home.Graph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.ZonedDateTime

/** How many notifications batches have put to sleep, and when the first of them comes out. */
data class Waiting(val count: Int = 0, val until: Long? = null)

/** Holds notifications of chosen apps back until set times, using Android's snooze. */
class Digest(private val graph: Graph) {
    private val prefs = graph.store("digest", DigestPrefs.serializer(), DigestPrefs())
    private val book = graph.store("digest-held", HeldBook.serializer(), HeldBook())
    val state: StateFlow<DigestPrefs> = prefs.state

    private val _waiting = MutableStateFlow(Waiting())

    /** Call [refresh] to bring it up to date. */
    val waiting: StateFlow<Waiting> = _waiting.asStateFlow()

    /** When each sleeping notification is due, by [DigestRules.hash] of its key. */
    internal val dues: Flow<Map<String, Long>> =
        book.state.map { b -> b.held.filterValues { it.passed == 0L }.mapValues { it.value.due } }

    @Volatile
    private var listener: NotificationListenerService? = null

    internal fun attach(source: NotificationListenerService) {
        listener = source
        // Batches may have been switched off, or an app unticked, while Android was not connected.
        graph.scope.launch(Dispatchers.IO) {
            val settings = prefs.value
            val now = ZonedDateTime.now()
            wake({ DigestRules.freed(it, settings, now) }, null)
            refresh()
        }
    }

    internal fun detach(source: NotificationListenerService) {
        if (listener === source) listener = null
    }

    /** A notification arrived: puts it to sleep if its app waits, unless it has just woken up. */
    internal fun posted(source: NotificationListenerService, sbn: StatusBarNotification, rankings: NotificationListenerService.RankingMap?) {
        val settings = prefs.value
        if (!settings.enabled && book.value.held.isEmpty()) return
        val hash = DigestRules.hash(sbn.key)
        val entry = book.value.held[hash]
        val now = System.currentTimeMillis()
        if (DigestRules.asleepByPerson(entry, now)) return
        if (DigestRules.passes(entry, now)) {
            if (entry?.passed == 0L) book.update { HeldBook(it.held + (hash to entry.copy(passed = now))) }
            return
        }
        val facts = if (settings.enabled) facts(sbn, rankings) else null
        val due = facts?.takeIf { DigestRules.holds(it, settings.apps, graph.app.packageName) }
            ?.let { DigestRules.nextRelease(settings, ZonedDateTime.now()) }
        if (facts == null || due == null) {
            if (entry != null) book.update { HeldBook(it.held - hash) }
            return
        }
        book.update { HeldBook(it.held + (hash to Held(due, facts.app.pkg, facts.app.user))) }
        runCatching { source.snoozeNotification(sbn.key, due - now) }
            .onFailure { Log.w("Digest", "Could not hold a notification: ${it.javaClass.simpleName}") }
        // Android puts it to sleep a moment later.
        graph.scope.launch(Dispatchers.IO) {
            delay(500)
            count()
        }
    }

    private fun facts(sbn: StatusBarNotification, rankings: NotificationListenerService.RankingMap?): NoticeFacts {
        val n = sbn.notification
        val ranking = NotificationListenerService.Ranking()
        val ranked = rankings?.getRanking(sbn.key, ranking) == true
        return NoticeFacts(
            app = ChosenApp(sbn.packageName, graph.apps.serial(sbn.user)),
            category = n.category,
            ongoing = sbn.isOngoing,
            clearable = sbn.isClearable,
            foregroundService = n.flags and Notification.FLAG_FOREGROUND_SERVICE != 0,
            media = n.extras.containsKey(Notification.EXTRA_MEDIA_SESSION),
            fullScreen = n.fullScreenIntent != null,
            importantConversation = ranked && Build.VERSION.SDK_INT >= 30 && ranking.channel?.isImportantConversation == true,
            groupSummary = n.flags and Notification.FLAG_GROUP_SUMMARY != 0,
        )
    }

    /** Changes the settings, then lets out or re-times what the change affects. */
    fun update(change: (DigestPrefs) -> DigestPrefs) {
        val before = prefs.value
        prefs.update(change)
        val after = prefs.value
        graph.scope.launch(Dispatchers.IO) {
            val now = ZonedDateTime.now()
            val next = DigestRules.nextRelease(after, now)
            wake({ DigestRules.freed(it, after, now) }, null)
            if (after.enabled && next != null && (before.times != after.times || before.everyHours != after.everyHours)) {
                wake({ ChosenApp(it.pkg, it.user) in after.apps }, next)
            }
            count()
        }
    }

    fun deliverNow() {
        graph.scope.launch(Dispatchers.IO) {
            wake({ true }, null)
            count()
        }
    }

    /** Puts notifications to sleep because the owner asked. False when Android did not take any of them. */
    fun snooze(notices: List<Notice>, until: Long): Boolean {
        val source = listener ?: return false
        var taken = false
        // Read again here: a batch may have put a group to sleep since the list was drawn.
        val sleeping = runCatching { source.snoozedNotifications }.getOrNull().orEmpty()
            .filter { it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }
            .map { it.groupKey }.toSet()
        HeldRules.safeToSnooze(notices, sleeping).forEach { notice ->
            val hash = DigestRules.hash(notice.key)
            val before = book.value.held[hash]
            // Written first, so a post landing meanwhile is not taken for one a batch should hold.
            book.update { HeldBook(it.held + (hash to Held(until, notice.pkg.pkg, notice.pkg.user, byPerson = true))) }
            runCatching { source.snoozeNotification(notice.key, (until - System.currentTimeMillis()).coerceAtLeast(1000)) }
                .onSuccess { taken = true }
                .onFailure {
                    Log.w("Digest", "Could not snooze a notification: ${it.javaClass.simpleName}")
                    book.update { b -> HeldBook(if (before == null) b.held - hash else b.held + (hash to before)) }
                }
        }
        return taken
    }

    /** Wakes these now, whoever put them to sleep. */
    fun show(keys: Collection<String>) {
        graph.scope.launch(Dispatchers.IO) {
            val source = listener ?: return@launch
            val asleep = runCatching { source.snoozedNotifications }.getOrNull() ?: return@launch
            asleep.filter { it.key in keys }.forEach { sbn ->
                // Marked as the owner's, so it is not held again when it arrives.
                val entry = Held(System.currentTimeMillis() + 1000, sbn.packageName, graph.apps.serial(sbn.user), byPerson = true)
                book.update { HeldBook(it.held + (DigestRules.hash(sbn.key) to entry)) }
                runCatching { source.snoozeNotification(sbn.key, 1000) }
            }
            count()
            // One its app has since taken back never posts again, so nothing else would read the list. The second
            // read is late enough for its row to count as over.
            for (wait in listOf(1_500L, HeldRules.LATE)) {
                delay(wait)
                graph.notifications.refresh()
            }
        }
    }

    fun refresh() {
        graph.scope.launch(Dispatchers.IO) {
            book.update { HeldBook(DigestRules.prune(it.held, System.currentTimeMillis())) }
            count()
        }
    }

    /**
     * Gives held notifications a new wake-up time, or with [at] null wakes them now. Android has no call to wake
     * one, so it is put to sleep again for a second. Only ones a batch holds are touched, never the owner's own snoozes.
     */
    private fun wake(which: (Held) -> Boolean, at: Long?) {
        val source = listener ?: return
        val mine = book.value.held.filterValues { DigestRules.ownWait(it) && which(it) }
        if (mine.isEmpty()) return
        val asleep = runCatching { source.snoozedNotifications }.getOrNull() ?: return
        asleep.forEach { sbn ->
            val hash = DigestRules.hash(sbn.key)
            val entry = mine[hash] ?: return@forEach
            val now = System.currentTimeMillis()
            val due = at ?: (now + 1000)
            book.update { HeldBook(it.held + (hash to entry.copy(due = due))) }
            runCatching { source.snoozeNotification(sbn.key, (due - now).coerceAtLeast(1000)) }
        }
    }

    private fun count() {
        val asleep = runCatching { listener?.snoozedNotifications }.getOrNull().orEmpty()
        // Hidden apps are not even counted.
        val hidden = graph.focus.config.value.hidden.map { it.pkg to it.user }.toSet()
        val held = book.value.held.filterValues { (it.pkg to it.user) !in hidden }
        val soon = System.currentTimeMillis() + DigestRules.SLACK
        val times = asleep.mapNotNull { held[DigestRules.hash(it.key)]?.takeIf { entry -> DigestRules.ownWait(entry) && entry.due > soon }?.due }
        _waiting.value = Waiting(times.size, times.minOrNull())
    }
}
