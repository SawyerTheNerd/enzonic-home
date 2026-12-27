package com.enzonic.home.settings

import android.content.Intent
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.HomeActivity
import com.enzonic.home.apps.addDashboard
import com.enzonic.home.graph
import com.enzonic.home.model.Appearance
import com.enzonic.home.model.BarStyle
import com.enzonic.home.model.Indicator
import com.enzonic.home.model.Labels
import com.enzonic.home.model.Layout
import com.enzonic.home.model.LayoutOps
import com.enzonic.home.model.PageEffect
import com.enzonic.home.model.Pages
import com.enzonic.home.model.SearchBarPlace
import com.enzonic.home.model.StyleId
import com.enzonic.home.ui.ActionRow
import com.enzonic.home.ui.ChoiceRow
import com.enzonic.home.ui.Edge
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.SectionTitle
import com.enzonic.home.ui.SliderRow
import com.enzonic.home.ui.SwitchRow
import com.enzonic.home.ui.home.whatMoved
import com.enzonic.home.ui.theme.Ink
import com.enzonic.home.ui.theme.Lime
import com.enzonic.home.ui.theme.LocalLook
import kotlin.math.roundToInt

/** Everything about the home pages: the grid, how pages move, the search bar, the screen around them and the labels. */
@Composable
fun HomePageSettings(host: SettingsActivity) {
    val graph = host.graph
    val appearance by graph.appearance.state.collectAsStateWithLifecycle()
    val layout by graph.layout.state.collectAsStateWithLifecycle()
    val feed by graph.feed.config.state.collectAsStateWithLifecycle()
    val look = LocalLook.current
    // The list home is one page of names, with no grid, dock or page marks.
    val list = look.spec.id == StyleId.LIST
    val pages = appearance.pages
    val labels = appearance.labels
    fun edit(change: (Appearance) -> Appearance) = graph.appearance.update(change)
    fun editPages(change: (Pages) -> Pages) = edit { it.copy(pages = change(it.pages)) }
    fun editLabels(change: (Labels) -> Labels) = edit { it.copy(labels = change(it.labels)) }

    if (!list) {
        // What the last change of grid pushed somewhere else.
        var note by remember { mutableStateOf<String?>(null) }
        fun editGrid(change: (Layout) -> Layout) = graph.layout.update { before -> change(before).also { note = whatMoved(before, it) } }

        SectionTitle("Grid")
        ChoiceRow("Columns", Layout.COLUMNS.toList(), layout.columns, { "$it" }) { n -> editGrid { LayoutOps.regrid(it, n, it.rows) } }
        ChoiceRow(
            "Rows", Layout.ROWS.toList(), layout.rows, { "$it" },
            detail = "Icons that no longer fit move to another page",
        ) { n -> editGrid { LayoutOps.regrid(it, it.columns, n) } }
        SwitchRow("Half cells", layout.unit == 2, "Place icons and widgets between columns and rows") { on ->
            editGrid { LayoutOps.halfCells(it, on) }
        }
        SwitchRow("Overlapping widgets", layout.overlap, "Let widgets lie on each other") { on -> editGrid { LayoutOps.overlap(it, on) } }
        note?.let {
            Text(
                it,
                Modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }

    SectionTitle("Pages")
    SwitchRow("Daily feed", pages.feed, "A page to the left of the first one") { on -> editPages { it.copy(feed = on) } }
    SliderRow("Space at the sides", pages.padH.toFloat(), 0f..64f, 15, { "${it.roundToInt()}" }) { v ->
        editPages { it.copy(padH = v.roundToInt()) }
    }
    SliderRow("Space above and below", pages.padV.toFloat(), 0f..64f, 15, { "${it.roundToInt()}" }) { v ->
        editPages { it.copy(padV = v.roundToInt()) }
    }
    ChoiceRow(
        "Scroll effect", PageEffect.entries, pages.effect, { it.title },
        detail = "Left out while animations are off",
    ) { v -> editPages { it.copy(effect = v) } }
    if (!list) {
        SwitchRow("Endless scrolling", pages.endless, "After the last page comes the first") { on -> editPages { it.copy(endless = on) } }
    }
    SwitchRow("Wallpaper moves with the pages", pages.wallpaperScroll, "Live wallpapers and ones wider than the screen can move") { on ->
        editPages { it.copy(wallpaperScroll = on) }
    }
    if (!list) {
        ChoiceRow("Page marks", Indicator.entries, pages.indicator, { it.title }) { v -> editPages { it.copy(indicator = v) } }
        SwitchRow("Add new apps to home", pages.addNewApps, "Apps installed from now on. Work apps are left out") { on ->
            editPages { it.copy(addNewApps = on) }
        }
    }
    SwitchRow("Lock the pages", pages.locked, "Nothing on them can be moved or removed by accident") { on ->
        editPages { it.copy(locked = on) }
    }
    ActionRow("Add widgets", icon = Glyphs.Widgets, detail = "Clock, music, notes and what your apps offer") {
        graph.widgetsAsked = true
        host.startActivity(Intent(host, HomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        host.finish()
    }
    if (!list) {
        ActionRow("Add a page of panels", icon = Glyphs.Widgets, detail = "Clock, weather, agenda, tasks, notes, screen time and battery") {
            graph.layout.update { addDashboard(it).first }
            host.finish()
        }
    }

    SectionTitle("Search bar")
    ChoiceRow("Place", SearchBarPlace.entries, look.searchBar, { it.title }) { v -> editPages { it.copy(searchBar = v) } }
    if (look.searchBar != SearchBarPlace.OFF) {
        ChoiceRow("Style", BarStyle.entries, pages.barStyle, { it.title }) { v -> editPages { it.copy(barStyle = v) } }
        SwitchRow("Weather on the bar", pages.barWeather, "Uses the place set for the daily feed") { on ->
            editPages { it.copy(barWeather = on) }
        }
        if (pages.barWeather && feed.place == null) {
            ActionRow("Set your place", icon = Glyphs.Pin, detail = "The weather shows once a place is set") {
                host.open(SettingsPage.FEED)
            }
        }
    }

    SectionTitle("Screen")
    SwitchRow("Hide the status bar", pages.hideStatusBar, "Swipe down from the top edge to see it") { on ->
        editPages { it.copy(hideStatusBar = on) }
    }
    SwitchRow("Turn with the phone", appearance.rotate, "Follows the phone's own rotation setting") { on -> edit { it.copy(rotate = on) } }
    SwitchRow("Shadow at the top", pages.shadowTop, "Makes the status bar easier to read") { on -> editPages { it.copy(shadowTop = on) } }
    SwitchRow("Shadow at the bottom", pages.shadowBottom, "Makes the dock easier to read") { on ->
        editPages { it.copy(shadowBottom = on) }
    }

    if (!list) {
        SectionTitle("Labels")
        val shown = labels.show ?: look.spec.labels
        SwitchRow("Names under icons", shown) { on -> editLabels { it.copy(show = on) } }
        if (shown) {
            SliderRow("Size", labels.scale, 0.5f..2f, 14, { "${(it * 100).roundToInt()}%" }) { v ->
                editLabels { it.copy(scale = (v * 10).roundToInt() / 10f) }
            }
            ChoiceRow("Colour", labelColours(labels.colour), labels.colour, ::labelColourName) { v -> editLabels { it.copy(colour = v) } }
            SwitchRow("Text shadow", labels.shadow) { on -> editLabels { it.copy(shadow = on) } }
            ChoiceRow("Lines", listOf(1, 2), labels.lines, { "$it" }) { v -> editLabels { it.copy(lines = v) } }
        }
    }
}

private val White = Color.White.toArgb()
private val Dark = Ink.toArgb()
private val Green = Lime.toArgb()
private const val AMBER = 0xFFFFC46B.toInt()

/** What "Dark" was before Home turned green. People still have it saved. */
private const val DARK_BLUE = 0xFF141C30.toInt()

/** The label colours on offer; null lets the wallpaper decide. A [saved] one that is no longer offered is still shown. */
internal fun labelColours(saved: Int?): List<Int?> = listOf(null, White, Dark, Green, AMBER).let { if (saved in it) it else it + saved }

internal fun labelColourName(colour: Int?) = when (colour) {
    null -> "Match wallpaper"
    White -> "White"
    Dark -> "Dark"
    Green -> "Green"
    AMBER -> "Amber"
    DARK_BLUE -> "Dark blue"
    else -> "Your own colour"
}
