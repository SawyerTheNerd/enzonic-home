package com.enzonic.home.focus

import android.app.Activity
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat
import com.enzonic.home.Graph
import com.enzonic.home.apps.PackageKey
import com.enzonic.home.model.AppKey
import com.enzonic.home.model.Layout
import com.enzonic.home.ui.hasUsageAccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZonedDateTime

/** Today's use by package, as last read. */
class UsageToday(val day: LocalDate, val apps: Map<String, Long>, val readAt: Long)

class FocusRepository(private val graph: Graph) {
    val config = graph.store("focus", FocusConfig.serializer(), FocusConfig())

    /** Apps left out of the home pages, all apps and search. */
    val hidden: StateFlow<Set<AppKey>> =
        config.state.map { it.hidden }.stateIn(graph.scope, SharingStarted.Eagerly, config.value.hidden)

    private val own = graph.app.packageName

    /** Goes up when the clock may have changed the answers. */
    private val tick = MutableStateFlow(0)

    private val _exempt = MutableStateFlow<Set<String>?>(null)

    /** Never paused or limited: Home, the dialler and Android Settings. Null until looked up. */
    val exempt: StateFlow<Set<String>?> = _exempt.asStateFlow()

    private val _usage = MutableStateFlow<UsageToday?>(null)

    /** Null without usage access, or before the first read. */
    val usage: StateFlow<UsageToday?> = _usage.asStateFlow()

    /** The serial number of the profile Home runs in, the only one Android reports use for. */
    @Volatile
    var ownUser = 0L
        private set

    /** The focus mode that is on. */
    val active: StateFlow<ActiveMode?> = combine(config.state, tick) { c, _ -> activeMode(c, ZonedDateTime.now()) }
        .stateIn(graph.scope, SharingStarted.Eagerly, activeMode(config.value, ZonedDateTime.now()))

    /** Apps whose notifications Home leaves out: hidden ones, and those a focus mode has paused. */
    val quiet: StateFlow<Set<PackageKey>> =
        combine(config.state, graph.apps.apps, _exempt, tick) { c, apps, exempt, _ ->
            val hidden = c.hidden.map { PackageKey(it.pkg, it.user) }.toSet()
            val mode = activeMode(c, ZonedDateTime.now())?.mode
            if (mode == null || exempt == null) {
                hidden
            } else {
                hidden + apps.orEmpty().filter { it.key.pkg !in exempt && !mode.allowed.covers(it.key) }
                    .map { PackageKey(it.key.pkg, it.key.user) }
            }
        }.stateIn(graph.scope, SharingStarted.Eagerly, config.value.hidden.map { PackageKey(it.pkg, it.user) }.toSet())

    /** Set by the screen time panel so that settings opens on the detail. */
    var openScreenTime = false

    /** The pages before and after the last app was hidden, so that unhiding it can put it back. */
    private class Taken(val key: AppKey, val before: Layout, val after: Layout)

    private var taken: Taken? = null

    init {
        watchClock()
        // One sleep until the next change. It runs late if the phone sleeps, which coming to the front makes up for.
        graph.scope.launch {
            combine(config.state, tick) { c, _ -> c }.collectLatest { c ->
                val next = nextChange(c, ZonedDateTime.now()) ?: return@collectLatest
                delay(next.toEpochMilli() - System.currentTimeMillis() + 200)
                tick.update { it + 1 }
            }
        }
        refresh()
        graph.scope.launch {
            graph.apps.apps.collect { apps ->
                val installed = apps.orEmpty().map { it.key }
                if (followRenamed(config.value.hidden, installed) != config.value.hidden) {
                    config.update { it.copy(hidden = followRenamed(it.hidden, installed)) }
                }
            }
        }
    }

    private fun watchClock() {
        runCatching {
            graph.app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
                override fun onActivityResumed(activity: Activity) = refresh()
                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
                override fun onActivityStarted(activity: Activity) = Unit
                override fun onActivityPaused(activity: Activity) = Unit
                override fun onActivityStopped(activity: Activity) = Unit
                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
                override fun onActivityDestroyed(activity: Activity) = Unit
            })
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == Intent.ACTION_SCREEN_ON) tick.update { it + 1 } else refresh()
            }
        }
        runCatching { ContextCompat.registerReceiver(graph.app, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED) }
    }

    /** Looks at the clock again and reads today's use in the background. */
    fun refresh() {
        tick.update { it + 1 }
        graph.scope.launch(Dispatchers.IO) {
            ownUser = runCatching { graph.apps.serial(Process.myUserHandle()) }.getOrDefault(0)
            _exempt.value = exemptPackages()
            _usage.value = if (runCatching { graph.app.hasUsageAccess() }.getOrDefault(false)) {
                val today = graph.app.readUsage(1).last()
                UsageToday(today.date, today.apps.orEmpty(), System.currentTimeMillis())
            } else {
                null
            }
        }
    }

    private fun exemptPackages(): Set<String> = setOfNotNull(
        own,
        "com.android.settings",
        runCatching { graph.app.getSystemService(TelecomManager::class.java)?.defaultDialerPackage }.getOrNull(),
        runCatching {
            graph.app.packageManager.resolveActivity(Intent(Settings.ACTION_SETTINGS), 0)?.activityInfo?.packageName
        }.getOrNull(),
    )

    /** How long [key] was used today, or null when that is not known. */
    fun usedToday(key: AppKey): Long? {
        val today = _usage.value?.takeIf { it.day == LocalDate.now() } ?: return null
        return if (key.user == ownUser) today.apps[key.pkg] ?: 0 else null
    }

    private fun reasons(key: AppKey) = gateReasons(config.value, key, ZonedDateTime.now(), usedToday(key), exempt.value)

    /** Null when the app may open straight away. Answers from the cache, and renews it if a limit depends on old numbers. */
    fun gate(key: AppKey): GateReason? {
        val old = System.currentTimeMillis() - (_usage.value?.readAt ?: 0) > 30_000
        if (old && config.value.limitFor(key) != null) refresh()
        return reasons(key).firstOrNull()
    }

    /** What is still in the way once the reasons in [passed] have been answered. */
    fun nextGate(key: AppKey, passed: Set<GateReason>): GateReason? = reasons(key).firstOrNull { it !in passed }

    fun setHidden(key: AppKey, on: Boolean) {
        if (key.pkg == own) return
        config.update { it.copy(hidden = if (on) it.hidden + key else it.hidden - key) }
        if (on) {
            graph.layout.update { layout ->
                withoutHiddenApp(layout, key) { graph.apps.findSamePackage(it)?.key ?: it }
                    .also { if (it !== layout) taken = Taken(key, layout, it) }
            }
        } else {
            // Only while nothing else on the pages has changed since.
            val last = taken?.takeIf { it.key == key } ?: return
            taken = null
            graph.layout.update { if (it == last.after && graph.apps.findSamePackage(key) != null) last.before else it }
        }
    }

    fun setLocked(key: AppKey, on: Boolean) {
        if (on && key.pkg == own) return
        // Unlocking takes every entry for the app, since any of them would still lock it.
        config.update {
            it.copy(locked = if (on) it.locked + key else it.locked.filterNot { l -> l.pkg == key.pkg && l.user == key.user }.toSet())
        }
    }

    fun startMode(id: String, minutes: Int?) = config.update { turnOn(it, id, minutes, ZonedDateTime.now()) }

    fun stopMode() = config.update { turnOff(it, ZonedDateTime.now()) }

    fun saveMode(mode: FocusMode) = config.update { c ->
        val known = c.modes.any { it.id == mode.id }
        c.copy(modes = if (known) c.modes.map { if (it.id == mode.id) mode else it } else c.modes + mode)
    }

    fun deleteMode(id: String) = config.update {
        it.copy(modes = it.modes.filter { m -> m.id != id }, on = it.on?.takeIf { on -> on.mode != id }, offUntil = it.offUntil - id)
    }

    /** A null [minutes] removes the limit. */
    fun setLimit(key: AppKey, minutes: Int?) {
        if (key.pkg == own) return
        config.update { c ->
            val others = c.limits.filterNot { it.app.pkg == key.pkg && it.app.user == key.user }
            c.copy(limits = if (minutes == null) others else others + AppLimit(key, minutes))
        }
    }

    fun allowFiveMore(key: AppKey) = config.update { fiveMore(it, key, usedToday(key) ?: 0, LocalDate.now().toString()) }

    fun ignoreLimitToday(key: AppKey) = config.update { ignoreToday(it, key, LocalDate.now().toString()) }
}
