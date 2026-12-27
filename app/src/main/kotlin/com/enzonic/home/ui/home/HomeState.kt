package com.enzonic.home.ui.home

import android.animation.ValueAnimator
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import com.enzonic.home.Graph
import com.enzonic.home.apps.Links
import com.enzonic.home.apps.PhoneActions
import com.enzonic.home.apps.ScreenControl
import com.enzonic.home.focus.GateReason
import com.enzonic.home.focus.Owner
import com.enzonic.home.focus.covers
import com.enzonic.home.model.Action
import com.enzonic.home.model.ActionItem
import com.enzonic.home.model.AppItem
import com.enzonic.home.model.AppKey
import com.enzonic.home.model.DockShow
import com.enzonic.home.model.FolderItem
import com.enzonic.home.model.GestureAction
import com.enzonic.home.model.Item
import com.enzonic.home.model.Layout
import com.enzonic.home.model.LayoutOps
import com.enzonic.home.model.LinkItem
import com.enzonic.home.model.Page
import com.enzonic.home.model.ShortcutItem
import com.enzonic.home.model.StackItem
import com.enzonic.home.model.StyleId
import com.enzonic.home.model.ThemeMode
import com.enzonic.home.model.WideItem
import com.enzonic.home.model.WidgetItem
import com.enzonic.home.model.children
import com.enzonic.home.notifications.Notice
import com.enzonic.home.notifications.sendFrom
import com.enzonic.home.settings.SettingsActivity
import com.enzonic.home.settings.SettingsPage
import com.enzonic.home.ui.notifications.appKey
import com.enzonic.home.ui.theme.launchOptions
import com.enzonic.home.ui.theme.opening
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Full-screen things that open over the home pages. Back and the Home button close them. */
sealed interface Overlay {
    data object Search : Overlay
    data object Notifications : Overlay
    data object Focus : Overlay
    data object HomeMenu : Overlay
    data object WidgetPicker : Overlay
    data object Pages : Overlay

    /** Explains the service that locks the screen before sending the user to turn it on. */
    data object ScreenControlNeeded : Overlay
    data class Folder(val id: String) : Overlay
}

/** The long-press menu of one item. [placed] is false for apps in the all-apps list. */
data class ItemMenu(val item: Item, val anchor: Rect, val placed: Boolean)

/** A picker or editor opened from a menu. The menu has closed by then, so these are kept here. */
sealed interface HomeDialog {
    /** What a swipe on this icon or folder does. */
    data class Swipe(val item: Item) : HomeDialog
    data object AddAction : HomeDialog
    data object AddShortcut : HomeDialog

    /** What to stack with the widget, panel or stack [id]. */
    data class Stack(val id: String) : HomeDialog

    /** The name and picture of an app ([app]) or of an item on the home pages ([itemId]). */
    data class Icon(val app: AppKey?, val itemId: String?, val name: String) : HomeDialog
}

/** An app that needs a yes, a fingerprint or patience before it opens. */
class GateRequest(val key: AppKey, val reason: GateReason, val open: () -> Unit)

data class Snack(val text: String, val action: String? = null, val onAction: () -> Unit = {})

/** What the home screen is showing right now, and the actions every part of it shares. */
@Stable
class HomeState(val graph: Graph, val activity: ComponentActivity, val scope: CoroutineScope) {
    var overlay by mutableStateOf<Overlay?>(null)
    var menu by mutableStateOf<ItemMenu?>(null)
    var gate by mutableStateOf<GateRequest?>(null)
    var snack by mutableStateOf<Snack?>(null)
        private set

    /** The widget or panel whose edges are being dragged. */
    var resizing by mutableStateOf<String?>(null)

    /** Which home page is in front, not counting the feed. */
    var page by mutableIntStateOf(0)

    /** True while the daily feed, left of the first page, is in front. */
    var onFeed by mutableStateOf(false)

    /** A page the pager should turn to. The home screen clears it once it is there. */
    var pageRequest by mutableStateOf<Int?>(null)

    /** The app, shortcut or folder whose name is being edited. */
    var renaming by mutableStateOf<Item?>(null)

    var dialog by mutableStateOf<HomeDialog?>(null)

    /** Whether the page around these controls is dark, for the switch between light and dark. */
    var dark = false

    /** Set by the action that shows or hides the dock; null follows the settings. */
    var dockShown by mutableStateOf<Boolean?>(null)

    /** Set while a two-finger gesture or a swipe after a tap owns the touch, so the page's own swipes let go of it. */
    var gestureTaken = false

    /** The list style shows all apps under a letter, which Home closes before it does anything else. */
    var lettersOpen = false

    /** Nothing is open or being moved. */
    val isAtRest get() = overlay == null && menu == null && gate == null && renaming == null && dialog == null &&
        resizing == null && widgets.editingStack == null &&
        drag.item == null && drawer.targetValue == 0f

    /** Goes up each time the Home button is pressed while Home is open. */
    var homePresses by mutableIntStateOf(0)

    /** How far the all-apps list is open, 0 to 1. */
    val drawer = Animatable(0f)
    val drag = DragState(this)
    val widgets = WidgetPlacer(this)
    val phone = PhoneActions(activity)

    private var snackJob: Job? = null

    /** Last, so that a result delivered while it is made finds everything else ready. */
    val shortcutMaker = ShortcutMaker(this)

    fun goTo(page: Int) {
        pageRequest = page
    }

    /** Movement is off, in Home or in Android's own settings. */
    private val still get() = graph.appearance.value.motion.speed == 0f || !ValueAnimator.areAnimatorsEnabled()

    fun openDrawer() = scope.launch { if (still) drawer.snapTo(1f) else drawer.animateTo(1f, spring(stiffness = 500f)) }
    fun closeDrawer() = scope.launch { if (still) drawer.snapTo(0f) else drawer.animateTo(0f, spring(stiffness = 700f)) }

    /** Finishes a swipe on all apps: a flick decides, otherwise [open] says which way it was heading. */
    fun settleDrawer(velocityY: Float, open: Boolean) {
        val flick = 300 * activity.resources.displayMetrics.density
        if (if (velocityY < -flick) true else if (velocityY > flick) false else open) openDrawer() else closeDrawer()
    }

    /** Closes the front-most thing. Returns false when only the home pages are left. */
    fun back(): Boolean {
        when {
            gate != null -> gate = null
            dialog != null -> dialog = null
            renaming != null -> renaming = null
            menu != null -> menu = null
            overlay != null -> overlay = null
            drawer.targetValue > 0f -> closeDrawer()
            resizing != null -> resizing = null
            else -> return false
        }
        return true
    }

    fun onHomePressed(toFirstPage: Boolean) {
        val layout = graph.layout.value
        val atRest = isAtRest && !lettersOpen && !onFeed && page == layout.mainPage
        val action = graph.appearance.value.gestures.home
        if (toFirstPage && atRest && action.kind != GestureAction.NONE) return perform(action)
        gate = null
        renaming = null
        dialog = null
        menu = null
        overlay = null
        resizing = null
        drag.cancel()
        if (toFirstPage || graph.appearance.value.drawer.close) closeDrawer()
        if (toFirstPage) homePresses++
    }

    fun perform(action: Action, bounds: Rect? = null) {
        when (action.kind) {
            GestureAction.NONE -> Unit
            GestureAction.DRAWER -> openDrawer()
            GestureAction.SEARCH -> overlay = Overlay.Search
            GestureAction.NOTIFICATIONS -> overlay = Overlay.Notifications
            GestureAction.FOCUS -> overlay = Overlay.Focus
            GestureAction.MAIN_PAGE -> goTo(graph.layout.value.mainPage)
            GestureAction.FEED -> if (graph.appearance.value.pages.feed) goTo(FEED_PAGE) else show(Snack("The feed is off in Home's settings"))
            GestureAction.PAGES -> if (listStyle) show(Snack("The list style has one page")) else overlay = Overlay.Pages
            GestureAction.DOCK -> toggleDock()
            GestureAction.NIGHT -> graph.appearance.update { it.copy(theme = if (dark) ThemeMode.LIGHT else ThemeMode.DARK) }
            GestureAction.SETTINGS -> openSettings()
            GestureAction.APP -> action.app?.let { openInstalled(it, bounds) } ?: chooseAgain()
            GestureAction.SHORTCUT -> {
                val app = action.app
                val id = action.shortcut
                if (app != null && id != null) openShortcut(app.pkg, id, app.user, bounds) else chooseAgain()
            }
            GestureAction.SYSTEM_SHADE -> if (!phone.openShade()) overlay = Overlay.Notifications
            GestureAction.QUICK_SETTINGS -> orSay(phone.openQuickSettings())
            GestureAction.LOCK -> if (!ScreenControl.lock()) needScreenControl()
            GestureAction.RECENTS -> if (!ScreenControl.recents()) needScreenControl()
            GestureAction.ASSISTANT -> orSay(phone.openAssistant(), "This phone has no assistant")
            GestureAction.TORCH ->
                orSay(phone.toggleTorch(), if (phone.hasTorch) "The camera is using the torch" else "This phone has no torch")
            GestureAction.WALLPAPER -> openSettings(SettingsPage.WALLPAPER.key)
            GestureAction.PHONE_SETTINGS -> orSay(phone.openPhoneSettings())
        }
    }

    private val listStyle get() = graph.appearance.value.style == StyleId.LIST

    private fun toggleDock() {
        when {
            listStyle -> show(Snack("The list style has no dock"))
            // Nothing to draw yet, but turn it on so an icon can be dragged there.
            graph.layout.value.let { it.dock.isEmpty() && it.dockWidget == null } -> {
                dockShown = true
                show(Snack("The dock is empty"))
            }
            else -> dockShown = !(dockShown ?: (graph.appearance.value.dock.show == DockShow.ALWAYS))
        }
    }

    /** An action that lost its app, which only a damaged file can cause. */
    private fun chooseAgain() = show(Snack("Choose the app again", "Gestures") { openSettings("gestures") })

    /** Explains the accessibility service, unless it is on and Android still said no. */
    private fun needScreenControl() {
        if (ScreenControl.isOn) show(Snack("Android didn't allow that")) else overlay = Overlay.ScreenControlNeeded
    }

    /** Runs what the owner put on a swipe over [item]; on a cover folder with nothing put there, opens it. */
    fun swipe(item: Item, bounds: Rect? = null) {
        val action = item.swipeAction
        if (action != null) perform(action, bounds) else if (item is FolderItem && item.cover) overlay = Overlay.Folder(item.id)
    }

    private fun orSay(worked: Boolean, otherwise: String = "This phone doesn't allow that") {
        if (!worked) show(Snack(otherwise))
    }

    /** How something should appear as it opens. */
    private fun launchOptions(bounds: Rect?): Bundle? =
        launchOptions(graph.appearance.value.motion.opening, activity.window.decorView, bounds?.toAndroid())

    private fun launchApp(key: AppKey, bounds: Rect?) = graph.apps.launch(key, bounds?.toAndroid(), launchOptions(bounds))

    fun openSettings(page: String? = null) = SettingsActivity.start(activity, page)

    /** Opens an app after any lock, limit or focus mode agrees. The only way UI code should open apps. */
    fun open(key: AppKey, bounds: Rect? = null) = gated(key) {
        val opened = launchApp(key, bounds) ||
            graph.apps.findSamePackage(key)?.takeIf { it.key != key }?.let { launchApp(it.key, bounds) } == true
        if (!opened) {
            show(Snack("This app can't be opened right now"))
        } else if (graph.apps.privateApps.value.none { it.key == key }) {
            // What is opened most comes first in search and suggestions. The private space leaves no trace there.
            graph.search.record(graph.apps.findSamePackage(key)?.key ?: key)
        }
    }

    fun openShortcut(pkg: String, id: String, user: Long, bounds: Rect? = null) {
        val owner = graph.apps.apps.value?.firstOrNull { it.key.pkg == pkg && it.key.user == user }?.key ?: AppKey(pkg, "", user)
        gated(owner) {
            if (!graph.apps.launchShortcut(pkg, id, user, bounds?.toAndroid(), launchOptions(bounds))) {
                // Android only lets the default home app open another app's shortcuts.
                val why = if (graph.apps.canUseShortcuts()) "This shortcut no longer works"
                else "Make Home your default home app to open shortcuts"
                show(Snack(why))
            }
        }
    }

    /** Runs [open] once nothing stands between the user and [key]. */
    fun gated(key: AppKey, open: () -> Unit) {
        val reason = graph.focus.gate(key)
        if (reason == null) open() else gate = GateRequest(key, reason, open)
    }

    private fun openInstalled(key: AppKey, bounds: Rect?) {
        if (graph.apps.apps.value != null && graph.apps.findSamePackage(key) == null) {
            show(Snack("This app isn't installed", "Find it") { findInStore(key.pkg) })
        } else {
            open(key, bounds)
        }
    }

    fun tap(item: Item, bounds: Rect?) {
        when (item) {
            is AppItem -> openInstalled(item.app, bounds)
            is ShortcutItem -> openShortcut(item.pkg, item.shortcutId, item.user, bounds)
            is ActionItem -> perform(item.action, bounds)
            is LinkItem -> {
                val owner = graph.apps.findSamePackage(AppKey(item.pkg, "", item.user))?.key ?: AppKey(item.pkg, "", item.user)
                gated(owner) {
                    val opened = Links.open(activity, item, launchOptions(bounds))
                    orSay(opened, "This shortcut no longer works. Remove it and add it again")
                }
            }
            is FolderItem -> shownItems(item.items, graph.focus.hidden.value) { graph.apps.findSamePackage(it)?.key ?: it }
                .firstOrNull()?.takeIf { item.cover }?.let { tap(it, bounds) } ?: run { overlay = Overlay.Folder(item.id) }
            is WideItem, is StackItem -> Unit
        }
    }

    /** Opens what a notification points at, behind the same gate as its app. */
    fun openNotice(notice: Notice) {
        val key = appKey(notice.pkg)
        val intent = notice.content ?: return open(key)
        gated(key) {
            if (intent.sendFrom(activity)) {
                if (notice.autoCancel) graph.notifications.dismiss(listOf(notice.key))
                overlay = null
            } else {
                show(Snack("This notification can't be opened any more"))
            }
        }
    }

    /** Locking is free; taking a lock off needs the phone's owner. */
    fun toggleLock(key: AppKey) {
        val name = graph.apps.findSamePackage(key)?.label ?: "App"
        when {
            graph.focus.config.value.locked.covers(key) ->
                Owner.confirm(activity, "Unlock $name") { ok -> if (ok) graph.focus.setLocked(key, false) }
            !Owner.canConfirm(activity) -> show(Snack("Set a screen lock on this phone first"))
            else -> {
                graph.focus.setLocked(key, true)
                show(Snack("$name now asks before it opens"))
            }
        }
    }

    private fun findInStore(pkg: String) {
        val opened = runCatching {
            activity.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=$pkg")))
        }.isSuccess
        if (!opened) show(Snack("This phone has no app store"))
    }

    fun edit(change: (Layout) -> Layout) = graph.layout.update(change)

    /** A locked list stays as it is, and a widget there would push the favourites down. */
    fun openWidgetPicker() {
        overlay = if (graph.listHome && refuseWhenLocked()) null else Overlay.WidgetPicker
    }

    fun addApp(key: AppKey) {
        edit { LayoutOps.add(it, AppItem(app = key), fromPage = page) }
        show(Snack("Added to home"))
    }

    fun remove(item: Item) {
        if (refuseWhenLocked()) return
        val before = graph.layout.value
        edit { LayoutOps.dropEmptied(it, LayoutOps.remove(it, item.id)) }
        val after = graph.layout.value
        show(Snack("Removed from home", "Undo") {
            // Only undo if nothing else changed since, or the undo would throw that change away.
            edit { if (it == after) before else it }
        })
        releaseLater((listOf(item) + item.children).filterIsInstance<WidgetItem>())
    }

    fun removePage(page: Page) {
        if (refuseWhenLocked()) return
        val before = graph.layout.value
        edit { LayoutOps.removePage(it, page.id) }
        val at = before.pages.indexOfFirst { it.id == page.id }
        show(Snack("Page removed", "Undo") {
            edit { l ->
                // A second tap must not add it again: two pages with one id stop Home.
                if (l.pages.any { it.id == page.id }) l
                else l.copy(pages = l.pages.toMutableList().apply { add(at.coerceIn(0, size), page) }, main = before.main)
            }
        })
        releaseLater(page.widgets)
    }

    /** Lets go of widgets once the chance to undo has passed. */
    private fun releaseLater(widgets: List<WidgetItem>) {
        if (widgets.any { it.widgetId != null }) scope.launch {
            delay(SNACK_MS + 1000)
            for (w in widgets) if (graph.layout.value.find(w.id) == null) w.widgetId?.let { graph.widgets.release(it) }
        }
    }

    fun show(message: Snack) {
        snack = message
        snackJob?.cancel()
        snackJob = scope.launch {
            delay(SNACK_MS)
            snack = null
        }
    }

    fun dismissSnack() {
        snackJob?.cancel()
        snack = null
    }

    companion object {
        /** The feed's place in [goTo], left of the first page. */
        const val FEED_PAGE = -1
        const val SNACK_MS = 4500L
    }
}

fun Rect.toAndroid() = android.graphics.Rect(left.toInt(), top.toInt(), right.toInt(), bottom.toInt())
