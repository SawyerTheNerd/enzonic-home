package com.enzonic.home.ui.drawer

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.apps.AppGroup
import com.enzonic.home.apps.AppInfo
import com.enzonic.home.apps.GroupKind
import com.enzonic.home.apps.Match
import com.enzonic.home.apps.addedToHome
import com.enzonic.home.apps.folderOnHome
import com.enzonic.home.apps.holds
import com.enzonic.home.apps.letterStarts
import com.enzonic.home.apps.sortApps
import com.enzonic.home.apps.suggestedApps
import com.enzonic.home.apps.title
import com.enzonic.home.model.AppKey
import com.enzonic.home.model.AppSort
import com.enzonic.home.model.DrawerMode
import com.enzonic.home.model.StyleId
import com.enzonic.home.model.newId
import com.enzonic.home.settings.SettingsPage
import com.enzonic.home.ui.Edge
import com.enzonic.home.ui.EmptyNote
import com.enzonic.home.ui.GlyphButton
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.home.HomeState
import com.enzonic.home.ui.home.Snack
import com.enzonic.home.ui.home.backdropText
import com.enzonic.home.ui.theme.LocalLook
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private const val ALL_TAB = "all"
private const val WORK_TAB = "work"
private const val PRIVATE_TAB = "private"

/** All apps. Follows the finger up from the home page and back down from the top of its list. */
@Composable
fun Drawer(state: HomeState, modifier: Modifier = Modifier) {
    val open by remember { derivedStateOf { state.drawer.value > 0f } }
    // Built ahead of the first swipe. Building it under the finger would swallow part of that swipe.
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(700)
        ready = true
    }
    if (!open && !ready) return
    var height by remember { mutableStateOf(1) }
    val pull = remember {
        object : NestedScrollConnection {
            private fun move(dy: Float): Offset {
                val to = (state.drawer.value - dy / height).coerceIn(0f, 1f)
                // The same scope as settling, so a late snap can't cancel the animation that follows it.
                state.scope.launch { state.drawer.snapTo(to) }
                return Offset(0f, dy)
            }

            override fun onPreScroll(available: Offset, source: NestedScrollSource) =
                if (source == NestedScrollSource.UserInput && state.drawer.value < 1f) move(available.y) else Offset.Zero

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) =
                if (source == NestedScrollSource.UserInput && available.y > 0f) move(available.y) else Offset.Zero

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (state.drawer.value >= 1f) return Velocity.Zero
                state.settleDrawer(available.y, state.drawer.value > 0.75f)
                return available
            }
        }
    }
    val look = LocalLook.current
    val opacity = look.choice.drawer.opacity
    Surface(
        modifier.fillMaxSize().onSizeChanged { height = it.height.coerceAtLeast(1) }
            // While closed it is measured but not placed: nothing to touch, focus or read out.
            .layout { content, constraints ->
                val placeable = content.measure(constraints)
                layout(placeable.width, placeable.height) { if (open) placeable.place(0, 0) }
            }
            .graphicsLayer {
                translationY = (1f - state.drawer.value) * size.height * 0.9f
                alpha = (state.drawer.value * 1.6f).coerceAtMost(1f)
            },
        color = MaterialTheme.colorScheme.background.copy(alpha = opacity),
        // Mostly clear, the text stands on the wallpaper and takes its colour from it.
        contentColor = if (opacity < 0.5f) look.onBackdrop else MaterialTheme.colorScheme.onBackground,
    ) { Apps(state, open, pull) }
}

@Composable
private fun Apps(state: HomeState, open: Boolean, pull: NestedScrollConnection) {
    val graph = state.graph
    val look = LocalLook.current
    val drawer = look.choice.drawer
    val textOnly = look.spec.textOnly
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val all by graph.apps.apps.collectAsStateWithLifecycle()
    val hidden by graph.focus.hidden.collectAsStateWithLifecycle()
    val data by graph.groups.state.collectAsStateWithLifecycle()
    // Read once per opening, so nothing moves under the finger that is about to tap it.
    val history = remember(open) { graph.search.history.value }

    var query by remember { mutableStateOf("") }
    var tab by remember { mutableStateOf(ALL_TAB) }
    var openFolder by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<Pair<GroupKind, String>?>(null) }
    var options by remember { mutableStateOf(false) }
    var grouping by remember { mutableStateOf(false) }
    // The apps checked while selecting several. Keys, so the choice holds across tabs and searches.
    var picked by remember { mutableStateOf<Set<AppKey>?>(null) }
    val picking = picked != null
    // Selecting on a low screen, such as a phone held sideways: the tabs and search make way for the apps.
    val short = picking && LocalConfiguration.current.screenHeightDp < 560
    var stamp by remember { mutableIntStateOf(0) }
    val page = remember { mutableIntStateOf(0) }
    val grid = rememberLazyGridState()
    val list = rememberLazyListState()

    // Hidden apps are dropped here, so nothing further down can name one.
    val visible = remember(all, hidden) { all?.filter { it.key !in hidden } }
    val installed = remember(all) { all.orEmpty().mapTo(HashSet()) { it.key } }
    val personal = remember(visible) { visible.orEmpty().filter { !it.isWork } }
    val work = remember(visible) { visible.orEmpty().filter { it.isWork } }
    val space by graph.apps.privateSpace.collectAsStateWithLifecycle()
    val unlocked by graph.apps.privateApps.collectAsStateWithLifecycle()
    val secret = remember(unlocked, hidden) { unlocked.filter { it.key !in hidden } }
    // Nothing in the private space can go to home, a tab or a folder, so it sits selection out.
    val secretTab = space?.concealed == false && !picking
    val tabs = remember(data.tabs, work.isEmpty(), secretTab) {
        buildList {
            add(ALL_TAB to if (work.isEmpty()) "All" else "Personal")
            data.tabs.forEach { add(it.id to it.title(GroupKind.TAB)) }
            if (work.isNotEmpty()) add(WORK_TAB to "Work")
            if (secretTab) add(PRIVATE_TAB to "Private")
        }
    }
    val current = if (tabs.any { it.first == tab }) tab else ALL_TAB

    val opens = remember(history) { history.associate { it.app to it.count } }
    fun sorted(apps: List<AppInfo>) = sortApps(apps, drawer.sort, { it.firstInstalled }) { opens[it.key] ?: 0 }
    // Everything a tab or folder may hold, still in name order before sorting.
    val shared = remember(visible, drawer.sort, opens) { sorted(visible.orEmpty()) }
    // Selecting shows the apps of folders in the list itself, so each can be checked.
    val entries: List<Entry> = remember(shared, personal, work, secret, current, query, data, drawer.sort, opens, picking) {
        // Its folders may hold work apps, which are then found here as well.
        fun everything() = shared.filter { app -> !app.isWork || data.folders.any { it.holds(app.key, installed) } }
        if (query.isNotBlank()) {
            val pool = when (current) {
                WORK_TAB -> work
                PRIVATE_TAB -> secret
                ALL_TAB -> everything()
                // A tab of the user's own may hold work apps, so those are searched there too.
                else -> shared
            }
            Match.rank(pool, query, { it.originalLabel }) { it.label }.map { Entry.One(it) }
        } else {
            when (current) {
                WORK_TAB -> sorted(work).map { Entry.One(it) }
                PRIVATE_TAB -> sorted(secret).map { Entry.One(it) }
                ALL_TAB -> if (picking) everything().map { Entry.One(it) } else {
                    val folders = data.folders.mapNotNull { folder ->
                        val members = shared.filter { folder.holds(it.key, installed) }
                        if (members.isEmpty()) null else Entry.Folder(folder, members)
                    }
                    val filed = folders.flatMapTo(HashSet()) { entry -> entry.apps.map { it.key } }
                    folders + sorted(personal).filter { it.key !in filed }.map { Entry.One(it) }
                }
                else -> {
                    val group = data.find(GroupKind.TAB, current)
                    shared.filter { group?.holds(it.key, installed) == true }.map { Entry.One(it) }
                }
            }
        }
    }
    // Letters only mean something when the list is in name order.
    val starts = remember(entries, drawer.letters, drawer.sort, query) {
        if (!drawer.letters || drawer.sort != AppSort.NAME || query.isNotBlank()) null else {
            val names = entries.filterIsInstance<Entry.One>().map { it.app.label }
            letterStarts(names, entries.size - names.size).takeIf { it.size > 1 }
        }
    }

    // Close after opening waits until Home is left, so a lock or limit that says no leaves all apps as it was.
    var launched by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        if (launched && graph.appearance.value.drawer.close) state.scope.launch { state.drawer.snapTo(0f) }
        launched = false
    }
    fun openApp(app: AppInfo, bounds: Rect?) {
        launched = true
        state.open(app.key, bounds)
    }

    // Closing leaves no search or folder behind; the place in the list is kept only if asked for.
    // Watched in a flow: the target changes on every frame of a drag, which must not redraw all apps.
    LaunchedEffect(Unit) {
        snapshotFlow { state.drawer.targetValue == 0f }.distinctUntilChanged().collect { if (it) focus.clearFocus() }
    }
    LaunchedEffect(open) {
        if (open) launched = false else {
            query = ""
            openFolder = null
            editing = null
            options = false
            grouping = false
            picked = null
            if (!graph.appearance.value.drawer.remember) {
                tab = ALL_TAB
                page.intValue = 0
                stamp++
            }
        }
        if (!graph.appearance.value.drawer.remember) {
            grid.requestScrollToItem(0)
            list.requestScrollToItem(0)
        }
    }
    // With the search field gone, a search left in it could not be cleared.
    LaunchedEffect(short) { if (short) query = "" }
    var scrolledFor by remember { mutableStateOf(ALL_TAB to "") }
    LaunchedEffect(current, query) {
        if (scrolledFor != current to query) {
            scrolledFor = current to query
            grid.requestScrollToItem(0)
            list.requestScrollToItem(0)
        }
    }

    val field = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        snapshotFlow { state.drawer.value >= 1f }.distinctUntilChanged().collect { up ->
            val now = graph.appearance.value.drawer
            if (up && now.keyboard && now.search) {
                // The field is only there once the apps have loaded.
                if (runCatching { field.requestFocus() }.isSuccess) keyboard?.show()
            }
        }
    }

    // A folder whose last app has gone is no longer shown, and must not swallow Back.
    val folder = entries.filterIsInstance<Entry.Folder>().firstOrNull { it.group.id == openFolder }
    val front = open && state.gate == null && state.menu == null && state.renaming == null && state.overlay == null
    // Declared from the back to the front: the last one on wins.
    BackHandler(front && picking) { picked = null }
    BackHandler(front && folder != null) { openFolder = null }
    BackHandler(front && options) { options = false }
    BackHandler(front && grouping) { grouping = false }

    // Only what can still be seen, so an app hidden or removed meanwhile drops out.
    val chosen = picked?.let { keys -> shared.filter { it.key in keys } }.orEmpty()
    // Read when an action runs: a button that did not need redrawing would otherwise act on an earlier choice.
    val latest by rememberUpdatedState(chosen)
    fun chosenKeys() = latest.map { it.key }
    val place = if (look.spec.id == StyleId.LIST) "favourites" else "home"

    fun hide() {
        // Home's own app can't be hidden.
        val apps = latest.filter { it.key.pkg != state.activity.packageName }
        picked = null
        if (apps.isEmpty()) return
        val before = graph.layout.value
        apps.forEach { graph.focus.setHidden(it.key, true) }
        val after = graph.layout.value
        val text = apps.singleOrNull()?.let { "${it.label} is hidden" } ?: "${apps.size} apps are hidden"
        state.show(
            Snack(text, "Undo") {
                // Unhiding one at a time only puts the last app's icons back, so the pages are restored here.
                state.edit { if (it == after) before else it }
                apps.forEach { graph.focus.setHidden(it.key, false) }
            },
        )
    }

    fun putIn(kind: GroupKind, id: String) {
        val keys = chosenKeys()
        val before = graph.groups.value
        graph.groups.update { it.put(kind, id, keys, installed) }
        val after = graph.groups.value
        grouping = false
        picked = null
        val name = after.find(kind, id)?.title(kind) ?: return
        state.show(Snack("Added to $name", "Undo") { graph.groups.update { if (it == after) before else it } })
    }

    // Made and filled in one change, then opened to be named.
    fun putInNew(kind: GroupKind) {
        val keys = chosenKeys()
        val id = newId()
        graph.groups.update { it.add(kind, AppGroup(id, "")).put(kind, id, keys, installed) }
        grouping = false
        picked = null
        editing = kind to id
    }

    val translucent = drawer.opacity < 0.5f && !drawer.cards
    val ink = LocalContentColor.current
    val label = MaterialTheme.typography.labelMedium
    val edge = if (drawer.cards) Edge - 8.dp else Edge
    fun ui(colour: Color) = DrawerUi(
        state,
        if (translucent) look.backdropText(label) else label.copy(color = colour),
        edge,
        ::openApp,
        openFolder = { openFolder = it },
        picked = picked,
        toggle = { key -> picked = picked?.let { if (key in it) it - key else it + key } },
    )

    Column(
        Modifier.fillMaxSize()
            // On the apps only, so scrolling an open folder doesn't pull all apps shut. Not while selecting:
            // closing would lose what is checked.
            .then(if (picking) Modifier else Modifier.nestedScroll(pull))
            // Pulling down closes even where nothing scrolls, such as on pages side by side.
            .scrollable(rememberScrollableState { 0f }, Orientation.Vertical)
            .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout)).imePadding(),
    ) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Card(drawer.cards, drawer.opacity) {
                val tools = ui(LocalContentColor.current)
                when {
                    visible == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    current == PRIVATE_TAB && space?.locked == true -> LockedSpace(state)
                    entries.isEmpty() -> EmptyNote(
                        when {
                            query.isNotBlank() -> "No app is called “$query”"
                            data.find(GroupKind.TAB, current) != null -> "No apps in this tab yet. Add them in All apps settings."
                            else -> "No apps here"
                        },
                    )
                    look.drawer == DrawerMode.PAGES ->
                        AppsPages(tools, entries, starts, page, Triple(current, query, stamp))
                    look.drawer == DrawerMode.GRID && !textOnly -> AppsGrid(tools, entries, grid, starts)
                    else -> AppsList(tools, entries, list, starts)
                }
            }
        }
        if (drawer.suggestions && !picking && query.isBlank() && current == ALL_TAB) {
            val slots = drawer.columns.coerceAtMost(5)
            val suggested = remember(personal, history, data.unsuggested, slots) {
                suggestedApps(personal, { it.key }, history, data.unsuggested, slots)
            }
            if (suggested.isNotEmpty()) {
                Suggestions(ui(ink), suggested, slots) { app ->
                    graph.groups.update { it.copy(unsuggested = it.unsuggested + app.key) }
                    state.show(
                        Snack("${app.label} won't be suggested", "Undo") {
                            graph.groups.update { it.copy(unsuggested = it.unsuggested - app.key) }
                        },
                    )
                }
            }
        }
        if (current == PRIVATE_TAB && space?.locked == false) LockSpaceButton(state)
        if (tabs.size > 1 && !short) {
            PrimaryScrollableTabRow(
                tabs.indexOfFirst { it.first == current },
                containerColor = Color.Transparent,
                contentColor = ink,
                edgePadding = 8.dp,
                divider = {},
            ) {
                for ((id, title) in tabs) {
                    Tab(
                        id == current,
                        {
                            if (id != current) page.intValue = 0
                            tab = id
                        },
                        text = { Text(title) },
                        unselectedContentColor = ink,
                    )
                }
            }
        }
        if (drawer.search && !short) {
            Row(Modifier.fillMaxWidth().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterField(
                    query,
                    {
                        page.intValue = 0
                        query = it
                    },
                    "Search apps",
                    Modifier.weight(1f).focusRequester(field),
                ) {
                    // Go on an empty field opens nothing, and nor does it while selecting.
                    if (!picking && query.isNotBlank()) (entries.firstOrNull() as? Entry.One)?.let { openApp(it.app, null) }
                }
                if (!picking) OptionsButton { options = true }
            }
        } else if (!picking) {
            // Without the search field the options still need a way in.
            Box(Modifier.fillMaxWidth().padding(end = 8.dp), contentAlignment = Alignment.CenterEnd) {
                OptionsButton { options = true }
            }
        }
        if (picking) {
            SelectionBar(
                chosen.size,
                short = short,
                // Home's own app can't be hidden.
                canHide = chosen.any { it.key.pkg != state.activity.packageName },
                place = place,
                onAdd = {
                    val keys = chosenKeys()
                    state.edit { addedToHome(it, keys, state.page) }
                    picked = null
                    state.show(Snack(if (keys.size == 1) "Added to $place" else "Added ${keys.size} apps to $place"))
                },
                onFolder = {
                    val keys = chosenKeys()
                    state.edit { folderOnHome(it, keys, state.page) }
                    picked = null
                    state.show(Snack("Folder added to $place"))
                },
                onGroup = { grouping = true },
                onHide = ::hide,
                onCancel = { picked = null },
            )
        }
    }

    if (folder != null) {
        FolderPanel(ui(MaterialTheme.colorScheme.onSurface), folder, { editing = GroupKind.FOLDER to folder.group.id }) {
            openFolder = null
        }
    }
    if (options) {
        OptionsPanel(
            canSelect = current != PRIVATE_TAB && !visible.isNullOrEmpty(),
            onSelect = {
                options = false
                openFolder = null
                focus.clearFocus()
                picked = emptySet()
            },
            onSettings = {
                options = false
                state.openSettings(SettingsPage.DRAWER.key)
            },
            onDismiss = { options = false },
        )
    }
    if (grouping) GroupChoice(data, ::putIn, ::putInNew) { grouping = false }
    editing?.let { (kind, id) ->
        GroupEditor(graph, kind, id, onClose = { editing = null }) { before ->
            openFolder = null
            state.show(Snack("${kind.title} deleted", "Undo") { graph.groups.update { before } })
        }
    }
}

/** One quiet card behind all the apps, when asked for. */
@Composable
private fun Card(shown: Boolean, opacity: Float, content: @Composable () -> Unit) {
    if (!shown) return content()
    Surface(
        Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 4.dp),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = opacity.coerceAtLeast(0.7f)),
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) { content() }
}

/** A rounded field for narrowing a list. */
@Composable
fun FilterField(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier, onGo: () -> Unit = {}) {
    Surface(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(Modifier.heightIn(min = 48.dp).padding(start = 18.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Glyphs.Search, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(12.dp))
            BasicTextField(
                value,
                onChange,
                Modifier.weight(1f).semantics { contentDescription = hint },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { onGo() }),
                decorationBox = { field ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty()) {
                            Text(hint, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        field()
                    }
                },
            )
            if (value.isNotEmpty()) GlyphButton(Glyphs.Close, "Clear", { onChange("") })
        }
    }
}
