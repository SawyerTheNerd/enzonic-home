package com.enzonic.home

import android.app.Application
import android.content.Context
import android.util.Log
import com.enzonic.home.account.AccountFile
import com.enzonic.home.account.AccountRepository
import com.enzonic.home.account.keepWidgets
import com.enzonic.home.apps.AppRepository
import com.enzonic.home.apps.AppStyles
import com.enzonic.home.apps.Groups
import com.enzonic.home.apps.Headphones
import com.enzonic.home.apps.IconPacks
import com.enzonic.home.apps.IconStore
import com.enzonic.home.data.HomeJson
import com.enzonic.home.data.Store
import com.enzonic.home.data.newHttpClient
import com.enzonic.home.feed.FeedRepository
import com.enzonic.home.focus.Breaks
import com.enzonic.home.focus.FocusRepository
import com.enzonic.home.model.Appearance
import com.enzonic.home.model.DeviceState
import com.enzonic.home.model.Layout
import com.enzonic.home.model.LayoutOps
import com.enzonic.home.model.MyThemes
import com.enzonic.home.model.WidgetItem
import com.enzonic.home.model.withoutRepeatedIds
import com.enzonic.home.notifications.Digest
import com.enzonic.home.notifications.NotificationRepository
import com.enzonic.home.search.SearchRepository
import com.enzonic.home.settings.Backup
import com.enzonic.home.settings.WallpaperSetter
import com.enzonic.home.ui.home.HomeState
import com.enzonic.home.ui.home.PendingWidget
import com.enzonic.home.widgets.ReservedWidget
import com.enzonic.home.widgets.WidgetHost
import com.enzonic.home.widgets.stillWaiting
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.nullable

/** The parts of a copy kept for Undo that can hold shortcuts. */
@Serializable
private class HeldCopy(val layout: Layout? = null, val appearance: Appearance? = null)

class HomeApp : Application() {
    val graph by lazy { Graph(this) }
}

val Context.graph: Graph get() = (applicationContext as HomeApp).graph

/** Everything with one instance per process. Features add their repository here. */
class Graph(val app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val stores = ConcurrentHashMap<String, Store<*>>()

    fun <T> store(name: String, serializer: KSerializer<T>, default: T) =
        Store(File(app.filesDir, "home/$name.json"), serializer, default, scope).also { stores[name] = it }

    val layout = store("layout", Layout.serializer(), Layout())
    val appearance = store("appearance", Appearance.serializer(), Appearance())
    val device = store("device", DeviceState.serializer(), DeviceState())
    val myThemes = store("my-themes", MyThemes.serializer(), MyThemes())

    /** A widget whose setup is in front, on disk since Android may end Home meanwhile. Its id means nothing elsewhere. */
    val pendingWidget =
        Store(File(app.noBackupFilesDir, "pending-widget.json"), PendingWidget.serializer().nullable, null, scope)

    /** The same for widgets other apps ask to add, while Android's permission question is in front. */
    val reservedWidgets = Store(
        File(app.noBackupFilesDir, "reserved-widgets.json"),
        ListSerializer(ReservedWidget.serializer()),
        emptyList(),
        scope,
    )

    /** Settings asked for the widget picker. Home has it, and opens it when it is next in front. */
    var widgetsAsked = false

    val apps = AppRepository(app, scope)
    val icons = IconStore(app, apps, scope)
    val widgets = WidgetHost(app)
    val notifications by lazy { NotificationRepository(this) }
    val focus by lazy { FocusRepository(this) }
    val feed by lazy { FeedRepository(this) }
    val search by lazy { SearchRepository(this) }
    val account by lazy { AccountRepository(this) }
    val http by lazy { newHttpClient() }
    val iconPacks by lazy { IconPacks(this) }
    val appStyles by lazy { AppStyles(this) }
    val wallpaper by lazy { WallpaperSetter(this) }
    val groups by lazy { Groups(this) }
    val headphones by lazy { Headphones(this) }
    val breaks by lazy { Breaks(this) }
    val digest by lazy { Digest(this) }
    val backup by lazy { Backup(this).also { it.reload = { name, text -> stores[name]?.replace(text) ?: true } } }

    init {
        // Before anything draws the layout.
        layout.update { it.withoutRepeatedIds() }
        forgetWidgetsOfAnotherPhone()
        scope.launch {
            apps.removed.collect { gone -> layout.update { LayoutOps.removePackage(it, gone.pkg, gone.user) } }
        }
        // Tabs and folders are built here, so they hear of an uninstall before all apps has been drawn.
        scope.launch { groups }
        scope.launch { keepPinsInStep() }
        scope.launch {
            // Ids left over from a crash between allocating and saving. Later removals release their own id.
            apps.apps.first { it != null }
            // Read before the layout: a finished widget goes into the layout before it stops waiting.
            val waiting = pendingWidget.value?.widgetId
            reservedWidgets.update { stillWaiting(it, System.currentTimeMillis()) }
            val asked = reservedWidgets.value.map { it.widgetId }
            val placed = layout.value.allItems().filterIsInstance<WidgetItem>().mapNotNull { it.widgetId }.toSet()
            widgets.releaseUnused(placed + listOfNotNull(waiting) + asked)
        }
    }

    /** Widget ids mean nothing on another phone, where a restored backup could even show the wrong widget. */
    private fun forgetWidgetsOfAnotherPhone() {
        val mark = File(app.noBackupFilesDir, "this-phone")
        if (mark.exists()) return
        layout.update { keepWidgets(it, Layout()) }
        runCatching { mark.createNewFile() }.onFailure { Log.w("Home", "Could not mark this phone", it) }
    }

    /**
     * Android keeps a pinned shortcut alive only while Home says it still shows it. New ones are said at once; one is
     * only let go when Undo can no longer bring its icon back.
     */
    private suspend fun keepPinsInStep() {
        var sent: Pins = emptyMap()
        fun send(next: Pins, hidden: Set<Pair<String, Long>>) {
            // The layout doesn't hold all of a hidden app's shortcuts, so one not said yet is left alone.
            val said = next.filterKeys { it !in hidden || it in sent }
            for (owner in sent.keys + said.keys) {
                val ids = said[owner].orEmpty()
                if (ids != sent[owner].orEmpty()) apps.setPinned(owner.first, owner.second, ids.toList())
            }
            sent = said
        }
        combine(layout.state, appearance.state, focus.config.state) { l, a, f ->
            pinsOf(l, a) to f.hidden.map { it.pkg to it.user }.toSet()
        }.distinctUntilChanged().collectLatest { (wanted, hidden) ->
            // An app's first call replaces what Android held for it, so it has to include the kept copies.
            val atStart: Pins = if (wanted.keys.any { it !in sent }) heldPins() else emptyMap()
            send(mergePins(sent, wanted, atStart), hidden)
            delay(HomeState.SNACK_MS + 1500)
            val rest = mergePins(wanted, sent.filterKeys { it in hidden })
            if (rest != sent) send(mergePins(rest, heldPins()), hidden)
        }
    }

    /** Shortcuts in the layouts kept to undo a restore or a layout from the account. */
    private suspend fun heldPins(): Pins = withContext(Dispatchers.IO) {
        // The second is there while a restore has not finished.
        val restores = listOf("restore-undo.json", "restore-unfinished.json").mapNotNull { name ->
            runCatching {
                HomeJson.decodeFromString(HeldCopy.serializer(), File(app.noBackupFilesDir, name).readText())
            }.getOrNull()
        }
        val account = AccountFile(File(app.filesDir, "home/account.json")).read().previous
        restores.fold(pinsOf(account?.layout, account?.appearance)) { all, copy ->
            mergePins(all, pinsOf(copy.layout, copy.appearance))
        }
    }
}
