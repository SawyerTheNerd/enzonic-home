package com.enzonic.home.ui.home

import androidx.compose.ui.semantics.CustomAccessibilityAction
import com.enzonic.home.model.Drop
import com.enzonic.home.model.Layout
import com.enzonic.home.model.LayoutOps
import com.enzonic.home.settings.SettingsPage

/** Whether items are fixed where they are: no dragging, resizing or removing. */
val HomeState.layoutLocked: Boolean get() = graph.appearance.value.pages.locked

/** True, after saying how to unlock, when the layout must not change. */
fun HomeState.refuseWhenLocked(): Boolean {
    if (!layoutLocked) return false
    show(Snack("The layout is locked. Unlock it in Pages and grid", "Open") { openSettings(SettingsPage.HOME.key) })
    return true
}

private fun HomeState.step(id: String, dx: Int, dy: Int, dw: Int, dh: Int) {
    if (refuseWhenLocked()) return
    var fits = false
    edit { now -> LayoutOps.step(now, id, dx, dy, dw, dh).also { fits = it != null } ?: now }
    if (!fits) show(Snack("No room there"))
}

/** Makes the widget above the dock [by] rows taller. */
fun HomeState.stretchDockWidget(by: Int) {
    if (refuseWhenLocked()) return
    if (graph.layout.value.dockWidgetRows + by !in Layout.DOCK_WIDGET_ROWS) return show(Snack("No room there"))
    edit { it.copy(dockWidgetRows = (it.dockWidgetRows + by).coerceIn(Layout.DOCK_WIDGET_ROWS)) }
}

/** Takes the widget above the dock to the showing page, or the next with room, and shows it there. */
fun HomeState.dockWidgetToPage() {
    if (refuseWhenLocked()) return
    val item = graph.layout.value.dockWidget ?: return
    edit { now ->
        val (w, h) = now.dockWidgetSpan()
        if (now.dockWidget?.id != item.id) now else LayoutOps.add(LayoutOps.remove(now, item.id), item, w, h, page)
    }
    val at = graph.layout.value.pages.indexOfFirst { p -> p.items.any { it.item.id == item.id } }
    if (at >= 0) goTo(at)
}

/**
 * Moving and resizing for someone who can't drag, offered by screen readers on the item itself. An icon in the dock
 * moves along the dock; anything on a page moves by one grid step.
 */
fun HomeState.moveActions(id: String, resizable: Boolean): List<CustomAccessibilityAction> {
    fun action(name: String, act: () -> Unit) = CustomAccessibilityAction(name) { act(); true }
    val layout = graph.layout.value
    if (layout.dock.any { it.id == id }) {
        fun move(by: Int) {
            if (refuseWhenLocked()) return
            edit { now ->
                val at = now.dock.indexOfFirst { it.id == id }
                val item = now.dock.getOrNull(at)
                if (item == null || at + by !in now.dock.indices) now else LayoutOps.drop(now, item, Drop.Dock(at + by)) ?: now
            }
        }
        return listOf(action("Move earlier in the dock") { move(-1) }, action("Move later in the dock") { move(1) })
    }
    if (layout.dockWidget?.id == id) {
        return listOfNotNull(
            if (graph.listHome) null else action("Move to a page") { dockWidgetToPage() },
            action("Make taller") { stretchDockWidget(1) },
            action("Make shorter") { stretchDockWidget(-1) },
        )
    }
    if (layout.pages.none { p -> p.items.any { it.item.id == id } }) return emptyList()
    val moves = listOf(
        action("Move left") { step(id, -1, 0, 0, 0) },
        action("Move right") { step(id, 1, 0, 0, 0) },
        action("Move up") { step(id, 0, -1, 0, 0) },
        action("Move down") { step(id, 0, 1, 0, 0) },
    )
    if (!resizable) return moves
    return moves + listOf(
        action("Make wider") { step(id, 0, 0, 1, 0) },
        action("Make narrower") { step(id, 0, 0, -1, 0) },
        action("Make taller") { step(id, 0, 0, 0, 1) },
        action("Make shorter") { step(id, 0, 0, 0, -1) },
    )
}
