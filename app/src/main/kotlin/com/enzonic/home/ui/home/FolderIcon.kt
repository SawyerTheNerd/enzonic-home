package com.enzonic.home.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.toSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.Graph
import com.enzonic.home.model.FolderItem
import com.enzonic.home.model.FolderLook
import com.enzonic.home.model.FolderPlate
import com.enzonic.home.model.IconItem
import com.enzonic.home.ui.theme.LocalLook

/** Where folder icons are on screen, so an open folder can grow out of the one that was touched. */
internal object FolderPlaces {
    class Place {
        var at: LayoutCoordinates? = null
    }

    private val places = mutableMapOf<String, MutableList<Place>>()

    fun add(id: String, place: Place) {
        places.getOrPut(id) { mutableListOf() }.add(place)
    }

    fun remove(id: String, place: Place) {
        places[id]?.let {
            it.remove(place)
            if (it.isEmpty()) places.remove(id)
        }
    }

    /** The oldest icon still on screen: the copy under a dragging finger comes later and goes again. */
    fun find(id: String): Rect? = places[id]?.firstNotNullOfOrNull { place ->
        place.at?.takeIf { it.isAttached }?.let { Rect(it.positionInRoot(), it.size.toSize()) }
    }
}

/** The folder's items without the hidden ones, which must not show anywhere. */
@Composable
internal fun rememberShown(graph: Graph, items: List<IconItem>): List<IconItem> {
    val hidden by graph.focus.hidden.collectAsStateWithLifecycle()
    val apps by graph.apps.apps.collectAsStateWithLifecycle()
    return remember(items, hidden, apps) { shownItems(items, hidden) { graph.apps.findSamePackage(it)?.key ?: it } }
}

@Composable
fun FolderIcon(graph: Graph, folder: FolderItem, size: Dp, modifier: Modifier) {
    val place = remember { FolderPlaces.Place() }
    DisposableEffect(folder.id) {
        FolderPlaces.add(folder.id, place)
        onDispose { FolderPlaces.remove(folder.id, place) }
    }
    val placed = modifier.onGloballyPositioned { place.at = it }
    val version by graph.icons.version.collectAsStateWithLifecycle()
    val own by produceState<ImageBitmap?>(null, folder.id, version) { value = graph.icons.loadOverride(folder.id) }
    val shown = rememberShown(graph, folder.items)
    val picture = own
    when {
        // Even the user's own picture would say there is a folder here.
        allHidden(folder, shown) -> Box(placed.size(size))
        picture != null -> Image(picture, null, placed.size(size).clip(iconShape()))
        folder.cover && shown.isNotEmpty() -> ItemIcon(graph, shown.first(), size, placed)
        else -> FolderPlateView(graph, shown, LocalLook.current.choice.folders, size, placed)
    }
}

/** The closed folder: its background and the first apps on it. */
@Composable
internal fun FolderPlateView(graph: Graph, items: List<IconItem>, look: FolderLook, size: Dp, modifier: Modifier = Modifier) {
    val shape = when (look.plate) {
        FolderPlate.ICON -> iconShape()
        FolderPlate.CIRCLE -> CircleShape
        FolderPlate.SQUARE -> RoundedCornerShape(percent = 18)
        FolderPlate.NONE -> null
    }
    val plate = if (shape == null) Modifier
    else Modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = look.opacity.coerceIn(0f, 1f)))
    Box(modifier.size(size).then(plate)) {
        for (slot in previewSlots(look.preview, items.size)) {
            val item = items[slot.item]
            key(item.id) {
                ItemIcon(
                    graph, item, size * slot.size,
                    Modifier.offset(size * (slot.x - slot.size / 2), size * (slot.y - slot.size / 2))
                        .graphicsLayer { rotationZ = slot.turn },
                )
            }
        }
    }
}
