package com.enzonic.home.ui.feed

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.min
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.feed.DayWeather
import com.enzonic.home.feed.Sky
import com.enzonic.home.feed.WeatherCache
import com.enzonic.home.feed.WeatherPoint
import com.enzonic.home.feed.WeatherProblem
import com.enzonic.home.feed.agoText
import com.enzonic.home.feed.currentPoint
import com.enzonic.home.feed.dailyWeather
import com.enzonic.home.feed.degrees
import com.enzonic.home.feed.describeSymbol
import com.enzonic.home.feed.forecastUrl
import com.enzonic.home.feed.skyOf
import com.enzonic.home.feed.upcomingPoints
import com.enzonic.home.ui.Edge
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.PageHeader
import com.enzonic.home.ui.home.HomeState
import java.time.ZoneId

private fun glyph(sky: Sky): ImageVector = when (sky) {
    Sky.CLEAR -> Glyphs.Sun
    Sky.CLEAR_NIGHT -> Glyphs.Moon
    Sky.CLOUD -> Glyphs.Cloud
    Sky.FOG -> Glyphs.Fog
    Sky.RAIN -> Glyphs.Rain
    Sky.SLEET, Sky.SNOW -> Glyphs.Snow
    Sky.STORM -> Glyphs.Storm
}

/**
 * The forecast: a few figures in a panel, with the hours and, on request, the days ahead when [full].
 * A tap on the panel shows the full one, unless what it sits in [opens] something itself.
 */
@Composable
internal fun Weather(state: HomeState, full: Boolean, modifier: Modifier = Modifier, active: Boolean = true, opens: Boolean = false) {
    val feed = state.graph.feed
    val config by feed.config.state.collectAsStateWithLifecycle()
    val cache by feed.weather.collectAsStateWithLifecycle(null as WeatherCache?)
    var ahead by rememberSaveable { mutableStateOf(false) }
    var whole by rememberSaveable { mutableStateOf(false) }
    val place = config.place
    val box = if (full) modifier.fillMaxWidth() else modifier.fillMaxSize()
    if (place == null) {
        PanelNote("No place for the weather yet", box, "Set your place") { state.openSettings("feed") }
        return
    }
    WhileVisible(place, active) { feed.refreshWeather() }
    val now = rememberNow()
    val zone = ZoneId.systemDefault()
    val shown = cache?.takeIf { it.key == forecastUrl(place.lat, place.lon) }
    val point = shown?.let { currentPoint(it.points, now) }
    val days = shown?.let { dailyWeather(it.points, zone) }.orEmpty().filter { it.date >= today(now) }
    if (shown == null || point == null || days.isEmpty()) {
        PanelNote(
            when (shown?.problem) {
                WeatherProblem.OFFLINE -> "Couldn't get the forecast. Check your connection."
                WeatherProblem.SERVER -> "MET Norway isn't answering. Home will try again later."
                null -> if (shown?.points?.isNotEmpty() == true) "The saved forecast is out of date" else "Loading forecast"
            },
            box,
        )
        return
    }
    val fahrenheit = config.inFahrenheit()
    val day = days.first()
    val stale = if (shown.problem != null || now - shown.fetchedAt > 3 * 3_600_000L) "Updated ${agoText(now - shown.fetchedAt)}" else null
    val typography = MaterialTheme.typography
    val sky = describeSymbol(point.symbol)
    val range = "High ${degrees(day.high, fahrenheit)}, low ${degrees(day.low, fahrenheit)}"

    BoxWithConstraints(box) {
        val wide = maxWidth >= 200.dp
        val tall = !full && wide && maxHeight >= 220.dp
        val roomForIcon = maxWidth >= 100.dp
        val figure = atMost(typography.displaySmall.fontSize, if (full) 72.dp else min(maxWidth / 2.6f, maxHeight * 0.6f))
        val temperature = typography.displaySmall.copy(fontSize = figure, lineHeight = figure * 1.15f).onPanel()
        val head: @Composable () -> Unit = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (roomForIcon) Icon(glyph(skyOf(point.symbol)), null, Modifier.size(32.dp))
                Text(degrees(point.temp, fahrenheit), style = temperature, maxLines = 1, softWrap = false)
                // Beside the figure where there is width, which also makes a short, wide panel useful.
                if (wide) {
                    Column(Modifier.padding(start = 8.dp)) {
                        Text(sky, style = typography.bodyMedium.onPanel(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(range, style = typography.bodySmall.onPanel(), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(stale ?: place.name, style = typography.labelMedium.onPanel(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        val below: @Composable () -> Unit = {
            Text(sky, style = typography.bodySmall.onPanel(), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(range, style = typography.bodySmall.onPanel(), maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (stale != null) Text(stale, style = typography.labelSmall.onPanel(), maxLines = 1)
        }
        if (full) {
            Column {
                Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
                    head()
                    if (!wide) below()
                }
                Hours(state, upcomingPoints(shown.points, now, 8), fahrenheit)
                if (days.size > 1) {
                    Text(
                        if (ahead) "Hide next days" else "Show next days",
                        Modifier
                            .clickable(role = Role.Button) { ahead = !ahead }
                            .heightIn(min = 48.dp)
                            .wrapContentHeight()
                            .semantics { stateDescription = if (ahead) "Shown" else "Hidden" },
                        style = typography.labelLarge.onPanel(),
                    )
                }
                if (ahead) days.drop(1).take(5).forEach { DayRow(it, fahrenheit) }
                Text("Forecast from MET Norway", style = typography.labelSmall.onPanel())
            }
        } else {
            val press = if (opens) Modifier else Modifier.clickable(onClickLabel = "Show the forecast", role = Role.Button) { whole = true }
            Fit(Modifier.fillMaxSize().then(press).semantics(mergeDescendants = true) {}, centred = !tall) {
                head()
                if (!wide) below()
                if (tall) {
                    Hours(state, upcomingPoints(shown.points, now, 8), fahrenheit)
                    days.drop(1).take(5).forEach { DayRow(it, fahrenheit) }
                    Text("Forecast from MET Norway", style = typography.labelSmall.onPanel())
                }
            }
        }
    }
    // A panel only has room for a part; a tap on it shows everything the feed does.
    if (whole) {
        FeedDialog(state, { whole = false }) {
            PageHeader("Weather", { whole = false })
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Edge)) {
                Weather(state, full = true, active = false)
            }
        }
    }
}

/** As many of the coming hours as fit side by side. Not scrolled, so a swipe still turns the page. */
@Composable
private fun Hours(state: HomeState, hours: List<WeatherPoint>, fahrenheit: Boolean) {
    val typography = MaterialTheme.typography
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        val each = with(LocalDensity.current) { max(48.dp, typography.labelSmall.fontSize.toDp() * 5.5f) }
        val count = (maxWidth / each).toInt().coerceAtLeast(1)
        Row {
            hours.take(count).forEach { hour ->
                Column(Modifier.width(each).semantics(mergeDescendants = true) {}) {
                    Text(formatTime(state.activity, hour.time), style = typography.labelSmall.onPanel(), maxLines = 1)
                    Icon(glyph(skyOf(hour.symbol)), describeSymbol(hour.symbol), Modifier.padding(vertical = 4.dp).size(20.dp))
                    Text(degrees(hour.temp, fahrenheit), style = typography.bodyMedium.onPanel(), maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun DayRow(next: DayWeather, fahrenheit: Boolean) {
    val style = MaterialTheme.typography.bodyMedium.onPanel()
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(formatDate(next.date, "EEEd"), Modifier.weight(1f), style = style, maxLines = 1)
        Icon(glyph(skyOf(next.symbol)), describeSymbol(next.symbol), Modifier.size(20.dp))
        Text("${degrees(next.high, fahrenheit)} / ${degrees(next.low, fahrenheit)}", style = style, maxLines = 1)
    }
}
