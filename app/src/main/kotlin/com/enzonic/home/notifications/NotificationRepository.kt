package com.enzonic.home.notifications

import android.graphics.drawable.Icon
import android.util.Log
import com.enzonic.home.Graph
import com.enzonic.home.apps.PackageKey
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
data class IgnoredApp(val pkg: String, val user: Long = 0)

/** Stays on this phone. Holds which apps to leave out, never anything a notification said. */
@Serializable
data class NotificationPrefs(val ignored: Set<IgnoredApp> = emptySet())

@OptIn(ExperimentalCoroutinesApi::class)
class NotificationRepository(private val graph: Graph) {
    private val prefs = graph.store("notifications", NotificationPrefs.serializer(), NotificationPrefs())

    /** Apps whose notifications the user told Home to leave out. */
    val ignored: StateFlow<Set<PackageKey>> = prefs.state.map { it.keys() }
        .stateIn(graph.scope, SharingStarted.Eagerly, prefs.value.keys())

    /** One reading of the shade. [readAt] makes each one new, so that waits which have run out are dropped. */
    private data class Shade(val awake: List<Notice> = emptyList(), val asleep: List<Notice> = emptyList(), val readAt: Long = 0)

    // Both lists change together, or a summary would show for a moment as its group goes to sleep or wakes.
    private val shade = MutableStateFlow(Shade())
    private val _connected = MutableStateFlow(false)

    /** True while Android is handing Home notifications. */
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private var listener: NotificationListener? = null
    private val refresh = Channel<Unit>(Channel.CONFLATED)

    // Hidden apps are read from the config as well: the quiet set starts out empty.
    private val filters = combine(graph.focus.quiet, graph.focus.config.state, ignored) { quiet, focus, ignored ->
        NoticeFilters(
            quiet = quiet + focus.hidden.map { PackageKey(it.pkg, it.user) },
            ignored = ignored,
            locked = focus.locked.map { PackageKey(it.pkg, it.user) }.toSet(),
        )
    }.distinctUntilChanged()

    /** What Home may show: filtered, and blanked for locked apps. */
    val notices: StateFlow<List<Notice>> = combine(shade, filters) { s, f ->
        NoticeRules.visible(NoticeRules.withoutEmptied(s.awake, s.asleep), f)
    }.stateIn(graph.scope, SharingStarted.Eagerly, emptyList())

    /** What is snoozed and when it comes out, filtered and masked like [notices]. */
    val held: StateFlow<List<HeldRow>> by lazy {
        combine(shade, filters, graph.digest.dues) { s, f, dues ->
            HeldRules.rows(NoticeRules.visible(s.asleep, f), System.currentTimeMillis()) { dues[DigestRules.hash(it)] }
        }.stateIn(graph.scope, SharingStarted.WhileSubscribed(1000, replayExpirationMillis = 0), emptyList())
    }

    /** Unread notifications per app, for icon badges. Empty without notification access. */
    val counts: StateFlow<Map<PackageKey, Int>> = notices.map(NoticeRules::counts)
        .stateIn(graph.scope, SharingStarted.Eagerly, emptyMap())

    private val reader = MediaReader(graph.app)

    private data class Player(val pkg: PackageKey, val picture: Picture?)

    /** The player to show, or null. Only follows media sessions while something collects it. */
    val media: StateFlow<MediaState?> = _connected.flatMapLatest { on ->
        if (!on) return@flatMapLatest flowOf(null)
        // A session does not say which profile it is in; its notification does.
        val owners = shade.map { s -> s.awake.mapNotNull { n -> n.media?.let { it to Player(n.pkg, n.largeIcon?.let { icon -> Picture(icon, n.key, n.posted) }) } }.toMap() }.distinctUntilChanged()
        combine(mediaSessions(graph.app) { reader.stale = true }, owners, filters) { sessions, byToken, f ->
            val candidates = sessions.mapNotNull { c ->
                val owner = byToken[c.sessionToken]?.pkg
                val name = c.packageName
                // Without a notification the profile is unknown, so a filter on any profile counts.
                fun inside(set: Set<PackageKey>) = if (owner != null) owner in set else set.any { it.pkg == name }
                if (inside(f.quiet)) null else Triple(c, owner ?: PackageKey(name, ownerUser), inside(f.locked))
            }
            val chosen = MediaRules.pick(candidates) {
                runCatching { it.first.playbackState?.state }.getOrNull() == android.media.session.PlaybackState.STATE_PLAYING
            }
            chosen?.let { (controller, pkg, locked) -> reader.read(controller, pkg, appName(pkg), locked, byToken[controller.sessionToken]?.picture) }
        }
    }.stateIn(graph.scope, SharingStarted.WhileSubscribed(1000, replayExpirationMillis = 0), null)

    private val ownerUser by lazy { graph.apps.serial(android.os.Process.myUserHandle()) }
    private val labels = java.util.concurrent.ConcurrentHashMap<String, String>()

    init {
        // Home and the listener both come through here, so break checks start without access to notifications too.
        graph.scope.launch { graph.breaks.start() }
        graph.scope.launch {
            for (request in refresh) {
                val source = synchronized(this@NotificationRepository) { listener } ?: continue
                val list = runCatching { source.read() }
                    .onFailure { Log.w("Notifications", "Could not read notifications: ${it.javaClass.simpleName}") }
                    .getOrNull() ?: continue
                val sleeping = runCatching { source.readSnoozed() }
                    .onFailure { Log.w("Notifications", "Could not read snoozed ones: ${it.javaClass.simpleName}") }
                    .getOrDefault(emptyList())
                synchronized(this@NotificationRepository) {
                    if (listener === source) {
                        shade.value = Shade(list, sleeping, System.currentTimeMillis())
                        // Only now, so the list is never shown as empty before it has been read.
                        _connected.value = true
                    }
                }
                // Progress bars post many times a second.
                delay(150)
            }
        }
    }

    internal fun connect(source: NotificationListener) {
        synchronized(this) { listener = source }
        graph.breaks.start()
        refresh()
    }

    internal fun disconnect(source: NotificationListener) {
        synchronized(this) {
            if (listener !== source) return
            listener = null
            shade.value = Shade()
            _connected.value = false
        }
    }

    internal fun refresh() {
        refresh.trySend(Unit)
    }

    /** The app's name, also for apps that have no launcher icon. Call off the main thread. */
    internal fun appName(pkg: PackageKey): String {
        graph.apps.apps.value?.firstOrNull { it.key.pkg == pkg.pkg && it.key.user == pkg.user }?.let { return it.label }
        return labels.getOrPut(pkg.pkg) {
            runCatching {
                val pm = graph.app.packageManager
                pm.getApplicationLabel(pm.getApplicationInfo(pkg.pkg, 0)).toString()
            }.getOrDefault("App")
        }
    }

    /** Clears the given notifications, where Android allows it. */
    fun dismiss(keys: Collection<String>) {
        val source = synchronized(this) { listener } ?: return
        val going = NoticeRules.dismissKeys(shade.value.awake, keys)
        if (going.isNotEmpty()) runCatching { source.cancelNotifications(going.toTypedArray()) }
    }

    fun setIgnored(pkg: PackageKey, on: Boolean) = prefs.update {
        val app = IgnoredApp(pkg.pkg, pkg.user)
        it.copy(ignored = if (on) it.ignored + app else it.ignored - app)
    }

    private fun NotificationPrefs.keys() = ignored.map { PackageKey(it.pkg, it.user) }.toSet()
}
