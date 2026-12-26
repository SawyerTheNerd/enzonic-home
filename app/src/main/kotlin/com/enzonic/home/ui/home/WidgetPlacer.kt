package com.enzonic.home.ui.home

import android.app.Activity
import android.appwidget.AppWidgetProviderInfo
import androidx.activity.result.ActivityResult
import androidx.activity.result.ActivityResultLauncher
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.enzonic.home.Graph
import com.enzonic.home.model.AppKey
import com.enzonic.home.model.Drop
import com.enzonic.home.model.FolderItem
import com.enzonic.home.model.Layout
import com.enzonic.home.model.LayoutOps
import com.enzonic.home.model.PanelItem
import com.enzonic.home.model.StackItem
import com.enzonic.home.model.StyleId
import com.enzonic.home.model.WideItem
import com.enzonic.home.model.WidgetItem
import kotlinx.serialization.Serializable

/**
 * A widget whose id is reserved but that isn't placed yet. [existing] and [onto] are item ids. [dragged] is one dropped
 * from the picker, on the cell [x], [y] of [page] when it wasn't dropped onto something, or above the dock with [dock].
 */
@Serializable
data class PendingWidget(
    val widgetId: Int,
    val existing: String? = null,
    val onto: String? = null,
    val page: Int = 0,
    val x: Int? = null,
    val y: Int? = null,
    val dragged: Boolean = false,
    val dock: Boolean = false,
)

/**
 * [layout] with [item] on or in [onto] when that is still there, or at [spot] when it still fits, or else [w] by [h] cells
 * of its own from [page] on. The [list] home shows no pages, so there it goes above the favourites, in the place that
 * is above the dock in other styles.
 */
internal fun withWidget(
    layout: Layout,
    item: WideItem,
    w: Int,
    h: Int,
    list: Boolean,
    page: Int = 0,
    onto: String? = null,
    spot: Drop? = null,
): Layout {
    fun drop(at: Drop) =
        LayoutOps.drop(layout, item, at, (w * layout.unit).coerceAtMost(layout.gridW), (h * layout.unit).coerceAtMost(layout.gridH))
    onto?.let { LayoutOps.stack(layout, item, it) }?.let { return it }
    if (list) return drop(Drop.Dock(0)) ?: layout
    return spot?.let(::drop) ?: LayoutOps.add(layout, item, w * layout.unit, h * layout.unit, page)
}

/** Whether home is the one list, which has a single place for widgets and no pages. */
internal val Graph.listHome get() = appearance.value.style == StyleId.LIST

/**
 * The cells [info] asks for, on pages of [width] by [height] pixels. On the list home a widget is as wide as the
 * screen, and its rows are the ones above a dock.
 */
internal fun Graph.widgetSpan(info: AppWidgetProviderInfo, width: Float, height: Float): Pair<Int, Int> {
    val grid = layout.value
    val row = if (listHome) WIDGET_ROW.value * app.resources.displayMetrics.density else height / grid.rows
    return widgets.span(info, (width / grid.columns).coerceAtLeast(1f), row.coerceAtLeast(1f))
}

/**
 * Adds an Android widget: reserve an id, get permission to bind it, run the widget's own setup, then place it.
 * Any step the user backs out of gives the id back.
 */
class WidgetPlacer(private val home: HomeState) {
    /** Registered by the activity, which receives the results. */
    var bindLauncher: ActivityResultLauncher<Intent>? = null

    /** The widget, panel or stack the next one added goes on top of, or the folder it goes in, until the picker closes. */
    var onto: String? = null

    /** The stack whose editor is open. The stack's own cell draws it, so a menu only has to name it here. */
    var editingStack by mutableStateOf<String?>(null)

    /** Outlives the activity and the process, either of which Android may end while its question or the setup is in front. */
    private var pending: PendingWidget?
        get() = home.graph.pendingWidget.value
        set(value) = home.graph.pendingWidget.update { value }

    /** What was last put in a stack, for the stack to turn to. */
    var stacked by mutableStateOf<String?>(null)

    private val host get() = home.graph.widgets

    /**
     * [existing] is a restored widget that has to be bound again on this phone. [at] is where one dragged out of the
     * picker was dropped.
     */
    fun start(info: AppWidgetProviderInfo, existing: WidgetItem? = null, at: Drop? = null) {
        val cell = at as? Drop.Cell
        val target = when (at) {
            null -> onto
            is Drop.Merge -> at.targetId
            else -> null
        }
        // Noted now: what is showing may have changed by the time a question below is answered. The id comes later.
        val wanted = PendingWidget(0, existing?.id, target, cell?.page ?: home.page, cell?.x, cell?.y, at != null, at is Drop.Dock)
        home.overlay = null
        home.closeDrawer()
        abandon()
        if (!host.needsSetup(info)) return reserve(info, wanted)
        // The setup screen is the widget's app too, and may list what's in it. Asked before an id is reserved, so a
        // question that is dismissed leaves none behind.
        val key = AppKey(info.provider.packageName, "", home.graph.apps.serial(info.profile))
        home.gated(home.graph.apps.findSamePackage(key)?.key ?: key) { reserve(info, wanted) }
    }

    private fun reserve(info: AppWidgetProviderInfo, wanted: PendingWidget) {
        abandon()
        val id = runCatching { host.allocate() }.getOrNull()
            ?: return home.show(Snack("This phone doesn't let Home add widgets"))
        pending = wanted.copy(widgetId = id)
        if (host.bind(id, info)) {
            setUp()
        } else {
            runCatching { bindLauncher?.launch(host.bindIntent(id, info)) ?: abandon() }.onFailure {
                abandon()
                home.show(Snack("This phone doesn't let Home add widgets"))
            }
        }
    }

    /** A widget dragged out of the picker and dropped. It is added only once Android's questions are through. */
    fun dropped(info: AppWidgetProviderInfo, item: WidgetItem, at: Drop, span: Pair<Int, Int>) {
        // Said before the questions, not after them.
        if (LayoutOps.drop(home.graph.layout.value, item, at, span.first, span.second) == null) {
            return home.show(Snack("No room there"))
        }
        start(info, at = at)
    }

    fun onBindResult(result: ActivityResult) {
        if (result.resultCode == Activity.RESULT_OK) setUp() else abandon()
    }

    private fun setUp() {
        val p = pending ?: return
        // The two are saved apart, so Android may end Home with the widget placed and still noted as waiting.
        if (isPlaced(p.widgetId)) {
            pending = null
            return
        }
        val info = host.info(p.widgetId) ?: return lost()
        if (!host.needsSetup(info)) return finish()
        if (!host.configure(home.activity, p.widgetId, SETUP_REQUEST)) {
            abandon()
            home.show(Snack("That widget's setup screen didn't open"))
        }
    }

    fun onConfigureResult(resultCode: Int) {
        if (pending == null) return
        if (resultCode == Activity.RESULT_OK) finish() else abandon()
    }

    private fun finish() {
        val p = pending ?: return
        val info = host.info(p.widgetId) ?: return lost()
        val user = home.graph.apps.serial(info.profile)
        if (p.existing != null) {
            // Taken off Home while its setup screen was open: nothing is left to take the new id.
            val old = home.graph.layout.value.find(p.existing) as? WidgetItem ?: return abandon()
            home.edit { l ->
                LayoutOps.replace(l, p.existing) { (it as? WidgetItem)?.copy(user = user, widgetId = p.widgetId) ?: it }
            }
            pending = null
            old.widgetId?.takeIf { it != p.widgetId }?.let(host::release)
            return
        }
        val cell = home.drag.pageBounds
        // The pages have no size yet when the activity was rebuilt behind the setup screen, so estimate from the screen.
        val screen = home.activity.resources.displayMetrics
        val width = if (cell.width > 0f) cell.width else screen.widthPixels.toFloat()
        val height = if (cell.height > 0f) cell.height else screen.heightPixels * 0.75f
        val (w, h) = home.graph.widgetSpan(info, width, height)
        val item = WidgetItem(
            provider = info.provider.flattenToString(),
            label = info.loadLabel(home.activity.packageManager).orEmpty(),
            user = user,
            widgetId = p.widgetId,
        )
        val spot = if (p.dock) Drop.Dock(0) else p.x?.let { x -> p.y?.let { y -> Drop.Cell(p.page, x, y) } }
        put(item, w, h, p.onto, p.page, spot, undo = p.dragged)
        // Only now: until the layout holds the id, this is what keeps it from being freed.
        pending = null
    }

    fun place(item: PanelItem) {
        val onto = onto
        home.overlay = null
        home.closeDrawer()
        put(item, item.kind.w, item.kind.h, onto, home.page)
    }

    /** Puts [item] where [withWidget] says, then shows it. With [undo] it can be taken back, as other drops can. */
    private fun put(item: WideItem, w: Int, h: Int, onto: String?, page: Int, spot: Drop? = null, undo: Boolean = false) {
        val before = home.graph.layout.value
        val list = home.graph.listHome
        home.edit { withWidget(it, item, w, h, list, page, onto, spot) }
        // No page turns to show where it went on the list home, so that says it.
        if (undo || list) offerUndo(before, item)
        stacked = item.id.takeIf { home.graph.layout.value.inStack(it) }
        if (onto != null && home.graph.layout.value.find(onto) is FolderItem) {
            home.overlay = Overlay.Folder(onto)
            return
        }
        val at = home.graph.layout.value.pages.indexOfFirst { page ->
            page.items.any { placed -> placed.item.id == item.id || (placed.item as? StackItem)?.items?.any { it.id == item.id } == true }
        }
        // The list home has no such page, but the feed may be showing instead of it.
        if (at >= 0 || list) home.goTo(at.coerceAtLeast(0))
    }

    private fun offerUndo(before: Layout, item: WideItem) {
        val after = home.graph.layout.value
        home.show(Snack(if (after.inStack(item.id)) "Added to stack" else "Added to home", "Undo") {
            // Only undo if nothing else changed since, or the undo would throw that change away.
            home.edit { if (it == after) before else it }
            if (home.graph.layout.value.find(item.id) == null) (item as? WidgetItem)?.widgetId?.let(host::release)
        })
    }

    private fun Layout.inStack(id: String) = allItems().any { it is StackItem && it.items.any { inside -> inside.id == id } }

    private fun isPlaced(widgetId: Int) =
        home.graph.layout.value.allItems().any { it is WidgetItem && it.widgetId == widgetId }

    /** Gives back the id of a widget still waiting, unless it did reach the layout. */
    private fun abandon() {
        pending?.let { if (!isPlaced(it.widgetId)) host.release(it.widgetId) }
        pending = null
    }

    private fun lost() {
        abandon()
        home.show(Snack("That widget couldn't be added"))
    }

    companion object {
        /** "Widget settings" of a widget already placed. Its result needs nothing: the widget updates itself. */
        const val CONFIGURE_REQUEST = 7001

        /** Setup of a widget being added. A code of its own, so changing another widget never places a waiting one. */
        const val SETUP_REQUEST = 7002
    }
}
