package com.enzonic.home.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.Graph
import com.enzonic.home.apps.AppInfo
import com.enzonic.home.apps.IconStore
import com.enzonic.home.model.ActionItem
import com.enzonic.home.model.AppItem
import com.enzonic.home.model.FolderItem
import com.enzonic.home.model.GestureAction
import com.enzonic.home.model.IconItem
import com.enzonic.home.model.IconShape
import com.enzonic.home.model.Item
import com.enzonic.home.model.LinkItem
import com.enzonic.home.model.PanelItem
import com.enzonic.home.model.ShortcutItem
import com.enzonic.home.model.StackItem
import com.enzonic.home.model.WidgetItem
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.glyph
import com.enzonic.home.ui.icons.rememberOwnIcon
import com.enzonic.home.ui.theme.LocalLook
import com.enzonic.home.ui.theme.Look

/** Where a composable is on screen, readable at the moment of a tap. */
class BoundsHolder {
    private var coordinates: LayoutCoordinates? = null
    val rect: Rect
        get() = coordinates?.takeIf { it.isAttached }?.let { Rect(it.positionInRoot(), it.size.toSize()) } ?: Rect.Zero
    val modifier = Modifier.onGloballyPositioned { coordinates = it }
}

@Composable
fun rememberIcon(graph: Graph, app: AppInfo?): ImageBitmap? {
    val look = LocalLook.current.icons
    val version by graph.icons.version.collectAsStateWithLifecycle()
    return produceState(app?.let { graph.icons.cached(it.key, look) }, app, look, version) {
        value = app?.let { graph.icons.cached(it.key, look) ?: graph.icons.load(it, look) }
    }.value
}

@Composable
private fun rememberIcon(graph: Graph, item: ShortcutItem): ImageBitmap? {
    val look = LocalLook.current.icons
    val version by graph.icons.version.collectAsStateWithLifecycle()
    return produceState(graph.icons.cached(item, look), item, look, version) {
        value = graph.icons.cached(item, look) ?: graph.icons.load(item, look)
    }.value
}

fun IconShape.toShape(): Shape = GenericShape { size, _ ->
    addPath(IconStore.shapePath(this@toShape, minOf(size.width, size.height)).asComposePath())
}

@Composable
fun iconShape(): Shape {
    val shape = LocalLook.current.icons.shape
    return remember(shape) { shape.toShape() }
}

/** The installed app behind an item, following renamed activities; null while loading or when not installed. */
@Composable
fun rememberApp(graph: Graph, item: IconItem): AppInfo? {
    val apps by graph.apps.apps.collectAsStateWithLifecycle()
    return remember(apps, item) {
        when (item) {
            is AppItem -> graph.apps.findSamePackage(item.app)
            is ShortcutItem -> apps?.firstOrNull { it.key.pkg == item.pkg && it.key.user == item.user }
            is LinkItem -> apps?.firstOrNull { it.key.pkg == item.pkg && it.key.user == item.user }
            is ActionItem -> item.action.app?.let(graph.apps::findSamePackage)
        }
    }
}

@Composable
fun itemLabel(graph: Graph, item: Item): String = when (item) {
    is AppItem -> item.label ?: rememberApp(graph, item)?.label ?: graph.apps.lastLabel(item.app)
        ?: item.app.pkg.substringAfterLast('.')
    is ShortcutItem -> item.label
    // A pop-up is named after its first app, which must not be read while that app is hidden.
    is FolderItem -> item.name.takeUnless {
        item.cover && item.items.isNotEmpty() && rememberShown(graph, item.items).firstOrNull()?.id != item.items.first().id
    } ?: "Folder"
    is WidgetItem -> item.label
    is PanelItem -> item.kind.title
    is ActionItem -> item.label ?: item.action.title
    is LinkItem -> item.label
    is StackItem -> "Widgets"
}

/** Text drawn straight on the wallpaper, with a shadow when it is white. */
fun Look.backdropText(style: TextStyle): TextStyle = style.copy(
    color = onBackdrop,
    shadow = if (onBackdrop.luminance() > 0.5f && backdrop != com.enzonic.home.model.Backdrop.SOLID) {
        Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 1f), 6f)
    } else null,
)

/** Names under icons on Home, with the user's size, colour and shadow. On a [plate] they take that surface's colour. */
fun Look.iconLabelStyle(base: TextStyle, plate: Color? = null): TextStyle {
    val chosen = choice.labels
    val colour = chosen.colour?.let { Color(it) } ?: plate ?: onBackdrop
    val shade = chosen.shadow && plate == null && colour.luminance() > 0.5f && backdrop != com.enzonic.home.model.Backdrop.SOLID
    return base.copy(
        color = colour,
        shadow = if (shade) Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 1f), 6f) else null,
        fontSize = base.fontSize * chosen.scale,
        lineHeight = base.lineHeight * chosen.scale,
    )
}

/** Just the picture of an app, shortcut or folder. */
@Composable
fun ItemIcon(graph: Graph, item: Item, size: Dp, modifier: Modifier = Modifier) {
    // Apps and shortcuts get theirs from the icon store.
    if (item is FolderItem || item is LinkItem || item is ActionItem) {
        val own = rememberOwnIcon(graph, item.id)
        // An all-hidden folder draws nothing, its own picture included.
        if (own != null && !(item is FolderItem && allHidden(item, rememberShown(graph, item.items)))) {
            Image(own, null, modifier.size(size))
            return
        }
    }
    when (item) {
        is FolderItem -> FolderIcon(graph, item, size, modifier)
        is ActionItem -> when (val shown = item.pictured()) {
            null -> ActionIcon(item.action.kind, size, modifier)
            else -> ItemIcon(graph, shown, size, modifier)
        }
        is IconItem -> {
            val app = rememberApp(graph, item)
            val icon = when (item) {
                is AppItem -> rememberIcon(graph, app)
                is ShortcutItem -> rememberIcon(graph, item)
                is LinkItem, is ActionItem -> rememberIcon(graph, app)
            }
            Box(modifier.size(size), contentAlignment = Alignment.Center) {
                if (icon != null) {
                    Image(icon, null, Modifier.fillMaxSize().alpha(if (app?.isPaused == true) 0.45f else 1f))
                } else {
                    Box(
                        Modifier.fillMaxSize().clip(iconShape()).background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        val loaded by graph.apps.apps.collectAsStateWithLifecycle()
                        if (app == null && loaded != null) {
                            Icon(Glyphs.Download, null, Modifier.size(size / 2.4f), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (item is ShortcutItem && app != null) {
                    rememberIcon(graph, app)?.let {
                        Image(it, null, Modifier.align(Alignment.BottomEnd).offset(3.dp, 3.dp).size(size * 0.36f))
                    }
                }
            }
        }
        else -> Box(modifier.size(size))
    }
}

/** The app or shortcut an action opens, whose picture it borrows. */
private fun ActionItem.pictured(): IconItem? {
    val app = action.app ?: return null
    return if (action.shortcut == null) AppItem(id, app) else ShortcutItem(id, app.pkg, action.shortcut, app.user, action.title)
}

@Composable
private fun ActionIcon(kind: GestureAction, size: Dp, modifier: Modifier) {
    Box(modifier.size(size).clip(iconShape()).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
        Icon(kind.glyph, null, Modifier.size(size * 0.46f), tint = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

/**
 * An app, shortcut or folder with its label and badge. A long press opens its menu and arms dragging.
 *
 * [placed] is false in the all-apps list, where the item only becomes real once it is dropped on a page.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun IconCell(
    state: HomeState,
    item: Item,
    modifier: Modifier = Modifier,
    placed: Boolean = true,
    label: Boolean = LocalLook.current.labels,
    labelStyle: TextStyle = LocalLook.current.backdropText(MaterialTheme.typography.labelMedium),
    size: Dp = LocalLook.current.iconSize,
    onTap: (Rect) -> Unit = { state.tap(item, it) },
    lines: Int = 1,
) {
    val graph = state.graph
    // No name, badge, tap or long press: a touch here goes to the page behind.
    if (item is FolderItem && allHidden(item, rememberShown(graph, item.items))) {
        Box(modifier)
        return
    }
    val bounds = remember { BoundsHolder() }
    val iconBounds = remember { BoundsHolder() }
    val name = itemLabel(graph, item)
    val count = unread(graph, item)
    val merging = state.drag.mergeTarget == item.id
    Column(
        modifier.then(bounds.modifier)
            .combinedClickable(
                interactionSource = null,
                indication = null,
                onLongClickLabel = "Options",
                onLongClick = { state.drag.arm(item, bounds.rect, placed) },
                onClick = { onTap(iconBounds.rect) },
            )
            .then(if (placed) Modifier.itemSwipe(state, item) { iconBounds.rect } else Modifier)
            .semantics {
                contentDescription = when (count) {
                    0 -> name
                    1 -> "$name, 1 notification"
                    else -> "$name, $count notifications"
                }
                if (placed) {
                    customActions = listOfNotNull(swipeAccessibilityAction(state, item)) + state.moveActions(item.id, resizable = false)
                }
            }
            .padding(horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.then(iconBounds.modifier).scale(if (merging) 1.18f else 1f)) {
            ItemIcon(graph, item, size)
            ItemBadge(graph, item, count, size)
        }
        if (label) {
            Spacer(Modifier.height(5.dp))
            Text(
                name,
                Modifier.fillMaxWidth(),
                style = labelStyle,
                textAlign = TextAlign.Center,
                maxLines = lines,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
