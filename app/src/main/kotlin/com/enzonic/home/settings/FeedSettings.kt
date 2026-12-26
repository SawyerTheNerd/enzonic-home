package com.enzonic.home.settings

import android.Manifest
import android.location.Geocoder
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.feed.CalendarInfo
import com.enzonic.home.feed.FeedCard
import com.enzonic.home.feed.FeedRepository
import com.enzonic.home.feed.Place
import com.enzonic.home.feed.calendarList
import com.enzonic.home.feed.roughPlace
import com.enzonic.home.feed.roundCoordinate
import com.enzonic.home.feed.searchPlaces
import com.enzonic.home.graph
import com.enzonic.home.ui.ActionRow
import com.enzonic.home.ui.Edge
import com.enzonic.home.ui.GlyphButton
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.SectionTitle
import com.enzonic.home.ui.SwitchRow
import com.enzonic.home.ui.feed.inFahrenheit
import com.enzonic.home.ui.rememberPermission
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val suggestions = listOf(
    "BBC News" to "https://feeds.bbci.co.uk/news/rss.xml",
    "NPR" to "https://feeds.npr.org/1001/rss.xml",
    "The Verge" to "https://www.theverge.com/rss/index.xml",
    "Ars Technica" to "https://feeds.arstechnica.com/arstechnica/index",
)

private val margin = Modifier.padding(horizontal = Edge)

/** What the daily feed shows and where its information comes from. */
@Composable
fun FeedSettings(host: SettingsActivity) {
    val feed = host.graph.feed
    Column(Modifier.fillMaxWidth()) {
        Cards(feed)
        PlaceChoice(feed)
        Calendars(feed)
        val config by feed.config.state.collectAsStateWithLifecycle()
        // News has no panel for the home pages, so its sources only matter while the feed shows it.
        if (FeedCard.NEWS !in config.off) Sources(feed)
    }
}

@Composable
private fun Line(text: String) = Text(
    text,
    margin.padding(vertical = 4.dp),
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
private fun Cards(feed: FeedRepository) {
    val config by feed.config.state.collectAsStateWithLifecycle()
    SectionTitle("On the feed")
    val cards = config.cards()
    cards.forEachIndexed { index, card: FeedCard ->
        Row(margin.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(card.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            GlyphButton(Glyphs.Up, "Move ${card.title} up", { feed.config.update { it.move(card, -1) } }, enabled = index > 0)
            GlyphButton(Glyphs.Down, "Move ${card.title} down", { feed.config.update { it.move(card, 1) } }, enabled = index < cards.lastIndex)
            Switch(
                card !in config.off,
                { on -> feed.config.update { it.copy(off = if (on) it.off - card else it.off + card) } },
                Modifier.padding(start = 8.dp).semantics { contentDescription = "Show ${card.title}" },
            )
        }
    }
}

@Composable
private fun PlaceChoice(feed: FeedRepository) {
    val context = LocalContext.current.applicationContext
    val config by feed.config.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val search = remember { Geocoder.isPresent() }
    var query by rememberSaveable { mutableStateOf("") }
    var latitude by rememberSaveable { mutableStateOf("") }
    var longitude by rememberSaveable { mutableStateOf("") }
    var found by remember { mutableStateOf(emptyList<Place>()) }
    var status by remember { mutableStateOf<String?>(null) }
    val focus = LocalFocusManager.current

    fun choose(place: Place) {
        feed.config.update { it.copy(place = place) }
        found = emptyList()
        status = null
    }

    fun locate() {
        status = "Finding your location"
        scope.launch {
            val place = roughPlace(context)
            if (place == null) status = "Android can't tell where you are. Turn location on and try again, or type a place."
            else choose(place)
        }
    }

    val location = rememberPermission(Manifest.permission.ACCESS_COARSE_LOCATION)

    SectionTitle("Weather")
    Line(config.place?.let { "Showing ${it.name}" } ?: "No place set")

    if (search) {
        fun find() {
            if (query.isBlank()) return
            focus.clearFocus()
            status = "Searching"
            scope.launch {
                val result = searchPlaces(context, query.trim())
                found = result.orEmpty()
                status = when {
                    result == null -> "The search failed. Check your connection and try again."
                    result.isEmpty() -> "No place by that name. Try a nearby town."
                    else -> null
                }
            }
        }
        Row(margin.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                query,
                { query = it },
                Modifier.weight(1f),
                label = { Text("Town or city") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { find() }),
            )
            GlyphButton(Glyphs.Search, "Search for the place", { find() })
        }
        found.forEach { place -> ActionRow(place.name) { choose(place) } }
    } else {
        Line("This phone can't search for places. Type coordinates, for example 59.91 and 10.75.")
        val numbers = KeyboardOptions(keyboardType = KeyboardType.Text)
        Row(margin.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(latitude, { latitude = it }, Modifier.weight(1f), label = { Text("Latitude") }, singleLine = true, keyboardOptions = numbers)
            OutlinedTextField(longitude, { longitude = it }, Modifier.weight(1f), label = { Text("Longitude") }, singleLine = true, keyboardOptions = numbers)
        }
        ActionRow("Use these coordinates") {
            focus.clearFocus()
            val lat = latitude.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in -90.0..90.0 }
            val lon = longitude.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in -180.0..180.0 }
            if (lat == null || lon == null) status = "Latitude runs from -90 to 90 and longitude from -180 to 180"
            else choose(Place("${roundCoordinate(lat)}, ${roundCoordinate(lon)}", roundCoordinate(lat), roundCoordinate(lon)))
        }
    }
    status?.let { Line(it) }

    ActionRow(
        if (location.granted) "Use my rough location" else "Allow rough location",
        detail = "To set the forecast to where you are".takeIf { !location.granted },
    ) {
        if (location.granted) locate() else location.ask()
    }
    if (config.place != null) ActionRow("Remove place") { feed.config.update { it.copy(place = null) } }

    val fahrenheit = config.inFahrenheit()
    SwitchRow("Fahrenheit", fahrenheit, "Off shows Celsius") { on -> feed.config.update { it.copy(fahrenheit = on) } }
    Line("Weather data from MET Norway, licensed CC BY 4.0. Home sends it only your place, rounded to two decimals.")
    if (search) Line("Searching for a place, or naming your location, uses the phone's own address lookup service.")
}

@Composable
private fun Calendars(feed: FeedRepository) {
    val context = LocalContext.current.applicationContext
    val config by feed.config.state.collectAsStateWithLifecycle()
    val access = rememberPermission(Manifest.permission.READ_CALENDAR)
    SectionTitle("Calendars")
    if (!access.granted) {
        ActionRow("Allow the calendar", detail = "So your next events can show", onClick = access.ask)
        return
    }
    val calendars by produceState<List<CalendarInfo>?>(null) { value = withContext(Dispatchers.IO) { calendarList(context) } }
    val list = calendars
    if (list == null) Line("Loading calendars")
    else if (list.isEmpty()) Line("No calendars on this phone. Set one up in your calendar app.")
    list?.forEach { calendar ->
        SwitchRow(calendar.name, calendar.id !in config.hiddenCalendars, calendar.account.takeIf { it.isNotEmpty() }) { on ->
            feed.config.update {
                it.copy(hiddenCalendars = if (on) it.hiddenCalendars - calendar.id else it.hiddenCalendars + calendar.id)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Sources(feed: FeedRepository) {
    val config by feed.config.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var address by rememberSaveable { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    val focus = LocalFocusManager.current
    var adding by remember { mutableStateOf(false) }

    fun add(url: String) {
        if (url.isBlank() || adding) return
        // The answer shows under the field, which the keyboard would cover.
        focus.clearFocus()
        adding = true
        status = "Looking for the feed"
        scope.launch {
            status = feed.addSource(url)
            if (status == null) address = ""
            adding = false
        }
    }

    SectionTitle("News feeds")
    config.sources.forEach { source ->
        Row(margin.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                Text(source.title, style = MaterialTheme.typography.bodyLarge)
                Text(source.url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            GlyphButton(Glyphs.Trash, "Remove ${source.title}", { feed.config.update { it.copy(sources = it.sources - source) } })
        }
    }
    Row(margin.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            address,
            { address = it },
            Modifier.weight(1f),
            label = { Text("Feed or website address") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { add(address) }),
        )
        GlyphButton(Glyphs.Plus, "Add feed", { add(address) }, enabled = !adding && address.isNotBlank())
    }
    status?.let { Line(it) }
    val open = suggestions.filter { (_, url) -> config.sources.none { it.url == url } }
    if (open.isNotEmpty()) {
        FlowRow(margin, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            open.forEach { (name, url) -> AssistChip(onClick = { add(url) }, label = { Text(name) }, enabled = !adding) }
        }
    }
    Line("News is fetched straight from the feeds you add, and nothing else about you is sent.")
}
