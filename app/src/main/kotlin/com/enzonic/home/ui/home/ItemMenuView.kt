package com.enzonic.home.ui.home

import android.content.Intent
import android.content.pm.ShortcutInfo
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout as MeasuredLayout
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.enzonic.home.apps.AppInfo
import com.enzonic.home.apps.PackageKey
import com.enzonic.home.focus.covers
import com.enzonic.home.model.ActionItem
import com.enzonic.home.model.AppItem
import com.enzonic.home.model.AppKey
import com.enzonic.home.model.DockShow
import com.enzonic.home.model.Drop
import com.enzonic.home.model.FolderItem
import com.enzonic.home.model.Item
import com.enzonic.home.model.Layout
import com.enzonic.home.model.LayoutOps
import com.enzonic.home.model.LinkItem
import com.enzonic.home.model.MenuStyle
import com.enzonic.home.model.PanelItem
import com.enzonic.home.model.ShortcutItem
import com.enzonic.home.model.StackItem
import com.enzonic.home.model.StyleId
import com.enzonic.home.model.WideItem
import com.enzonic.home.model.WidgetItem
import com.enzonic.home.model.isIcon
import com.enzonic.home.ui.ActionRow
import com.enzonic.home.ui.GlyphButton
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.Scrim
import com.enzonic.home.ui.theme.LocalLook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * What you can do with the item you are holding, grown from it without covering it. Drawn in Home's own window so a drag
 * can carry on.
 */
@Composable
fun ItemMenuView(state: HomeState, menu: ItemMenu) {
    Scrim({ state.menu = null }, color = Color.Black.copy(alpha = 0.28f))
    val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val speed = state.graph.appearance.value.motion.speed
    val grown = remember(menu) { Animatable(if (speed == 0f) 1f else 0f) }
    LaunchedEffect(menu) { grown.animateTo(1f, tween((160 * speed).roundToInt())) }
    val name = itemLabel(state.graph, menu.item)
    MeasuredLayout(
        content = {
            Surface(
                Modifier.semantics { paneTitle = "Options for $name" }.pointerInput(Unit) { detectTapGestures { } },
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 6.dp)) { MenuItems(state, menu) }
            }
        },
        modifier = Modifier.fillMaxSize(),
    ) { measurables, constraints ->
        val margin = 12.dp.roundToPx()
        val gap = 8.dp.roundToPx()
        val safe = androidx.compose.ui.geometry.Rect(
            (insets.getLeft(this, layoutDirection) + margin).toFloat(),
            (insets.getTop(this) + margin).toFloat(),
            (constraints.maxWidth - insets.getRight(this, layoutDirection) - margin).toFloat(),
            (constraints.maxHeight - insets.getBottom(this) - margin).toFloat(),
        )
        // A little wider for large text, so that words don't break.
        val wide = (276.dp.toPx() * fontScale.coerceIn(1f, 1.3f)).roundToInt()
        val room = menuRoom(menu.anchor, safe, wide, gap, 200.dp.roundToPx(), 360.dp.roundToPx())
        val card = measurables.first().measure(
            Constraints(minWidth = room.width, maxWidth = room.width, maxHeight = min(room.maxHeight, 560.dp.roundToPx())),
        )
        val at = menuOffset(room, menu.anchor, safe, card.width, card.height, gap)
        layout(constraints.maxWidth, constraints.maxHeight) {
            card.placeWithLayer(at.x, at.y) {
                val scale = 0.85f + 0.15f * grown.value
                scaleX = scale
                scaleY = scale
                alpha = grown.value
                // Grows from the side that faces the item.
                val towards = (menu.anchor.center.x - at.x) / card.width.coerceAtLeast(1)
                transformOrigin = TransformOrigin(
                    when (room.side) {
                        MenuSide.LEFT -> 1f
                        MenuSide.RIGHT -> 0f
                        else -> towards.coerceIn(0f, 1f)
                    },
                    when (room.side) {
                        MenuSide.ABOVE -> 1f
                        MenuSide.BELOW -> 0f
                        else -> 0.5f
                    },
                )
            }
        }
    }
}

/** One choice. The menu closes first, then the choice is carried out. */
@Composable
private fun MenuRow(state: HomeState, title: String, icon: ImageVector, detail: String? = null, act: () -> Unit) =
    ActionRow(title, icon = icon, detail = detail, horizontal = 16.dp) {
        state.menu = null
        act()
    }

@Composable
private fun MenuItems(state: HomeState, menu: ItemMenu) {
    val item = menu.item
    val graph = state.graph
    val cover = (item as? FolderItem)?.takeIf { it.cover }?.items?.firstOrNull() as? AppItem
    val app = ((item as? AppItem) ?: cover)?.let { graph.apps.findSamePackage(it.app) }

    if (app != null) {
        AppNotices(state, app.key)
        AppShortcuts(state, app.key)
    }
    AddRows(state, menu)
    EditRows(state, menu)
    when (item) {
        is WidgetItem, is PanelItem, is StackItem -> WideRows(state, menu)
        is FolderItem -> if (menu.placed) FolderRows(state, item)
        else -> Unit
    }
    if (app != null) AppRows(state, app, own = item is AppItem)
    if (menu.placed) PlacedRows(state, item)
}

/** Ways to put an app from all apps on the home screen. */
@Composable
private fun AddRows(state: HomeState, menu: ItemMenu) {
    val item = menu.item as? AppItem ?: return
    if (menu.placed) return
    val graph = state.graph
    // The home screen would give away what is in the private space, here and in a synced layout.
    if (graph.apps.inPrivateSpace(item.app.user)) return
    val list = LocalLook.current.spec.id == StyleId.LIST
    MenuRow(state, if (list) "Add to favourites" else "Add to home", Glyphs.Plus) { state.addApp(item.app) }
    if (!list && graph.appearance.value.dock.show != DockShow.NEVER) {
        MenuRow(state, "Add to dock", Glyphs.Dock) { toDock(state, AppItem(app = item.app), "Added to the dock") }
    }
}

private fun toDock(state: HomeState, item: Item, done: String? = null) {
    val layout = state.graph.layout.value
    // A widget keeps the height it had on its page.
    val h = layout.pages.firstNotNullOfOrNull { p -> p.items.firstOrNull { it.item.id == item.id } }?.h ?: layout.unit
    if (LayoutOps.drop(layout, item, Drop.Dock(layout.dock.size), h = h) == null) {
        state.show(Snack("The dock is full"))
        return
    }
    state.edit { LayoutOps.drop(it, item, Drop.Dock(it.dock.size), h = h) ?: it }
    if (done != null) state.show(Snack(done))
}

/** Name, picture and what a swipe does. */
@Composable
private fun EditRows(state: HomeState, menu: ItemMenu) {
    val item = menu.item
    if (!item.isIcon) return
    val name = itemLabel(state.graph, item)
    MenuRow(state, "Edit name and icon", Glyphs.Edit) {
        state.dialog = HomeDialog.Icon((item as? AppItem)?.app, item.id.takeIf { menu.placed }, name)
    }
    // A cover folder's swipe already opens the folder.
    if (menu.placed && (item is AppItem || (item is FolderItem && !item.cover))) {
        MenuRow(state, "Swipe action", Glyphs.Gesture, item.swipeAction?.title ?: "Nothing yet") { state.dialog = HomeDialog.Swipe(item) }
    }
}

@Composable
private fun FolderRows(state: HomeState, item: FolderItem) {
    if (item.items.isEmpty()) return
    if (item.cover) {
        MenuRow(state, "Open folder", Glyphs.Apps) { state.overlay = Overlay.Folder(item.id) }
        // With one app and nothing else, a folder that opens on tap is just the app again.
        if (item.items.size == 1 && item.wide.isEmpty()) {
            MenuRow(state, "Remove the pop-up", Glyphs.Close) { setCover(state, item.id, false) }
        } else {
            MenuRow(state, "Tap opens the folder", Glyphs.Apps, "Instead of the first app") { setCover(state, item.id, false) }
        }
    } else {
        val way = if (LocalLook.current.spec.id == StyleId.LIST) "sideways" else "up"
        MenuRow(state, "Tap opens the first app", Glyphs.Forward, "Swipe $way then opens the folder") { setCover(state, item.id, true) }
    }
}

private fun setCover(state: HomeState, id: String, on: Boolean) =
    state.edit { l -> LayoutOps.replace(l, id) { if (it is FolderItem) it.copy(cover = on, swipe = if (on) null else it.swipe) else it } }

/** Widgets, panels and stacks. */
@Composable
private fun WideRows(state: HomeState, menu: ItemMenu) {
    val item = menu.item
    val graph = state.graph
    val locked = graph.appearance.value.pages.locked
    // Only something on a page has cells to grow into.
    val onPage = graph.layout.value.pages.any { p -> p.items.any { it.item.id == item.id } }
    val inDock = graph.layout.value.dockWidget?.id == item.id
    if (onPage && !locked) MenuRow(state, "Resize", Glyphs.Resize) { state.resizing = item.id }
    if (item is WidgetItem) {
        val info = item.widgetId?.let(graph.widgets::info)
        if (info?.configure != null) MenuRow(state, "Widget settings", Glyphs.Settings) {
            // The setup screen is the widget's app too, and may list what's in it.
            val key = AppKey(info.provider.packageName, "", graph.apps.serial(info.profile))
            state.gated(graph.apps.findSamePackage(key)?.key ?: key) {
                graph.widgets.configure(state.activity, item.widgetId, WidgetPlacer.CONFIGURE_REQUEST)
            }
        }
    }
    if (inDock && !locked) {
        val rows = graph.layout.value.dockWidgetRows
        if (rows < Layout.DOCK_WIDGET_ROWS.last) MenuRow(state, "Make taller", Glyphs.Resize) { state.stretchDockWidget(1) }
        if (rows > Layout.DOCK_WIDGET_ROWS.first) MenuRow(state, "Make shorter", Glyphs.Resize) { state.stretchDockWidget(-1) }
    }
    if (!menu.placed || locked || !(onPage || inDock)) return
    if (item is StackItem) {
        MenuRow(state, "Edit stack", Glyphs.Edit) { state.widgets.editingStack = item.id }
    } else {
        MenuRow(state, "Stack a widget here", Glyphs.Plus, "Swipe up and down between them") {
            state.widgets.onto = item.id
            state.overlay = Overlay.WidgetPicker
        }
    }
    if (!graph.listHome && stackCandidates(graph.layout.value, item.id).isNotEmpty()) {
        MenuRow(state, "Stack one from your pages", Glyphs.Widgets) { state.dialog = HomeDialog.Stack(item.id) }
    }
}

/** The widgets and panels on the pages that could be stacked onto [id]. */
internal fun stackCandidates(layout: Layout, id: String): List<Item> =
    layout.pages.flatMap { p -> p.items.map { it.item } }.filter { it is WideItem && it.id != id }

/** Android's own pages about an app. [own] is false for the app in front of a folder, which is only shown, not managed. */
@Composable
private fun AppRows(state: HomeState, app: AppInfo, own: Boolean) {
    val graph = state.graph
    MenuRow(state, "App info", Glyphs.Info) { graph.apps.openDetails(app.key) }
    if (!own) return
    // The system page takes only a package name, so it can't reach a work app.
    if (Build.VERSION.SDK_INT >= 33 && !app.isWork) {
        MenuRow(state, "App language", Glyphs.Globe) {
            val intent = Intent(Settings.ACTION_APP_LOCALE_SETTINGS, Uri.fromParts("package", app.key.pkg, null))
            if (!state.phone.start(intent)) state.show(Snack("This app has no language choice"))
        }
    }
    val config by graph.focus.config.state.collectAsState()
    val locked = config.locked.covers(app.key)
    MenuRow(state, if (locked) "Unlock" else "Lock", if (locked) Glyphs.Unlock else Glyphs.Lock, if (locked) null else "Ask for your fingerprint or PIN") {
        state.toggleLock(app.key)
    }
    MenuRow(state, "Hide", Glyphs.Hide, "Bring it back in Focus and privacy") {
        graph.focus.setHidden(app.key, true)
        state.show(Snack("${app.label} is hidden", "Undo") { graph.focus.setHidden(app.key, false) })
    }
    if (!app.isSystem) MenuRow(state, "Uninstall", Glyphs.Trash) { graph.apps.uninstall(app.key) }
}

/** Where the item is on the home screen: moving it and taking it off. */
@Composable
private fun PlacedRows(state: HomeState, item: Item) {
    val graph = state.graph
    val look = LocalLook.current
    val list = look.spec.id == StyleId.LIST
    val layout = graph.layout.value
    val locked = graph.appearance.value.pages.locked
    val onPage = layout.pages.any { p -> p.items.any { it.item.id == item.id } }
    val inDock = layout.dock.any { it.id == item.id }
    val nudgeable = item.isIcon && (onPage || (list && inDock))

    if (locked) {
        Text(
            "The layout is locked. Unlock it from the menu of the home screen.",
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    if ((look.spec.textOnly || list) && nudgeable) {
        MenuRow(state, "Move up", Glyphs.Up) { if (!state.refuseWhenLocked()) state.edit { LayoutOps.nudge(it, item.id, -1, across = list) } }
        MenuRow(state, "Move down", Glyphs.Down) { if (!state.refuseWhenLocked()) state.edit { LayoutOps.nudge(it, item.id, 1, across = list) } }
    }
    if (!list && item.isIcon && onPage && graph.appearance.value.dock.show != DockShow.NEVER) {
        MenuRow(state, "Move to dock", Glyphs.Dock) { toDock(state, item) }
    }
    // Held sideways, the dock has no room to show a widget. A stack can't join one that is there.
    val room = !state.drag.dockVertical && (layout.dockWidget == null || item is WideItem)
    if (!list && !item.isIcon && onPage && room && graph.appearance.value.dock.show != DockShow.NEVER) {
        val detail = if (layout.dockWidget == null) "It stays while pages turn" else "Stacks with the widget there"
        MenuRow(state, "Move to dock", Glyphs.Dock, detail) { toDock(state, item) }
    }
    if (!list && layout.dockWidget?.id == item.id) MenuRow(state, "Move to a page", Glyphs.Pages) { state.dockWidgetToPage() }
    if (!list && inDock) {
        MenuRow(state, "Move to a page", Glyphs.Pages) {
            state.edit { LayoutOps.add(LayoutOps.remove(it, item.id), item, fromPage = state.page) }
        }
    }
    // A folder holding just this app: tap opens the app, swipe up shows what else you put in.
    if (item is AppItem && (onPage || inDock)) {
        val name = itemLabel(graph, item)
        val behind = if (list) "Apps and widgets behind a sideways swipe" else "Apps and widgets behind a swipe up"
        MenuRow(state, "Add a pop-up", Glyphs.Plus, behind) {
            val folder = FolderItem(name = name, items = listOf(item), cover = true)
            state.edit { l -> LayoutOps.replace(l, item.id) { folder } }
            state.overlay = Overlay.Folder(folder.id)
        }
    }
    MenuRow(state, "Remove from home", Glyphs.Close) { state.remove(item) }
}

/** The app's newest notifications. A locked app's never show what they say. */
@Composable
private fun AppNotices(state: HomeState, key: AppKey) {
    val all by state.graph.notifications.notices.collectAsState()
    val pkg = PackageKey(key.pkg, key.user)
    val notices = remember(all, pkg) { all.filter { it.pkg == pkg && !it.isGroupSummary }.take(3) }
    if (notices.isEmpty()) return
    for (notice in notices) {
        val title = if (notice.masked) "New notification" else notice.title.ifBlank { notice.appName }
        val text = notice.text.takeIf { !notice.masked && it.isNotBlank() }?.take(120)
        ActionRow(title.take(80), icon = Glyphs.Bell, detail = text, horizontal = 16.dp) {
            state.menu = null
            state.openNotice(notice)
        }
    }
    HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun AppShortcuts(state: HomeState, key: AppKey) {
    val graph = state.graph
    val published by produceState(emptyList<ShortcutInfo>(), key) {
        value = withContext(Dispatchers.IO) { graph.apps.shortcuts(key).filter { it.shortLabel != null || it.longLabel != null } }
    }
    val config by graph.focus.config.state.collectAsState()
    val shortcuts = published.filter { mayName(it.isDeclaredInManifest, config.locked, key.pkg, key.user) }.take(5)
    if (shortcuts.isEmpty()) return
    fun open(s: ShortcutInfo) {
        state.menu = null
        state.openShortcut(s.`package`, s.id, key.user)
    }
    // Shortcuts of the private space only open from here.
    val canAdd = remember(key) { !graph.apps.inPrivateSpace(key.user) }
    fun add(s: ShortcutInfo, label: String) {
        state.menu = null
        state.edit { LayoutOps.add(it, ShortcutItem(pkg = s.`package`, shortcutId = s.id, user = key.user, label = label), fromPage = state.page) }
        state.show(Snack("Added to home"))
    }
    if (graph.appearance.value.menu == MenuStyle.ICONS) {
        ShortcutTiles(state, shortcuts, ::open, if (canAdd) ::add else null)
    } else {
        for (s in shortcuts) {
            val label = (s.shortLabel ?: s.longLabel).toString()
            ActionRow(label, horizontal = 16.dp, trailing = { if (canAdd) GlyphButton(Glyphs.Plus, "Add $label to home", { add(s, label) }) }) { open(s) }
        }
    }
    HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun ShortcutTiles(state: HomeState, shortcuts: List<ShortcutInfo>, open: (ShortcutInfo) -> Unit, add: ((ShortcutInfo, String) -> Unit)?) {
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        for (s in shortcuts) {
            val label = (s.shortLabel ?: s.longLabel).toString()
            Column(
                Modifier.width(84.dp).heightIn(min = 72.dp)
                    .combinedClickable(
                        onLongClickLabel = "Add to home".takeIf { add != null },
                        onLongClick = add?.let { { it(s, label) } },
                        onClick = { open(s) },
                    )
                    .semantics {
                        if (add != null) customActions = listOf(CustomAccessibilityAction("Add to home") { add(s, label); true })
                    }
                    .padding(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ShortcutPicture(state, s, Modifier.size(40.dp))
                Spacer(Modifier.size(4.dp))
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
    if (add != null) Text(
        "Hold one to add it to home",
        Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
fun ShortcutPicture(state: HomeState, info: ShortcutInfo, modifier: Modifier = Modifier) {
    val picture by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, info.id, info.`package`) {
        value = withContext(Dispatchers.IO) {
            state.graph.apps.shortcutIcon(info, state.activity.resources.displayMetrics.densityDpi)?.toBitmap(96, 96)?.asImageBitmap()
        }
    }
    picture?.let { Image(it, null, modifier.size(24.dp)) } ?: Spacer(modifier.size(24.dp))
}

/** Also shows the other pickers opened from menus, which outlive the menu that asked for them. */
@Composable
fun RenameDialog(state: HomeState) {
    HomeDialogs(state)
    val item = state.renaming ?: return
    val app = (item as? AppItem)?.let { state.graph.apps.findSamePackage(it.app) }
    // The name it goes by without one of its own, also while the app is disabled.
    val own = app?.label ?: (item as? AppItem)?.let { state.graph.apps.lastLabel(it.app) }
    var name by remember(item.id) {
        mutableStateOf(
            when (item) {
                is AppItem -> item.label ?: own.orEmpty()
                is ShortcutItem -> item.label
                is FolderItem -> item.name
                is ActionItem -> item.label ?: item.action.title
                is LinkItem -> item.label
                else -> ""
            },
        )
    }
    fun save(to: String) {
        state.edit { l ->
            LayoutOps.replace(l, item.id) {
                when (it) {
                    is AppItem -> it.copy(label = to.trim().ifEmpty { null }?.takeIf { n -> n != own })
                    is ShortcutItem -> it.copy(label = to.trim().ifEmpty { it.label })
                    is ActionItem -> it.copy(label = to.trim().ifEmpty { null })
                    is LinkItem -> it.copy(label = to.trim().ifEmpty { it.label })
                    is FolderItem -> it.copy(name = to.trim().ifEmpty { "Folder" })
                    else -> it
                }
            }
        }
        state.renaming = null
    }
    AlertDialog(
        onDismissRequest = { state.renaming = null },
        title = { Text("Rename") },
        text = {
            OutlinedTextField(
                name, { name = it.take(40) }, singleLine = true, label = { Text("Name") },
                supportingText = if (own != null) ({ Text("Leave empty to use $own") }) else null,
            )
        },
        confirmButton = { TextButton({ save(name) }) { Text("Save") } },
        dismissButton = { TextButton({ state.renaming = null }) { Text("Cancel") } },
    )
}
