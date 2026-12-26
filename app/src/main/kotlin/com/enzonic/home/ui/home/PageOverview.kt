package com.enzonic.home.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.toOffset
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.apps.ScreenControl
import com.enzonic.home.model.Layout
import com.enzonic.home.model.LayoutOps
import com.enzonic.home.model.Page
import com.enzonic.home.model.WidgetItem
import com.enzonic.home.model.children
import com.enzonic.home.model.isIcon
import com.enzonic.home.ui.FullPage
import com.enzonic.home.ui.GlyphButton
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.PageHeader
import com.enzonic.home.ui.openAppDetails

/** The page being carried and how far the finger has taken it. */
private class Carry {
    var id by mutableStateOf<String?>(null)
    var moved by mutableStateOf(Offset.Zero)

    fun drop() {
        id = null
        moved = Offset.Zero
    }
}

/** Every home page at once: go to one, reorder them, pick the main one, add or remove one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PageOverview(state: HomeState) {
    val layout by state.graph.layout.state.collectAsStateWithLifecycle()
    val appearance by state.graph.appearance.state.collectAsStateWithLifecycle()
    val locked = appearance.pages.locked
    val grid = rememberLazyGridState()
    val carry = remember { Carry() }
    ScrollAtEdges(grid, carry)
    FullPage {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))) {
            PageHeader("Home pages", { state.overlay = null }) {
                if (!locked) GlyphButton(Glyphs.Plus, "Add a page", { state.edit { it.copy(pages = it.pages + Page()) } })
            }
            LazyVerticalGrid(
                GridCells.Adaptive(130.dp),
                Modifier.weight(1f),
                state = grid,
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                itemsIndexed(layout.pages, key = { _, p -> p.id }) { i, page ->
                    val held = carry.id == page.id
                    Column(
                        (if (held) Modifier.zIndex(1f) else Modifier.animateItem()).graphicsLayer {
                            if (carry.id == page.id) {
                                translationX = carry.moved.x
                                translationY = carry.moved.y
                                alpha = 0.85f
                            }
                        },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        PagePreview(state, layout, page, i, locked, grid, carry)
                        FlowRow(horizontalArrangement = Arrangement.Center) {
                            if (!locked) {
                                GlyphButton(Glyphs.Back, "Move page ${i + 1} earlier", { move(state, page.id, -1) }, enabled = i > 0)
                                GlyphButton(
                                    Glyphs.Forward, "Move page ${i + 1} later", { move(state, page.id, 1) },
                                    enabled = i < layout.pages.lastIndex,
                                )
                            }
                            GlyphButton(
                                if (i == layout.mainPage) Glyphs.Check else Glyphs.Home,
                                if (i == layout.mainPage) "Page ${i + 1} is the main page" else "Make page ${i + 1} the main page",
                                { state.edit { it.copy(main = page.id) } },
                            )
                            if (!locked) {
                                GlyphButton(
                                    Glyphs.Trash, "Remove page ${i + 1}", { state.removePage(page) },
                                    enabled = layout.pages.size > 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun move(state: HomeState, id: String, by: Int) = state.edit { now ->
    // By id, and with the main page named, so reordering never changes which page Home opens.
    val named = now.copy(main = now.main ?: now.pages.getOrNull(now.mainPage)?.id)
    val from = named.pages.indexOfFirst { it.id == id }
    LayoutOps.movePage(named, from, from + by)
}

/** Keeps the grid moving while a carried page is held near its top or bottom. */
@Composable
private fun ScrollAtEdges(grid: LazyGridState, carry: Carry) {
    LaunchedEffect(carry.id) {
        val id = carry.id ?: return@LaunchedEffect
        while (carry.id == id) {
            withFrameNanos { }
            val info = grid.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.key == id } ?: continue
            val middle = item.offset.y + item.size.height / 2 + carry.moved.y
            val edge = item.size.height / 4
            val by = when {
                middle < info.viewportStartOffset + edge -> -18f
                middle > info.viewportEndOffset - edge -> 18f
                else -> 0f
            }
            // The card follows the finger, not the list.
            if (by != 0f) carry.moved += Offset(0f, grid.scrollBy(by))
        }
    }
}

/** The position of the page under the middle of the carried one, or null over a gap. */
private fun dropPlace(grid: LazyGridState, carry: Carry): Int? {
    val items = grid.layoutInfo.visibleItemsInfo
    val held = items.firstOrNull { it.key == carry.id } ?: return null
    val middle = held.offset.toOffset() + Offset(held.size.width / 2f, held.size.height / 2f) + carry.moved
    return items.firstOrNull { Rect(it.offset.toOffset(), it.size.toSize()).contains(middle) }?.index
}

@Composable
private fun PagePreview(state: HomeState, layout: Layout, page: Page, index: Int, locked: Boolean, grid: LazyGridState, carry: Carry) {
    val shape = RoundedCornerShape(20.dp)
    val main = index == layout.mainPage
    val position by rememberUpdatedState(index)
    Surface(
        onClick = {
            // Letting go after a drag is not a tap.
            if (carry.id == null) {
                state.overlay = null
                state.goTo(index)
            }
        },
        modifier = Modifier.fillMaxWidth().aspectRatio(0.62f)
            .semantics {
                contentDescription = "Page ${index + 1}, " + (if (page.items.size == 1) "1 item" else "${page.items.size} items") +
                    if (main) ", main page" else ""
                if (!locked) {
                    customActions = listOfNotNull(
                        CustomAccessibilityAction("Move earlier") {
                            move(state, page.id, -1)
                            true
                        }.takeIf { index > 0 },
                        CustomAccessibilityAction("Move later") {
                            move(state, page.id, 1)
                            true
                        }.takeIf { index < layout.pages.lastIndex },
                        CustomAccessibilityAction("Remove page") {
                            state.removePage(page)
                            true
                        }.takeIf { layout.pages.size > 1 },
                    )
                }
            }
            .then(
                if (locked) Modifier else Modifier.pointerInput(page.id) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { carry.id = page.id },
                        onDragEnd = {
                            val to = dropPlace(grid, carry)
                            if (to != null && to != position) move(state, page.id, to - position)
                            carry.drop()
                        },
                        onDragCancel = { carry.drop() },
                    ) { change, delta ->
                        change.consume()
                        carry.moved += delta
                    }
                },
            )
            .then(if (main) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape) else Modifier),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(10.dp)) {
            val w = maxWidth / layout.gridW
            val h = maxHeight / layout.gridH
            for (p in page.items) {
                Box(Modifier.offset(w * p.x, h * p.y).size(w * p.w, h * p.h), contentAlignment = Alignment.Center) {
                    if (p.item.isIcon) ItemIcon(state.graph, p.item, min(w * p.w, h * p.h) * 0.8f)
                    else Box(
                        Modifier.fillMaxSize().padding(2.dp).clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        // A picture of the page: its names don't grow with the font size, or they get cut off.
                        val small = with(LocalDensity.current) { 11.dp.toSp() }
                        Text(
                            itemLabel(state.graph, p.item), style = MaterialTheme.typography.labelSmall.copy(fontSize = small),
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/** The widgets on [this] page that Android still has to be told about when the page goes. */
val Page.widgets: List<WidgetItem>
    get() = items.flatMap { listOf(it.item) + it.item.children }.filterIsInstance<WidgetItem>()

/** Says what the service is for before the user meets Android's own, broader warning. */
@Composable
fun ScreenControlDialog(state: HomeState) {
    AlertDialog(
        onDismissRequest = { state.overlay = null },
        title = { Text("Let Home control the screen?") },
        text = {
            Text(
                "Android only lets an accessibility service lock the screen or open recent apps. Home uses it for those two things. " +
                    "It can't read your screen and collects nothing.\n\n" +
                    "Turn on “Enzonic Home screen control” on the next page. If Android says the setting is restricted, open Home's app info, " +
                    "tap the menu at the top right and choose “Allow restricted settings”.",
            )
        },
        confirmButton = {
            TextButton({
                state.overlay = null
                if (!state.phone.start(ScreenControl.settings(state.activity))) {
                    state.show(Snack("This phone has no accessibility settings"))
                }
            }) { Text("Open settings") }
        },
        dismissButton = {
            Row {
                TextButton({ state.overlay = null; state.activity.openAppDetails() }) { Text("App info") }
                TextButton({ state.overlay = null }) { Text("Not now") }
            }
        },
    )
}
