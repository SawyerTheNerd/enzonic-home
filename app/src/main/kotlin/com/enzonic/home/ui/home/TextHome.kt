package com.enzonic.home.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.model.FolderItem
import com.enzonic.home.model.Item
import com.enzonic.home.model.Layout
import com.enzonic.home.model.LayoutOps
import com.enzonic.home.model.Page
import com.enzonic.home.model.PanelItem
import com.enzonic.home.model.StackItem
import com.enzonic.home.model.WidgetItem
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.home.list.withoutHidden
import com.enzonic.home.ui.theme.LocalLook
import com.enzonic.home.ui.theme.Look

/**
 * A page of the Minimal style: names in reading order, with panels and widgets at full width between them.
 * It shows the same layout as the other styles, so switching style never loses or moves anything.
 */
@Composable
fun TextPage(state: HomeState, page: Page, layout: Layout, modifier: Modifier = Modifier) {
    // Shortcuts and links of a hidden app stay in the layout, so they are left out here.
    val hidden by state.graph.focus.hidden.collectAsStateWithLifecycle()
    BoxWithConstraints(modifier.fillMaxSize()) {
        val rowHeight = maxHeight / layout.gridH
        val scroll = rememberScrollState()
        PageBackground(state)
        Column(
            Modifier.fillMaxWidth().align(Alignment.CenterStart)
                // Off while everything fits, so a swipe up still opens all apps.
                .verticalScroll(scroll, enabled = scroll.maxValue > 0).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            for (p in LayoutOps.readingOrder(page)) key(p.item.id) {
                when (p.item) {
                    is PanelItem -> PanelCell(state, p.item, Modifier.fillMaxWidth().height(rowHeight * widenedHeight(p.w, p.h, layout)))
                    is WidgetItem -> WidgetCell(state, p.item, Modifier.fillMaxWidth().height(rowHeight * p.h))
                    is StackItem -> StackCell(state, p.item, Modifier.fillMaxWidth().height(rowHeight * p.h))
                    // Only a test: the menu writes its item back, so it must get the whole folder.
                    else -> if (withoutHidden(p.item, hidden) { state.graph.apps.findSamePackage(it)?.key ?: it } != null) {
                        TextCell(state, p.item)
                    }
                }
            }
        }
    }
}

/**
 * How many grid rows a panel of [w] by [h] takes once it is as wide as the page: about the same area, in whole cells.
 * Two half-width panels then take no more of the page than they do side by side in the other styles.
 */
internal fun widenedHeight(w: Int, h: Int, layout: Layout): Int {
    val cell = layout.gridH / layout.rows
    val cells = (h * w + layout.gridW * cell - 1) / (layout.gridW * cell)
    return (cells * cell).coerceIn(minOf(h, cell), h)
}

/** On a plate behind the dock the name takes that surface's colour. */
private fun Look.dockText(onPlate: Color?, base: TextStyle) = if (onPlate == null) backdropText(base) else base.copy(color = onPlate)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TextCell(state: HomeState, item: Item, inDock: Boolean = false, onPlate: Color? = null) {
    // Its name would give away that hidden apps are in it. Its place stays.
    if (item is FolderItem && allHidden(item, rememberShown(state.graph, item.items))) {
        Box(if (inDock) Modifier else Modifier.fillMaxWidth())
        return
    }
    val look = LocalLook.current
    val bounds = remember { BoundsHolder() }
    val name = itemLabel(state.graph, item)
    Box(
        Modifier.then(bounds.modifier).then(if (inDock) Modifier else Modifier.fillMaxWidth()).heightIn(min = 48.dp)
            .combinedClickable(
                interactionSource = null,
                indication = null,
                onLongClickLabel = "Options",
                // Order is changed from the menu here; there is no grid to drag across.
                onLongClick = { state.menu = ItemMenu(item, bounds.rect, placed = true) },
                onClick = { state.tap(item, bounds.rect) },
            )
            .itemSwipe(state, item) { bounds.rect }
            .semantics {
                swipeAccessibilityAction(state, item)?.let { customActions = listOf(it) }
                // The chevron is only drawn, and the dock has none.
                if (item is FolderItem) stateDescription = "Folder"
            }
            .padding(horizontal = if (inDock) 4.dp else 8.dp),
        contentAlignment = if (inDock) Alignment.Center else Alignment.CenterStart,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                name,
                style = look.dockText(
                    onPlate,
                    if (inDock) MaterialTheme.typography.labelLarge
                    else MaterialTheme.typography.headlineSmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium),
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = if (inDock) TextAlign.Center else TextAlign.Start,
                modifier = if (inDock) Modifier else Modifier.weight(1f, fill = false),
            )
            if (item is FolderItem && !inDock) Icon(Glyphs.Chevron, null, Modifier.size(20.dp), tint = look.onBackdrop)
        }
    }
}
