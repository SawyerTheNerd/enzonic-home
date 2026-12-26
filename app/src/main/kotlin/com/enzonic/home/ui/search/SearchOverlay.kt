package com.enzonic.home.ui.search

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Process
import android.provider.CalendarContract
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.apps.AppInfo
import com.enzonic.home.feed.AgendaEvent
import com.enzonic.home.feed.RawEvent
import com.enzonic.home.feed.eventWhen
import com.enzonic.home.feed.notePreview
import com.enzonic.home.feed.noteTitle
import com.enzonic.home.model.AppItem
import com.enzonic.home.search.Calculator
import com.enzonic.home.search.Contact
import com.enzonic.home.search.Hit
import com.enzonic.home.search.SearchLook
import com.enzonic.home.search.SettingHit
import com.enzonic.home.search.Units
import com.enzonic.home.search.Web
import com.enzonic.home.search.asksForWeather
import com.enzonic.home.search.eventIntent
import com.enzonic.home.search.eventOpeners
import com.enzonic.home.search.eventsMayShow
import com.enzonic.home.search.hitsFound
import com.enzonic.home.search.matchEvents
import com.enzonic.home.search.matchSettings
import com.enzonic.home.search.maySuggest
import com.enzonic.home.search.nearMisses
import com.enzonic.home.search.rankByOpens
import com.enzonic.home.search.searchableEvents
import com.enzonic.home.search.stillMatching
import com.enzonic.home.search.waitsForContacts
import com.enzonic.home.settings.SettingsPage
import com.enzonic.home.settings.pageWords
import com.enzonic.home.ui.ActionRow
import com.enzonic.home.ui.BottomPanel
import com.enzonic.home.ui.Edge
import com.enzonic.home.ui.EmptyNote
import com.enzonic.home.ui.FullPage
import com.enzonic.home.ui.GlyphButton
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.SectionTitle
import com.enzonic.home.ui.drawer.FilterField
import com.enzonic.home.ui.feed.NoteEditor
import com.enzonic.home.ui.feed.TaskEditor
import com.enzonic.home.ui.feed.Weather
import com.enzonic.home.ui.feed.dayName
import com.enzonic.home.ui.feed.formatDate
import com.enzonic.home.ui.feed.formatTime
import com.enzonic.home.ui.feed.openIntent
import com.enzonic.home.ui.feed.ownerOf
import com.enzonic.home.ui.feed.today
import com.enzonic.home.ui.home.HomeState
import com.enzonic.home.ui.home.ItemMenu
import com.enzonic.home.ui.home.ShortcutPicture
import com.enzonic.home.ui.home.Snack
import com.enzonic.home.ui.home.mayName
import com.enzonic.home.ui.open
import com.enzonic.home.ui.openWeb
import com.enzonic.home.ui.rememberPermission
import com.enzonic.home.ui.theme.LocalLook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DecimalFormatSymbols
import java.time.ZoneId

/** As many apps as this when they are listed one per line. */
private const val APP_LINES = 6
private const val SHORTCUT_LIMIT = 5
private const val LIST_LIMIT = 4
private const val CONTACT_DELAY_MS = 120L
private const val SUGGEST_DELAY_MS = 300L

/** A pasted page would be matched against everything on each change and saved with the screen's state. */
private const val LONGEST_QUERY = 500

private val homePages by lazy {
    SettingsPage.entries.map {
        // The prefix keeps "Search" or "Apps" here apart from the Android pages.
        val title = if (it == SettingsPage.MAIN) it.title else "Home: ${it.title}"
        SettingHit(title, pageWords(it), it.key, ofHome = true)
    }
}

/**
 * Universal search: a sum or conversion, apps, the weather, shortcuts, contacts, events, notes, settings pages and the web.
 * The field is at the bottom, the best match right above it, and everything else grows upward.
 */
@Composable
fun SearchOverlay(state: HomeState) = FullPage {
    val graph = state.graph
    val search = graph.search
    val context = state.activity
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val textOnly = LocalLook.current.spec.textOnly

    val config by search.settings.state.collectAsStateWithLifecycle()
    val history by search.history.state.collectAsStateWithLifecycle()
    val all by graph.apps.apps.collectAsStateWithLifecycle()
    val hidden by graph.focus.hidden.collectAsStateWithLifecycle()
    var typed by rememberSaveable { mutableStateOf("") }
    val query = typed.trim()
    val oneRow = config.look == SearchLook.ROW && !textOnly
    val appLimit = if (oneRow) APP_COLUMNS else APP_LINES

    val apps = remember(all, hidden) { all.orEmpty().filter { it.key !in hidden } }
    val opens = remember(history) { history.associate { it.app to it.count } }
    val recent = remember(apps, history, appLimit) {
        val byKey = apps.associateBy { it.key }
        history.mapNotNull { byKey[it.app] }.take(appLimit)
    }
    val appHits = remember(apps, opens, query, appLimit) {
        rankByOpens(apps, query, { it.label }, { it.originalLabel }) { opens[it.key] ?: 0 }
            .ifEmpty { nearMisses(apps, query, { it.label }, { it.originalLabel }) { opens[it.key] ?: 0 } }
            .take(appLimit)
    }

    val published by produceState(emptyList<ShortcutInfo>(), config.shortcuts) {
        value = if (config.shortcuts) withContext(Dispatchers.IO) { graph.apps.allShortcuts() } else emptyList()
    }
    val locked = graph.focus.config.state.collectAsStateWithLifecycle().value.locked
    // Hiding one activity hides every shortcut of its app: a shortcut's name can give it away.
    // Kept apart from the query because asking for a user's serial number is a system call.
    val shortcuts = remember(published, hidden, locked) {
        val secret = hidden.map { it.pkg to it.user }.toSet()
        published.filter {
            val user = graph.apps.serial(it.userHandle)
            (it.`package` to user) !in secret && mayName(it.isDeclaredInManifest, locked, it.`package`, user)
        }
    }
    val shortcutHits = remember(shortcuts, query) {
        if (query.length < 2) emptyList() else rankByOpens(shortcuts, query, { it.label() }) { 0 }.take(SHORTCUT_LIMIT)
    }

    val contactAccess = rememberPermission(Manifest.permission.READ_CONTACTS)
    val wantContacts = config.contacts && contactAccess.granted && query.isNotEmpty()
    var contacts by remember { mutableStateOf("" to emptyList<Contact>()) }
    LaunchedEffect(query, wantContacts) {
        if (!wantContacts) return@LaunchedEffect
        delay(CONTACT_DELAY_MS)
        contacts = query to search.contacts(query)
    }
    // Earlier results that still match stay up while typing so the list doesn't jump.
    val contactHits = if (wantContacts) stillMatching(contacts.second, contacts.first, query) { it.name } else emptyList()

    val lists by graph.feed.lists.state.collectAsStateWithLifecycle()
    val searchLists = config.lists && query.length > 1
    val noteHits = remember(lists, query, searchLists) {
        if (searchLists) rankByOpens(lists.notes, query, { it.text }) { 0 }.take(LIST_LIMIT) else emptyList()
    }
    val taskHits = remember(lists, query, searchLists) {
        if (searchLists) rankByOpens(lists.tasks.filterNot { it.done }, query, { it.text }) { 0 }.take(LIST_LIMIT) else emptyList()
    }
    var note by rememberSaveable { mutableStateOf<String?>(null) }
    var task by rememberSaveable { mutableStateOf<String?>(null) }

    // Until the phone has been asked, only Home's own pages are listed, so Go never opens a page that isn't there.
    val androidPages by produceState(search.knownPages.orEmpty(), config.settings) {
        if (config.settings) value = search.androidPages()
    }
    val settingHits = remember(query, config.settings, androidPages) {
        if (config.settings) matchSettings(androidPages + homePages, query) else emptyList()
    }
    val sum = remember(query, config.calculator) {
        val marks = DecimalFormatSymbols.getInstance()
        if (!config.calculator) return@remember null
        Calculator.answer(query, marks.decimalSeparator, marks.groupingSeparator)
            ?: Units.answer(query, marks.decimalSeparator, marks.groupingSeparator)
    }
    val address = remember(query, config.web) { if (config.web) Web.address(query) else null }
    // Asked once, not on every letter.
    val hasStore = remember(config.web, hidden) {
        val pkg = runCatching { storeSearch("a").resolveActivity(context.packageManager)?.packageName }.getOrNull()
        config.web && pkg != null && hidden.none { it.pkg == pkg }
    }

    val feed by graph.feed.config.state.collectAsStateWithLifecycle()
    val weather = config.weather && asksForWeather(query, feed.place?.name)
    var forecast by rememberSaveable { mutableStateOf(false) }

    // Read once as search opens and matched in memory. Search itself never asks for the calendar.
    val calendarAccess = rememberPermission(Manifest.permission.READ_CALENDAR)
    val wantEvents = config.events && calendarAccess.granted
    val calendar by produceState(emptyList<RawEvent>(), wantEvents, feed.hiddenCalendars, hidden, locked) {
        value = if (wantEvents) {
            withContext(Dispatchers.IO) {
                val app = context.applicationContext
                val own = graph.apps.serial(Process.myUserHandle())
                val kept = (hidden + locked).filter { it.user == own }.map { it.pkg }.toSet()
                if (eventsMayShow(eventOpeners(app), kept)) searchableEvents(app, feed.hiddenCalendars.toSet()) else emptyList()
            }
        } else {
            emptyList()
        }
    }
    suspend fun eventsFor(text: String) = withContext(Dispatchers.Default) {
        matchEvents(calendar, text, ZoneId.systemDefault(), System.currentTimeMillis())
    }
    var events by remember { mutableStateOf("" to emptyList<AgendaEvent>()) }
    LaunchedEffect(calendar, query) { events = query to eventsFor(query) }
    // As with contacts, earlier results that still match stay up. None stay once the calendar is withheld.
    val eventHits = if (wantEvents && calendar.isNotEmpty() && query.length > 1) {
        stillMatching(events.second, events.first, query) { it.event.title }
    } else {
        emptyList()
    }

    // Nothing is asked until the typing pauses, and a new letter cancels the question that is under way.
    val suggest = config.web && config.suggestions && maySuggest(query)
    var suggested by remember { mutableStateOf(config.engine to emptyList<String>()) }
    LaunchedEffect(query, suggest, config.engine, config.unmeteredOnly) {
        if (!suggest) {
            suggested = config.engine to emptyList()
            return@LaunchedEffect
        }
        delay(SUGGEST_DELAY_MS)
        val metered = config.unmeteredOnly && context.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered
        suggested = config.engine to if (metered) emptyList() else search.suggestions(config.engine, query)
    }
    // Earlier ones stay up while typing, but never beside text that would not be sent, or from another engine.
    val suggestions = if (suggest && suggested.first == config.engine) suggested.second else emptyList()

    val present = buildSet {
        if (sum != null) add(Hit.SUM)
        if (appHits.isNotEmpty()) add(Hit.APP)
        if (weather) add(Hit.WEATHER)
        if (shortcutHits.isNotEmpty()) add(Hit.SHORTCUT)
        if (contactHits.isNotEmpty()) add(Hit.CONTACT)
        if (eventHits.isNotEmpty()) add(Hit.EVENT)
        if (noteHits.isNotEmpty()) add(Hit.NOTE)
        if (taskHits.isNotEmpty()) add(Hit.TASK)
        if (settingHits.isNotEmpty()) add(Hit.SETTING)
        if (address != null) add(Hit.ADDRESS)
        if (query.isNotEmpty()) add(Hit.WEB)
    }
    val found = hitsFound(present, config.web)
    val best = found.firstOrNull()

    fun close() {
        focus.clearFocus()
        state.overlay = null
    }

    fun openApp(app: AppInfo, bounds: Rect? = null) {
        state.open(app.key, bounds)
        close()
    }

    /** Opens another app's screen, asking first when that app is locked. */
    fun openScreen(intent: Intent, run: () -> Boolean = { context.open(intent) }) {
        val owner = state.ownerOf(intent)
        val go = { if (!run()) state.show(Snack("Nothing on this phone can open that")) }
        if (owner != null) state.gated(owner, go) else go()
        close()
    }

    fun openPage(url: String) = openScreen(Intent(Intent.ACTION_VIEW, Uri.parse(url))) { context.openWeb(url) }

    fun openShortcut(info: ShortcutInfo) {
        state.openShortcut(info.`package`, info.id, graph.apps.serial(info.userHandle))
        close()
    }

    fun openContact(contact: Contact) = openScreen(Intent(Intent.ACTION_VIEW, contact.card))

    fun openEvent(item: AgendaEvent) {
        val intent = eventIntent(item.event.id)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, item.event.begin)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, item.event.end)
        state.openIntent(intent, "No calendar app found")
        close()
    }

    fun openSetting(hit: SettingHit) {
        if (hit.ofHome) {
            state.openSettings(hit.target)
            close()
        } else {
            openScreen(Intent(hit.target))
        }
    }

    fun copy(answer: String) {
        val copied = runCatching {
            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Answer", answer))
        }.isSuccess
        state.show(Snack(if (copied) "Copied $answer" else "The answer could not be copied"))
    }

    fun showForecast() {
        if (feed.place == null) {
            state.openSettings(SettingsPage.FEED.key)
        } else {
            focus.clearFocus()
            keyboard?.hide()
            forecast = true
        }
    }

    fun openHit(hit: Hit?) {
        when (hit) {
            Hit.SUM -> sum?.let(::copy)
            Hit.APP -> openApp(appHits.first())
            Hit.WEATHER -> showForecast()
            Hit.SHORTCUT -> openShortcut(shortcutHits.first())
            Hit.CONTACT -> openContact(contactHits.first())
            Hit.EVENT -> openEvent(eventHits.first())
            Hit.NOTE -> note = noteHits.first().id
            Hit.TASK -> task = taskHits.first().id
            Hit.SETTING -> openSetting(settingHits.first())
            Hit.ADDRESS -> address?.let(::openPage)
            Hit.WEB -> openPage(config.engine.url(query))
            null -> Unit
        }
    }

    fun openFirst() {
        // Before the apps have loaded, a name would wrongly go to the web.
        if (query.isEmpty() || all == null) return
        // Events still being matched hold Go back the same way contacts do.
        val pending = (wantContacts && contacts.first != query) || (wantEvents && events.first != query)
        if (!waitsForContacts(found, pending)) return openHit(best)
        state.scope.launch {
            val contact = if (wantContacts) search.contacts(query).firstOrNull() else null
            val event = if (wantEvents) eventsFor(query).firstOrNull() else null
            if (state.overlay == null || typed.trim() != query) return@launch
            when {
                contact != null -> openContact(contact)
                event != null -> openEvent(event)
                else -> openHit(found.firstOrNull { it != Hit.CONTACT && it != Hit.EVENT })
            }
        }
    }

    // The item menu can open apps too. Whatever took over the screen, search is finished.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { state.overlay = null }

    val field = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { field.requestFocus() }
        keyboard?.show()
    }
    val list = rememberLazyListState()
    // A better match that arrives late goes in below what is on screen, so go back down to it. Suggestions come in at the top.
    LaunchedEffect(query, sum, appHits, weather, shortcutHits, contactHits, eventHits, noteHits, taskHits, settingHits) { list.scrollToItem(0) }

    fun hold(app: AppInfo, bounds: Rect) {
        focus.clearFocus()
        keyboard?.hide()
        state.menu = ItemMenu(AppItem(app = app.key), bounds, placed = false)
    }

    fun LazyListScope.appRows(shown: List<AppInfo>, markFirst: Boolean) {
        if (oneRow) {
            item(key = "apps") { AppRow(state, shown, markFirst, ::openApp, ::hold) }
        } else {
            items(shown.size, key = { "app ${shown[it].key}" }) { i -> AppLine(state, shown[i], markFirst && i == 0, ::openApp, ::hold) }
        }
    }

    // The list runs from the bottom up, so a title is added after the rows it names.
    fun LazyListScope.title(text: String) = item(key = "title $text") { SectionTitle(text) }

    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding().navigationBarsPadding()) {
        if (all == null) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            LazyColumn(Modifier.fillMaxWidth().weight(1f), list, PaddingValues(top = 16.dp), reverseLayout = true) {
                if (query.isEmpty()) {
                    if (recent.isNotEmpty()) {
                        appRows(recent, false)
                        title("Recent")
                    } else {
                        item(key = "hint") { EmptyNote("Type the name of an app, contact or setting, or a sum") }
                    }
                    return@LazyColumn
                }
                if (sum != null) item(key = "sum") { SumCard(query, sum, best == Hit.SUM) { copy(sum) } }
                if (appHits.isNotEmpty()) {
                    appRows(appHits, best == Hit.APP)
                    title("Apps")
                }
                if (weather) item(key = "weather") {
                    val marked = best == Hit.WEATHER
                    val card = Modifier.fillMaxWidth().padding(horizontal = CARD_MARGIN, vertical = 4.dp)
                        .semantics { if (marked) stateDescription = "Best match" }
                    val shape = MaterialTheme.shapes.large
                    val scheme = MaterialTheme.colorScheme
                    val color = if (marked) scheme.surfaceContainerHighest else scheme.surfaceContainer
                    if (feed.place == null) {
                        // The note inside has its own button, so the card around it is not one.
                        Surface(card, shape, color) { Weather(state, full = false, Modifier.padding(CARD_PADDING)) }
                    } else {
                        // The compact forecast fills the height it is given, and a list gives no limit.
                        val height = 96.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
                        Surface(::showForecast, card, shape = shape, color = color) {
                            Weather(state, full = false, Modifier.padding(CARD_PADDING).heightIn(max = height), opens = true)
                        }
                    }
                }
                if (shortcutHits.isNotEmpty()) {
                    items(shortcutHits.size, key = { "shortcut $it" }) { i ->
                        val info = shortcutHits[i]
                        val marked = best == Hit.SHORTCUT && i == 0
                        ActionRow(
                            info.label(),
                            Modifier.bestMatch(marked),
                            detail = apps.firstOrNull { it.key.pkg == info.`package` }?.label,
                            horizontal = rowPadding(marked),
                            trailing = { ShortcutPicture(state, info) },
                        ) { openShortcut(info) }
                    }
                    title("Shortcuts")
                }
                if (contactHits.isNotEmpty()) {
                    item(key = "contacts") {
                        ContactCard(
                            contactHits,
                            best == Hit.CONTACT,
                            ::openContact,
                            onCall = { openScreen(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", it, null))) },
                            onMessage = { openScreen(Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", it, null))) },
                        )
                    }
                    title("Contacts")
                } else if (config.contacts && !contactAccess.granted && config.offerContacts) {
                    item(key = "allow contacts") {
                        ActionRow(
                            "Search your contacts too",
                            icon = Glyphs.Person,
                            detail = "Names stay on this phone",
                            trailing = {
                                TextButton(contactAccess.ask) { Text("Allow") }
                                val dismiss = { search.settings.update { it.copy(offerContacts = false) } }
                                GlyphButton(Glyphs.Close, "Don't show this again", dismiss)
                            },
                            onClick = null,
                        )
                    }
                }
                if (eventHits.isNotEmpty()) {
                    items(eventHits.size, key = { "event ${eventHits[it].event.id}" }) { i ->
                        val hit = eventHits[i]
                        val marked = best == Hit.EVENT && i == 0
                        val day = today(System.currentTimeMillis())
                        val time = eventWhen(hit, { dayName(it, day) }, { formatDate(it, "dMMM") }, { formatTime(context, it) })
                        ActionRow(
                            hit.event.title,
                            Modifier.bestMatch(marked),
                            icon = Glyphs.Calendar,
                            detail = listOfNotNull(time, hit.event.place).joinToString(", "),
                            horizontal = rowPadding(marked),
                        ) { openEvent(hit) }
                    }
                    title("Events")
                }
                if (noteHits.isNotEmpty() || taskHits.isNotEmpty()) {
                    items(noteHits.size, key = { "note ${noteHits[it].id}" }) { i ->
                        val hit = noteHits[i]
                        val marked = best == Hit.NOTE && i == 0
                        ActionRow(
                            noteTitle(hit.text),
                            Modifier.bestMatch(marked),
                            icon = Glyphs.Note,
                            detail = notePreview(hit.text).take(80).ifEmpty { null },
                            horizontal = rowPadding(marked),
                        ) { note = hit.id }
                    }
                    items(taskHits.size, key = { "task ${taskHits[it].id}" }) { i ->
                        val hit = taskHits[i]
                        val marked = best == Hit.TASK && i == 0
                        val mark = Modifier.bestMatch(marked)
                        ActionRow(hit.text, mark, icon = Glyphs.Tasks, horizontal = rowPadding(marked)) { task = hit.id }
                    }
                    title("Notes and tasks")
                }
                if (settingHits.isNotEmpty()) {
                    items(settingHits.size, key = { "setting ${settingHits[it].title}" }) { i ->
                        val hit = settingHits[i]
                        val marked = best == Hit.SETTING && i == 0
                        ActionRow(hit.title, Modifier.bestMatch(marked), icon = Glyphs.Settings, horizontal = rowPadding(marked)) {
                            openSetting(hit)
                        }
                    }
                    title("Settings")
                }
                if (config.web) {
                    if (address != null) item(key = "address") {
                        val marked = best == Hit.ADDRESS
                        ActionRow("Open $query", Modifier.bestMatch(marked), icon = Glyphs.Globe, horizontal = rowPadding(marked)) {
                            openPage(address)
                        }
                    }
                    item(key = "web") {
                        val marked = best == Hit.WEB
                        ActionRow(
                            "Search the web for “$query”",
                            Modifier.bestMatch(marked),
                            icon = Glyphs.Search,
                            detail = config.engine.title,
                            horizontal = rowPadding(marked),
                        ) { openPage(config.engine.url(query)) }
                    }
                    items(suggestions.size, key = { "suggestion ${suggestions[it]}" }) { i ->
                        val text = suggestions[i]
                        ActionRow(text, icon = Glyphs.Search) { openPage(config.engine.url(text)) }
                    }
                    if (hasStore) item(key = "store") {
                        ActionRow("Search in Play Store", icon = Glyphs.Download) { openScreen(storeSearch(query)) }
                    }
                    title("Web")
                } else if (found.isEmpty()) {
                    item(key = "nothing") {
                        EmptyNote("Nothing found for “$query”. Try fewer letters.") {
                            TextButton({ typed = "" }) { Text("Clear", color = MaterialTheme.colorScheme.primary) }
                        }
                    }
                }
            }
        }
        FilterField(
            typed,
            { typed = it.take(LONGEST_QUERY) },
            "Search",
            // With a keyboard, Up leaves the field for the results and Escape leaves search.
            Modifier.focusRequester(field).onPreviewKeyEvent {
                if (it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (it.key) {
                    Key.DirectionUp -> focus.moveFocus(FocusDirection.Up)
                    Key.Escape -> {
                        close()
                        true
                    }
                    else -> false
                }
            },
            // Not ::openFirst: two references to a local function are equal whatever they captured, so the field
            // would keep the first one, which saw nothing typed. An object is new each time.
            object : () -> Unit {
                override fun invoke() = openFirst()
            },
        )
    }
    if (forecast) {
        BackHandler { forecast = false }
        BottomPanel({ forecast = false }) { Weather(state, full = true, Modifier.padding(horizontal = Edge)) }
    }
    note?.let { id -> NoteEditor(state, id) { note = null } }
    task?.let { id -> lists.tasks.firstOrNull { it.id == id }?.let { TaskEditor(state, it) { task = null } } }
}

private fun storeSearch(query: String) = Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=${Uri.encode(query)}&c=apps"))

private fun ShortcutInfo.label(): String = (shortLabel ?: longLabel ?: "").toString()
