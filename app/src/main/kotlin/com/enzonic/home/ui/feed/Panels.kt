package com.enzonic.home.ui.feed

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import com.enzonic.home.model.PanelKind
import com.enzonic.home.ui.focus.ScreenTimePanel
import com.enzonic.home.ui.home.HomeState
import com.enzonic.home.ui.home.SearchPill
import com.enzonic.home.ui.notifications.MediaPanel
import com.enzonic.home.ui.theme.LocalLook

/** What goes inside a panel on a home page. The page owns the card, the size and the long press. */
@Composable
fun PanelContent(kind: PanelKind, state: HomeState, modifier: Modifier) {
    val look = LocalLook.current
    val bare = !look.spec.cards || kind == PanelKind.CLOCK || kind == PanelKind.SEARCH
    CompositionLocalProvider(
        LocalBare provides bare,
        LocalContentColor provides if (bare) look.onBackdrop else MaterialTheme.colorScheme.onSurface,
    ) {
        val box = modifier.clipToBounds()
        when (kind) {
            PanelKind.CLOCK -> ClockPanel(state, box)
            PanelKind.WEATHER -> Weather(state, full = false, box)
            PanelKind.AGENDA -> Agenda(state, full = false, box)
            PanelKind.TASKS -> Tasks(state, full = false, box)
            PanelKind.NOTES -> Notes(state, full = false, box)
            PanelKind.BATTERY -> BatteryPanel(box)
            PanelKind.MEDIA -> MediaPanel(state, modifier)
            PanelKind.SCREEN_TIME -> ScreenTimePanel(state, modifier)
            PanelKind.SEARCH -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                SearchPill(state, Modifier.fillMaxWidth())
            }
        }
    }
}
