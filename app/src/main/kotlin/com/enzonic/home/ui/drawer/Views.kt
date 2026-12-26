package com.enzonic.home.ui.drawer

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.min
import com.enzonic.home.apps.AppGroup
import com.enzonic.home.apps.AppInfo
import com.enzonic.home.apps.GroupKind
import com.enzonic.home.apps.letterAt
import com.enzonic.home.apps.letterSides
import com.enzonic.home.apps.pagesFor
import com.enzonic.home.apps.title
import com.enzonic.home.apps.wrapPage
import com.enzonic.home.model.AppItem
import com.enzonic.home.model.AppKey
import com.enzonic.home.model.GestureAction
import com.enzonic.home.model.Side
import com.enzonic.home.ui.AlphabetBar
import com.enzonic.home.ui.home.BoundsHolder
import com.enzonic.home.ui.home.HomeState
import com.enzonic.home.ui.home.IconCell
import com.enzonic.home.ui.home.ItemIcon
import com.enzonic.home.ui.home.ItemMenu
import com.enzonic.home.ui.home.PageMarks
import com.enzonic.home.ui.home.pageEffect
import com.enzonic.home.ui.theme.LocalLook
import kotlinx.coroutines.launch

/** One thing all apps lists: an app, or a folder with the members that can be shown. */
@Immutable
sealed interface Entry {
    val id: String

    class One(val app: AppInfo) : Entry {
        override val id = app.key.toString()
    }

    class Folder(val group: AppGroup, val apps: List<AppInfo>) : Entry {
        override val id = "folder:${group.id}"
    }
}

/** What every way of laying out all apps needs to draw and open things. [edge] is the one left line. */
class DrawerUi(
    val state: HomeState,
    val labelStyle: TextStyle,
    val edge: Dp,
    val open: (AppInfo, Rect) -> Unit,
    val openFolder: (String) -> Unit,
    /** The apps checked while selecting several; null otherwise. */
    val picked: Set<AppKey>? = null,
    val toggle: (AppKey) -> Unit = {},
)

private val LetterRoom = 28.dp

/** Space the alphabet needs on each side, so no name runs under it. */
@Composable
private fun letterPadding(shown: Boolean): Pair<Dp, Dp> {
    val sides = letterSides(LocalLook.current.choice.list.alphabet)
    val left = if (shown && Side.LEFT in sides) LetterRoom else 0.dp
    val right = if (shown && Side.RIGHT in sides) LetterRoom else 0.dp
    return left to right
}

/** The alphabet on the side or sides the list style is set to. */
@Composable
private fun BoxScope.LetterBar(ui: DrawerUi, starts: Map<String, Int>, current: String?, onIndex: (Int) -> Unit) {
    val choice = LocalLook.current.choice
    val list = choice.list
    val double = choice.gestures.alphabet
    val letters = remember(starts) { starts.keys.toList() }
    for (side in letterSides(list.alphabet)) {
        AlphabetBar(
            letters = letters,
            current = current,
            onLetter = { letter -> starts[letter]?.let(onIndex) },
            onRelease = {},
            modifier = Modifier.align(if (side == Side.LEFT) Alignment.CenterStart else Alignment.CenterEnd).fillMaxHeight(),
            side = side,
            wave = list.wave,
            haptics = list.haptics,
            speed = choice.motion.speed,
            onDoubleTap = if (double.kind == GestureAction.NONE) null else ({ ui.state.perform(double) }),
        )
    }
}

@Composable
fun AppsGrid(ui: DrawerUi, entries: List<Entry>, grid: LazyGridState, starts: Map<String, Int>?) {
    val look = LocalLook.current
    val drawer = look.choice.drawer
    val scope = rememberCoroutineScope()
    val (left, right) = letterPadding(starts != null)
    val side = ui.edge - 12.dp
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val cell = (maxWidth - side * 2 - left - right) / drawer.columns
        val size = min(look.iconSize * drawer.iconScale, (cell - 6.dp).coerceAtLeast(24.dp))
        LazyVerticalGrid(
            GridCells.Fixed(drawer.columns),
            Modifier.fillMaxSize(),
            grid,
            PaddingValues(start = side + left, end = side + right, top = 8.dp, bottom = 16.dp),
        ) {
            items(entries, key = { it.id }) { EntryCell(ui, it, size, Modifier.padding(vertical = 12.dp)) }
        }
        if (starts != null) {
            val current by remember(starts) { derivedStateOf { letterAt(starts, grid.firstVisibleItemIndex) } }
            LetterBar(ui, starts, current) { scope.launch { grid.scrollToItem(it) } }
        }
    }
}

@Composable
fun AppsList(ui: DrawerUi, entries: List<Entry>, list: LazyListState, starts: Map<String, Int>?) {
    val scope = rememberCoroutineScope()
    val (left, right) = letterPadding(starts != null)
    val firsts = remember(starts) { starts?.values?.toHashSet().orEmpty() }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(start = left, end = right, top = 4.dp, bottom = 16.dp)) {
            items(entries.size, key = { entries[it].id }) { i ->
                val entry = entries[i]
                // The letter is written once, in front of the first name that has it.
                val letter = if (starts != null && i in firsts) letterAt(starts, i) else null
                EntryRow(ui, entry, if (starts != null) letter.orEmpty() else null)
            }
        }
        if (starts != null) {
            val current by remember(starts) { derivedStateOf { letterAt(starts, list.firstVisibleItemIndex) } }
            LetterBar(ui, starts, current) { scope.launch { list.scrollToItem(it) } }
        }
    }
}

/**
 * Pages side by side. [anchor] holds the page shown, so it can be come back to; a new [stamp] starts over from it.
 * With endless pages the pager counts far in both directions and wraps around.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppsPages(ui: DrawerUi, entries: List<Entry>, starts: Map<String, Int>?, anchor: MutableIntState, stamp: Any) {
    val look = LocalLook.current
    val drawer = look.choice.drawer
    val textOnly = look.spec.textOnly
    val scope = rememberCoroutineScope()
    val (left, right) = letterPadding(starts != null)
    val side = ui.edge - 12.dp
    val density = LocalDensity.current
    val nameLine = with(density) { MaterialTheme.typography.titleLarge.lineHeight.toDp() }
    val labelLine = with(density) { MaterialTheme.typography.labelMedium.lineHeight.toDp() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = if (textOnly) 1 else drawer.columns
        val cellWidth = (maxWidth - side * 2 - left - right) / columns
        val size = min(look.iconSize * drawer.iconScale, (cellWidth - 6.dp).coerceAtLeast(24.dp))
        val cellHeight = when {
            textOnly -> (max(nameLine, 40.dp * drawer.iconScale) + 16.dp).coerceAtLeast(52.dp)
            else -> (size + (if (drawer.labels) labelLine + 5.dp else 0.dp) + 24.dp).coerceAtLeast(48.dp)
        }
        val marks = 24.dp
        val rows = ((maxHeight - marks) / cellHeight).toInt().coerceAtLeast(1)
        val perPage = rows * columns
        val pages = pagesFor(entries.size, perPage)
        val endless = drawer.endless && pages > 1
        key(pages, endless, stamp) {
            val at = anchor.intValue.coerceIn(0, pages - 1)
            val pager = rememberPagerState(initialPage = if (endless) pages * LOOPS + at else at) {
                if (endless) pages * LOOPS * 2 else pages
            }
            LaunchedEffect(pager) { snapshotFlow { pager.currentPage }.collect { anchor.intValue = wrapPage(it, pages) } }
            Column(Modifier.fillMaxSize()) {
                HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.Top) { raw ->
                    val from = wrapPage(raw, pages) * perPage
                    val shown = entries.subList(from.coerceAtMost(entries.size), (from + perPage).coerceAtMost(entries.size))
                    Column(
                        Modifier.fillMaxSize().pageEffect(drawer.effect, pager, raw).padding(start = side + left, end = side + right),
                    ) {
                        for (line in shown.chunked(columns)) {
                            Row(Modifier.fillMaxWidth().height(cellHeight), verticalAlignment = Alignment.CenterVertically) {
                                for (entry in line) {
                                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                        key(entry.id) {
                                            if (textOnly) EntryRow(ui, entry, null, horizontal = 12.dp)
                                            else EntryCell(ui, entry, size)
                                        }
                                    }
                                }
                                repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().height(marks), contentAlignment = Alignment.Center) {
                    if (pages > 1) {
                        val current by remember { derivedStateOf { wrapPage(pager.currentPage, pages) } }
                        PageMarks(look.choice.pages.indicator, pages, current, LocalContentColor.current)
                    }
                }
            }
            if (starts != null) {
                val current by remember(starts, perPage, pager) { derivedStateOf { letterAt(starts, wrapPage(pager.currentPage, pages) * perPage) } }
                LetterBar(ui, starts, current) { index ->
                    // The nearest copy of the page, so an endless pager doesn't race through all the others.
                    val target = pager.currentPage - wrapPage(pager.currentPage, pages) + index / perPage
                    scope.launch { pager.scrollToPage(target) }
                }
            }
        }
    }
}

private const val LOOPS = 1000

@Composable
fun EntryCell(ui: DrawerUi, entry: Entry, size: Dp, modifier: Modifier = Modifier) {
    val labels = LocalLook.current.choice.drawer.labels
    when (entry) {
        is Entry.One -> if (ui.picked != null) {
            PickCell(ui, entry.app, size, labels, modifier)
        } else {
            val item = remember(entry.app.key) { AppItem(app = entry.app.key) }
            IconCell(
                ui.state, item, modifier, placed = false, label = labels, labelStyle = ui.labelStyle, size = size,
                onTap = { ui.open(entry.app, it) },
            )
        }
        is Entry.Folder -> FolderCell(ui, entry, size, modifier)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderCell(ui: DrawerUi, entry: Entry.Folder, size: Dp, modifier: Modifier) {
    val name = entry.group.title(GroupKind.FOLDER)
    Column(
        modifier.fillMaxWidth()
            .combinedClickable(interactionSource = null, indication = null, role = Role.Button) { ui.openFolder(entry.group.id) }
            .semantics { contentDescription = "$name, folder, ${appCount(entry.apps.size)}" }
            .padding(horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        FolderPicture(ui, entry.apps, size)
        if (LocalLook.current.choice.drawer.labels) {
            Spacer(Modifier.height(5.dp))
            Text(
                name, Modifier.fillMaxWidth(), style = ui.labelStyle, textAlign = TextAlign.Center,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The first four apps of a folder, small, on one plate. */
@Composable
private fun FolderPicture(ui: DrawerUi, apps: List<AppInfo>, size: Dp) {
    Column(
        Modifier.size(size).clip(RoundedCornerShape(size * 0.28f))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.9f)),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        for (pair in apps.take(4).chunked(2)) {
            Row(horizontalArrangement = Arrangement.spacedBy(size * 0.06f), modifier = Modifier.padding(vertical = size * 0.03f)) {
                for (app in pair) {
                    val item = remember(app.key) { AppItem(app = app.key) }
                    ItemIcon(ui.state.graph, item, size * 0.36f)
                }
                if (pair.size == 1) Spacer(Modifier.width(size * 0.36f))
            }
        }
    }
}

/** A line of the list, with the name large. A null [letter] leaves no room for letters. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EntryRow(ui: DrawerUi, entry: Entry, letter: String?, horizontal: Dp = ui.edge) {
    val look = LocalLook.current
    val textOnly = look.spec.textOnly
    val size = 40.dp * look.choice.drawer.iconScale
    val bounds = remember { BoundsHolder() }
    val picked = ui.picked
    val press = when (entry) {
        is Entry.One -> if (picked != null) {
            Modifier.toggleable(entry.app.key in picked, role = Role.Checkbox) { ui.toggle(entry.app.key) }
        } else {
            val item = remember(entry.app.key) { AppItem(app = entry.app.key) }
            Modifier.combinedClickable(
                onLongClickLabel = "Options",
                onLongClick = {
                    if (textOnly) ui.state.menu = ItemMenu(item, bounds.rect, placed = false)
                    else ui.state.drag.arm(item, bounds.rect, placed = false)
                },
                onClick = { ui.open(entry.app, bounds.rect) },
            )
        }
        is Entry.Folder -> Modifier.combinedClickable(role = Role.Button, onClickLabel = "Open folder") { ui.openFolder(entry.group.id) }
    }
    Row(
        Modifier.fillMaxWidth().then(bounds.modifier).then(press).heightIn(min = 52.dp).padding(horizontal = horizontal, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (letter != null) {
            Text(letter, Modifier.width(32.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1)
        }
        val name = when (entry) {
            is Entry.One -> entry.app.label
            is Entry.Folder -> entry.group.title(GroupKind.FOLDER)
        }
        // The text styles are names only.
        if (!textOnly) {
            when (entry) {
                is Entry.One -> {
                    val item = remember(entry.app.key) { AppItem(app = entry.app.key) }
                    ItemIcon(ui.state.graph, item, size)
                }
                is Entry.Folder -> FolderPicture(ui, entry.apps, size)
            }
            Spacer(Modifier.width(16.dp))
        }
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (entry is Entry.Folder) Text(appCount(entry.apps.size), style = MaterialTheme.typography.bodyMedium)
        if (entry is Entry.One && picked != null) PickMark(entry.app.key in picked, Modifier.padding(start = 8.dp))
    }
}

private fun appCount(count: Int) = if (count == 1) "1 app" else "$count apps"
