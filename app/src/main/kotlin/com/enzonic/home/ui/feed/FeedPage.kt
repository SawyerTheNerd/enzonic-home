package com.enzonic.home.ui.feed

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.feed.FeedCard
import com.enzonic.home.ui.Edge
import com.enzonic.home.ui.GlyphButton
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.focus.ScreenTimePanel
import com.enzonic.home.ui.home.HomeState
import com.enzonic.home.ui.home.Overlay
import com.enzonic.home.ui.notifications.MediaPanel
import com.enzonic.home.ui.theme.LocalLook

/** The page left of the first home page: one page for the day, in the groups the user chose, straight on the backdrop. */
@Composable
fun FeedPage(state: HomeState, modifier: Modifier) {
    val config by state.graph.feed.config.state.collectAsStateWithLifecycle()
    val shown = config.shownCards()
    // Held here rather than in the rows, which come and go as the list scrolls.
    val upcoming = if (FeedCard.AGENDA in shown) rememberUpcoming(state) else null
    val news = if (FeedCard.NEWS in shown) rememberNews(state, state.onFeed) else null
    var headlines by rememberSaveable { mutableIntStateOf(10) }
    val place = config.place
    if (FeedCard.WEATHER in shown && place != null) WhileVisible(place, state.onFeed) { state.graph.feed.refreshWeather() }

    CompositionLocalProvider(LocalBare provides true, LocalContentColor provides LocalLook.current.onBackdrop) {
        LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp)) {
            item("header") { Header(state) }
            shown.forEach { card ->
                if (card == FeedCard.NEWS) {
                    if (news != null) newsRows(state, news, headlines) { headlines += 10 }
                } else {
                    item(card.name) {
                        val line = Modifier.fillMaxWidth().padding(start = Edge, end = Edge, top = 24.dp)
                        // The header of a list brings its own button, which sits closer to the edge.
                        val list = Modifier.fillMaxWidth().padding(start = Edge, end = 12.dp, top = 24.dp)
                        when (card) {
                            FeedCard.WEATHER -> Weather(state, full = true, modifier = line, active = false)
                            FeedCard.AGENDA -> if (upcoming != null) {
                                Column(line) {
                                    GroupHeader("Agenda")
                                    Agenda(state, full = true, upcoming = upcoming)
                                }
                            }
                            FeedCard.TASKS -> Tasks(state, full = true, modifier = list)
                            FeedCard.NOTES -> Notes(state, full = true, modifier = list)
                            FeedCard.MEDIA -> MediaPanel(state, line)
                            FeedCard.SCREEN_TIME -> ScreenTimePanel(state, line)
                            FeedCard.NEWS -> Unit
                        }
                    }
                }
            }
            if (shown.isEmpty()) {
                item("nothing") {
                    PanelNote("Everything on the feed is off", Modifier.padding(horizontal = Edge, vertical = 24.dp), "Feed settings") {
                        state.openSettings("feed")
                    }
                }
            }
        }
    }
}

/** The date large, with the buttons on a row of their own so large text has the whole width. */
@Composable
private fun Header(state: HomeState) {
    val now = rememberNow()
    Column(Modifier.fillMaxWidth()) {
        Text(
            formatDate(today(now), "EEEEdMMMM"),
            Modifier.padding(horizontal = Edge).semantics { heading() },
            style = MaterialTheme.typography.headlineLarge.copy(fontFamily = LocalLook.current.spec.display).onPanel(),
        )
        // The glyphs are inset in their touch targets, so the row starts short of the left line.
        Row(Modifier.padding(start = Edge - 12.dp), verticalAlignment = Alignment.CenterVertically) {
            GlyphButton(Glyphs.Search, "Search", { state.overlay = Overlay.Search })
            val waiting = state.graph.notifications.notices.collectAsStateWithLifecycle().value.isNotEmpty()
            Box {
                GlyphButton(Glyphs.Bell, if (waiting) "Notifications, some waiting" else "Notifications", { state.overlay = Overlay.Notifications })
                if (waiting) Box(Modifier.align(Alignment.TopEnd).padding(10.dp).size(8.dp).background(panelInk(), CircleShape))
            }
            GlyphButton(Glyphs.Settings, "Feed settings", { state.openSettings("feed") })
        }
    }
}
