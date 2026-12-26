package com.enzonic.home.ui.home

import android.content.pm.ShortcutInfo
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.model.AppItem
import com.enzonic.home.model.AppKey
import com.enzonic.home.model.FolderItem
import com.enzonic.home.model.FolderWindow
import com.enzonic.home.model.IconItem
import com.enzonic.home.model.LayoutOps
import com.enzonic.home.model.OpenEffect
import com.enzonic.home.model.PanelItem
import com.enzonic.home.model.WidgetItem
import com.enzonic.home.notifications.Notice
import com.enzonic.home.notifications.sendFrom
import com.enzonic.home.ui.ActionRow
import com.enzonic.home.ui.EmptyNote
import com.enzonic.home.ui.GlyphButton
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.Scrim
import com.enzonic.home.ui.feed.PanelContent
import com.enzonic.home.ui.focus.AppPicker
import com.enzonic.home.ui.notifications.appKey
import com.enzonic.home.ui.onHold
import com.enzonic.home.ui.theme.LocalLook
import com.enzonic.home.ui.theme.Look
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The space between the window's edge and the grid; rows add the rest to reach the one left edge. */
private val Side = 12.dp

/**
 * An open folder. A folder that shows as its first app is that app's pop-up: its notifications and shortcuts come above the
 * other apps.
 */
@Composable
fun FolderOverlay(state: HomeState, folder: FolderItem) {
    // Another folder may take this one's place while it is still on screen, so everything remembered is this folder's own.
    androidx.compose.runtime.key(folder.id) { OpenFolder(state, folder) }
}

@Composable
private fun OpenFolder(state: HomeState, folder: FolderItem) {
    val choice = LocalLook.current.choice
    val look = choice.folders
    val millis = openMillis(look.transition, choice.motion.speed)
    val from = remember { FolderPlaces.find(folder.id)?.let { Area(it.left, it.top, it.width, it.height) } }
    var to by remember { mutableStateOf(Area(0f, 0f, 0f, 0f)) }
    val progress = remember { Animatable(0f) }
    var closing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(millis)) }

    fun mine() = (state.overlay as? Overlay.Folder)?.id == folder.id
    fun close() {
        if (closing) return
        closing = true
        scope.launch {
            progress.animateTo(0f, tween(millis * 3 / 4))
            if (mine()) state.overlay = null
        }
    }
    // Menus and dialogs above the folder take Back first.
    BackHandler(mine() && state.menu == null && state.renaming == null && state.gate == null) { close() }

    var picking by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val still = look.transition == OpenEffect.NONE
    val title = itemLabel(state.graph, folder)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val tall = maxHeight
        Scrim(::close, Modifier.graphicsLayer { alpha = if (still) 1f else progress.value })
        val frame = when (look.window) {
            FolderWindow.CENTER -> Modifier.windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout)).imePadding()
            FolderWindow.BOTTOM -> Modifier.statusBarsPadding().padding(top = 24.dp).imePadding()
            FolderWindow.FULL -> Modifier
        }
        Box(
            Modifier.fillMaxSize().then(frame),
            contentAlignment = if (look.window == FolderWindow.BOTTOM) Alignment.BottomCenter else Alignment.Center,
        ) {
            val size = when (look.window) {
                FolderWindow.CENTER -> Modifier.padding(24.dp).widthIn(max = 420.dp).fillMaxWidth().heightIn(max = tall * 0.75f)
                FolderWindow.BOTTOM -> Modifier.widthIn(max = 600.dp).fillMaxWidth().heightIn(max = tall * 0.85f)
                FolderWindow.FULL -> Modifier.fillMaxSize()
            }
            Surface(
                // Measured outside the moving layer, so the movement does not feed back into itself.
                size.onGloballyPositioned {
                    val at = it.positionInRoot()
                    to = Area(at.x, at.y, it.size.width.toFloat(), it.size.height.toFloat())
                }.graphicsLayer {
                    val now = openFrame(look.transition, progress.value, from, to)
                    scaleX = now.scaleX
                    scaleY = now.scaleY
                    translationX = now.x
                    translationY = now.y
                    alpha = now.alpha
                }.pointerInput(Unit) { detectTapGestures { focus.clearFocus() } }.semantics { paneTitle = title },
                shape = when (look.window) {
                    FolderWindow.CENTER -> MaterialTheme.shapes.extraLarge
                    FolderWindow.BOTTOM -> RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
                    FolderWindow.FULL -> RectangleShape
                },
                color = if (look.window == FolderWindow.FULL) MaterialTheme.colorScheme.surface
                else MaterialTheme.colorScheme.surfaceContainer,
            ) {
                val inside = when (look.window) {
                    FolderWindow.CENTER -> Modifier
                    FolderWindow.BOTTOM -> Modifier.navigationBarsPadding()
                    FolderWindow.FULL -> Modifier.windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout)).imePadding()
                }
                Column(inside.padding(top = 8.dp)) {
                    Header(state, folder, onAdd = { picking = true }, onClose = if (look.window == FolderWindow.FULL) ::close else null)
                    Contents(state, folder)
                }
            }
        }
    }
    if (picking) AddApps(state, folder) { picking = false }
}

/** The folder's name, edited where it stands, and the way to add apps. */
@Composable
private fun Header(state: HomeState, folder: FolderItem, onAdd: () -> Unit, onClose: (() -> Unit)?) {
    val shownName = itemLabel(state.graph, folder)
    var name by remember(shownName) { mutableStateOf(shownName) }
    val typed by rememberUpdatedState(name)
    val saved by rememberUpdatedState(shownName)
    // Saved once, when the typing is over: each save is a step that can be undone.
    fun save() {
        val new = typed.trim().ifEmpty { "Folder" }
        if (new != saved) state.edit { l -> LayoutOps.replace(l, folder.id) { (it as? FolderItem)?.copy(name = new) ?: it } }
    }
    DisposableEffect(Unit) { onDispose { save() } }
    val focus = LocalFocusManager.current
    Row(Modifier.fillMaxWidth().padding(start = Side * 2, end = Side), verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(
            name,
            { name = it.take(40) },
            Modifier.weight(1f).heightIn(min = 48.dp).onFocusChanged { if (!it.isFocused) save() }.semantics {
                contentDescription = "Folder name"
                heading()
            },
            textStyle = MaterialTheme.typography.headlineSmall.copy(color = MaterialTheme.colorScheme.onSurface),
            singleLine = true,
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = {
                save()
                focus.clearFocus()
            }),
            decorationBox = { field -> Box(contentAlignment = Alignment.CenterStart) { field() } },
        )
        GlyphButton(Glyphs.Widgets, "Add a widget", {
            state.widgets.onto = folder.id
            state.overlay = Overlay.WidgetPicker
        })
        // Unticking takes apps out, which a locked layout doesn't allow.
        GlyphButton(Glyphs.Plus, "Add apps", { if (!state.refuseWhenLocked()) onAdd() })
        if (onClose != null) GlyphButton(Glyphs.Close, "Close folder", onClose)
    }
}

/** Everything under the name, in one scrolling grid. */
@Composable
private fun ColumnScope.Contents(state: HomeState, folder: FolderItem) {
    val graph = state.graph
    val look = LocalLook.current
    val folders = look.choice.folders
    val shown = rememberShown(graph, folder.items)
    val first = if (folder.cover) shown.firstOrNull() else null
    val others = if (first != null) shown.drop(1) else shown

    val apps by graph.apps.apps.collectAsStateWithLifecycle()
    val app = remember(first, apps) {
        first?.let(::packageOf)?.let { owner ->
            val key = (first as? AppItem)?.app ?: AppKey(owner.pkg, "", owner.user)
            graph.apps.findSamePackage(key)?.key
        }
    }
    val all by graph.notifications.notices.collectAsStateWithLifecycle()
    val notices = remember(all, first) {
        val owner = first?.let(::packageOf)
        all.filter { it.pkg == owner && !it.isGroupSummary }.sortedByDescending { it.time }.take(3)
    }
    val focusConfig by graph.focus.config.state.collectAsStateWithLifecycle()
    val published by produceState(emptyList<ShortcutInfo>(), app) {
        value = if (app == null) emptyList() else withContext(Dispatchers.IO) { graph.apps.shortcuts(app) }
    }
    val shortcuts = published
        .filter { app != null && mayName(it.isDeclaredInManifest, focusConfig.locked, app.pkg, app.user) }
        .take(4)

    BoxWithConstraints(Modifier.weight(1f, fill = folders.window == FolderWindow.FULL)) {
        val columns = folderColumns(folders.columns, (maxWidth - Side * 2).value, look.iconSize.value)
        val cell = (maxWidth - Side * 2) / columns
        LazyVerticalGrid(
            GridCells.Fixed(columns),
            contentPadding = PaddingValues(start = Side, end = Side, top = 4.dp, bottom = 16.dp),
        ) {
            items(folder.wide, key = { it.id }, span = { GridItemSpan(maxLineSpan) }) { wide ->
                val full = Modifier.fillMaxWidth()
                when (wide) {
                    is WidgetItem -> WidgetCell(state, wide, full.height(180.dp))
                    is PanelItem -> PanelRow(state, wide)
                }
            }
            if (first != null) {
                // One column wide, so that the picture the finger drags starts under the finger.
                item(key = "first", span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        FolderApp(state, first, Modifier.width(cell), label = true)
                    }
                }
                items(notices, key = { "notice " + it.key }, span = { GridItemSpan(maxLineSpan) }) { NoticeLine(state, it) }
                items(shortcuts, key = { "shortcut " + it.id }, span = { GridItemSpan(maxLineSpan) }) { ShortcutLine(state, it, app) }
                if (others.isNotEmpty()) {
                    item(key = "rule", span = { GridItemSpan(maxLineSpan) }) {
                        val line = MaterialTheme.colorScheme.outlineVariant
                        HorizontalDivider(Modifier.padding(horizontal = Side, vertical = 6.dp), color = line)
                    }
                }
            }
            items(others, key = { it.id }) { FolderApp(state, it, Modifier, folders.labels) }
            if (shown.isEmpty() && folder.wide.isEmpty()) {
                item(key = "empty", span = { GridItemSpan(maxLineSpan) }) { EmptyNote("No apps to show. Use the plus button to add some.") }
            }
        }
    }
}

/** An app in the folder: a tap opens it, a long press brings its menu or drags it out. */
@Composable
private fun FolderApp(state: HomeState, item: IconItem, modifier: Modifier, label: Boolean) {
    IconCell(
        state, item, modifier.padding(vertical = 10.dp),
        label = label,
        labelStyle = MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.onSurface),
        size = LocalLook.current.iconSize,
        onTap = {
            state.overlay = null
            state.tap(item, it)
        },
    )
}

/** A panel above the apps. Panels write for the wallpaper when they have no card, and here they are on the window. */
@Composable
private fun PanelRow(state: HomeState, panel: PanelItem) {
    val look = LocalLook.current
    val ink = MaterialTheme.colorScheme.onSurface
    val here = remember(look, ink) { Look(look.spec, look.choice, look.dark, look.icons, ink) }
    val bounds = remember { BoundsHolder() }
    Box(
        Modifier.fillMaxWidth().height(96.dp * panel.kind.h.coerceIn(1, 3)).padding(horizontal = Side, vertical = 6.dp)
            .then(bounds.modifier)
            .onHold { state.drag.arm(panel, bounds.rect, true) }
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction("Options") {
                        state.drag.arm(panel, bounds.rect, true)
                        true
                    },
                )
            },
    ) {
        CompositionLocalProvider(LocalLook provides here) { PanelContent(panel.kind, state, Modifier.fillMaxSize()) }
    }
}

/** A notification of the first app. Locked apps arrive here with nothing they wrote. */
@Composable
private fun NoticeLine(state: HomeState, notice: Notice) {
    val title = if (notice.masked) "Content hidden" else notice.title.ifEmpty { notice.appName }
    ActionRow(
        title,
        icon = Glyphs.Bell,
        detail = if (notice.masked) null else notice.text.take(200).ifEmpty { null },
        horizontal = Side,
        trailing = {
            if (notice.isClearable) {
                GlyphButton(Glyphs.Close, "Dismiss $title", { state.graph.notifications.dismiss(listOf(notice.key)) })
            }
        },
    ) {
        val key = state.appKey(notice.pkg)
        val intent = notice.content
        if (intent == null) {
            state.overlay = null
            state.open(key)
        } else {
            // A notification opens its app, so it passes the same gate as opening the app.
            state.gated(key) {
                if (intent.sendFrom(state.activity)) {
                    if (notice.autoCancel) state.graph.notifications.dismiss(listOf(notice.key))
                    state.overlay = null
                } else {
                    state.show(Snack("This notification can't be opened any more"))
                }
            }
        }
    }
}

@Composable
private fun ShortcutLine(state: HomeState, shortcut: ShortcutInfo, app: AppKey?) {
    val label = (shortcut.shortLabel ?: shortcut.longLabel)?.toString() ?: return
    val bounds = remember { BoundsHolder() }
    ActionRow(label, bounds.modifier, horizontal = Side, trailing = { ShortcutPicture(state, shortcut) }) {
        state.overlay = null
        state.openShortcut(shortcut.`package`, shortcut.id, app?.user ?: 0, bounds.rect)
    }
}

/** Ticks are kept here and saved once on closing, so the folder cannot change shape while the list is open. */
@Composable
private fun AddApps(state: HomeState, folder: FolderItem, onDone: () -> Unit) {
    val graph = state.graph
    val apps by graph.apps.apps.collectAsStateWithLifecycle()
    val hidden by graph.focus.hidden.collectAsStateWithLifecycle()
    val offered = remember(apps, hidden) { apps.orEmpty().filter { it.key !in hidden } }
    val latest by rememberUpdatedState(offered)
    fun resolve(key: AppKey) = graph.apps.findSamePackage(key)?.key ?: key
    val before = remember { folder.items.filterIsInstance<AppItem>().map { resolve(it.app) }.toSet() }
    var ticked by remember { mutableStateOf(before) }
    fun save() {
        if (ticked == before) return
        val old = graph.layout.value
        val keys = latest.map { it.key }.toSet()
        state.edit { l ->
            LayoutOps.replace(l, folder.id) {
                (it as? FolderItem)?.copy(items = mergePicked(it.items, keys, before, ticked, ::resolve)) ?: it
            }
        }
        val new = graph.layout.value
        if (new != old) {
            // Only undo if nothing else changed since, or the undo would throw that change away.
            state.show(Snack("Folder changed", "Undo") { state.edit { if (it == new) old else it } })
        }
    }
    DisposableEffect(Unit) { onDispose { save() } }
    AppPicker(
        graph,
        "Apps in this folder",
        offered,
        onDismiss = onDone,
        checked = { it.key in ticked },
        onPick = { ticked = if (it.key in ticked) ticked - it.key else ticked + it.key },
    )
}
