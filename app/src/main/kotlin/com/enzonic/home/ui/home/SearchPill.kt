package com.enzonic.home.ui.home

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.feed.Sky
import com.enzonic.home.feed.WeatherCache
import com.enzonic.home.feed.currentPoint
import com.enzonic.home.feed.degrees
import com.enzonic.home.feed.describeSymbol
import com.enzonic.home.feed.forecastUrl
import com.enzonic.home.feed.skyOf
import com.enzonic.home.model.BarStyle
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.feed.WhileVisible
import com.enzonic.home.ui.feed.inFahrenheit
import com.enzonic.home.ui.feed.rememberNow
import com.enzonic.home.ui.theme.LocalLook

/** The way into search, drawn the way the user chose, with the weather at its end if wanted. */
@Composable
fun SearchPill(state: HomeState, modifier: Modifier = Modifier) {
    val look = LocalLook.current
    val style = look.choice.pages.barStyle
    // Everything but the filled bar lies straight on the wallpaper.
    val onWallpaper = look.onBackdrop
    val shape = if (style == BarStyle.LINE) RectangleShape else CircleShape
    Surface(
        modifier.fillMaxWidth().heightIn(min = 48.dp).then(
            when (style) {
                BarStyle.OUTLINE -> Modifier.border(1.5.dp, onWallpaper.copy(alpha = 0.6f), shape)
                BarStyle.LINE -> Modifier.drawBehind {
                    drawLine(onWallpaper.copy(alpha = 0.6f), Offset(0f, size.height), Offset(size.width, size.height), 1.5.dp.toPx())
                }
                else -> Modifier
            },
        ),
        shape = shape,
        color = when (style) {
            BarStyle.FILLED -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f)
            BarStyle.GLASS -> onWallpaper.copy(alpha = 0.16f)
            BarStyle.OUTLINE, BarStyle.LINE -> Color.Transparent
        },
        contentColor = if (style == BarStyle.FILLED) MaterialTheme.colorScheme.onSurfaceVariant else onWallpaper,
    ) {
        Row(
            Modifier.clickable(role = Role.Button) { state.overlay = Overlay.Search }
                .padding(horizontal = if (style == BarStyle.LINE) 4.dp else 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Glyphs.Search, null, Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Text(
                "Search apps, contacts and more",
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (look.choice.pages.barWeather) BarWeather(state)
        }
    }
}

/** The temperature now, for the place chosen for the feed. Nothing until there is a place and a forecast. */
@Composable
private fun BarWeather(state: HomeState) {
    val feed = state.graph.feed
    val config by feed.config.state.collectAsStateWithLifecycle()
    val cache by feed.weather.collectAsStateWithLifecycle(WeatherCache())
    val place = config.place ?: return
    val url = forecastUrl(place.lat, place.lon)
    WhileVisible(url) { feed.refreshWeather() }
    val now = rememberNow()
    val point = cache.takeIf { it.key == url }?.let { currentPoint(it.points, now) } ?: return
    val temperature = degrees(point.temp, config.inFahrenheit())
    val said = "Weather, $temperature, ${describeSymbol(point.symbol)}"
    Row(
        Modifier.padding(start = 12.dp).clearAndSetSemantics { contentDescription = said },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(picture(skyOf(point.symbol)), null, Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text(temperature, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

private fun picture(sky: Sky) = when (sky) {
    Sky.CLEAR -> Glyphs.Sun
    Sky.CLEAR_NIGHT -> Glyphs.Moon
    Sky.CLOUD -> Glyphs.Cloud
    Sky.FOG -> Glyphs.Fog
    Sky.RAIN -> Glyphs.Rain
    Sky.SLEET, Sky.SNOW -> Glyphs.Snow
    Sky.STORM -> Glyphs.Storm
}
