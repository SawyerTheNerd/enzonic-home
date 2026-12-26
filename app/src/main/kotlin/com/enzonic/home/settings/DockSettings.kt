package com.enzonic.home.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.Graph
import com.enzonic.home.graph
import com.enzonic.home.model.Appearance
import com.enzonic.home.model.DockLook
import com.enzonic.home.model.DockShow
import com.enzonic.home.model.Layout
import com.enzonic.home.model.LayoutOps
import com.enzonic.home.model.PlateShape
import com.enzonic.home.ui.ChoiceRow
import com.enzonic.home.ui.SliderRow
import com.enzonic.home.ui.SwitchRow
import com.enzonic.home.ui.home.dockPlate
import kotlin.math.roundToInt

@Composable
fun DockSettings(host: SettingsActivity) {
    val graph = host.graph
    val appearance by graph.appearance.state.collectAsStateWithLifecycle()
    val layout by graph.layout.state.collectAsStateWithLifecycle()
    val dock = appearance.dock
    fun set(change: (DockLook) -> DockLook) {
        graph.appearance.update { it.copy(dock = change(it.dock)) }
    }

    ChoiceRow("Show the dock", DockShow.entries, dock.show, { it.title }) { show -> set { it.copy(show = show) } }
    if (dock.show == DockShow.NEVER) return

    // Icons that no longer fit a smaller dock move to the home pages.
    SliderRow(
        "Icons side by side",
        layout.dockColumns.toFloat(),
        Layout.DOCK_COLUMNS.first.toFloat()..Layout.DOCK_COLUMNS.last.toFloat(),
        Layout.DOCK_COLUMNS.count() - 2,
        { it.roundToInt().toString() },
    ) { columns -> graph.layout.update { LayoutOps.dockSize(it, columns.roundToInt(), it.dockPages) } }
    SliderRow(
        "Dock pages",
        layout.dockPages.toFloat(),
        Layout.DOCK_PAGES.first.toFloat()..Layout.DOCK_PAGES.last.toFloat(),
        Layout.DOCK_PAGES.count() - 2,
        { it.roundToInt().toString() },
    ) { pages -> graph.layout.update { LayoutOps.dockSize(it, it.dockColumns, pages.roundToInt()) } }
    if (layout.dockPages > 1) {
        SwitchRow("Endless scrolling", dock.endless, "After the last dock page comes the first") { on -> set { it.copy(endless = on) } }
    }

    WidgetHeight(graph, layout)

    ChoiceRow(
        "Background",
        PlateShape.entries,
        dock.background,
        { it.title },
    ) { shape -> set { it.copy(background = shape) } }
    if (dockPlate(dock.background, appearance.style) != PlateShape.NONE) {
        SliderRow("Background strength", dock.opacity, 0f..1f, 19, { "${(it * 100).roundToInt()}%" }) { value ->
            set { it.copy(opacity = value) }
        }
    }
    SwitchRow("Names under icons", dock.labels) { on -> set { it.copy(labels = on) } }
    SliderRow("Icon size", dock.iconScale, Appearance.SCALE, 29, { "${(it * 100).roundToInt()}%" }) { value ->
        set { it.copy(iconScale = value) }
    }
}

/** For the widget above the dock, which on the list home is above the favourites. */
@Composable
internal fun WidgetHeight(graph: Graph, layout: Layout) {
    if (layout.dockWidget == null) return
    SliderRow(
        "Widget height",
        layout.dockWidgetRows.toFloat(),
        Layout.DOCK_WIDGET_ROWS.first.toFloat()..Layout.DOCK_WIDGET_ROWS.last.toFloat(),
        Layout.DOCK_WIDGET_ROWS.count() - 2,
        { if (it.roundToInt() == 1) "1 row" else "${it.roundToInt()} rows" },
    ) { rows -> graph.layout.update { it.copy(dockWidgetRows = rows.roundToInt()) } }
}
