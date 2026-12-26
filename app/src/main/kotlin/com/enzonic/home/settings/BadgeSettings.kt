package com.enzonic.home.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.graph
import com.enzonic.home.model.Appearance
import com.enzonic.home.model.BadgeColour
import com.enzonic.home.model.BadgeLook
import com.enzonic.home.model.BadgeStyle
import com.enzonic.home.model.Corner
import com.enzonic.home.ui.ActionRow
import com.enzonic.home.ui.ChoiceRow
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.SliderRow
import com.enzonic.home.ui.SwitchRow
import com.enzonic.home.ui.home.ItemBadge
import com.enzonic.home.ui.home.ItemIcon
import com.enzonic.home.ui.rememberNotificationAccess
import com.enzonic.home.ui.theme.LocalLook
import kotlin.math.roundToInt

@Composable
fun BadgeSettings(host: SettingsActivity) {
    val graph = host.graph
    val appearance by graph.appearance.state.collectAsStateWithLifecycle()
    val look = appearance.badges
    fun edit(change: (BadgeLook) -> BadgeLook) = graph.appearance.update { it.copy(badges = change(it.badges)) }

    // Made-up counts, one of them over 99, so every choice shows without waiting for a notification.
    val apps = rememberSampleApps(graph, 2)
    Row(
        Modifier.fillMaxWidth().padding(vertical = 20.dp).clearAndSetSemantics {
            contentDescription = if (look.show) "Preview of two icons with notification marks" else "Preview of two icons without marks"
        },
        horizontalArrangement = Arrangement.spacedBy(48.dp, Alignment.CenterHorizontally),
    ) {
        apps.zip(listOf(3, 120)).forEach { (item, count) ->
            Box {
                val size = LocalLook.current.iconSize
                ItemIcon(graph, item, size)
                ItemBadge(graph, item, count, size)
            }
        }
    }
    val access = rememberNotificationAccess()
    if (look.show && !access.granted) {
        ActionRow("Allow notification access", icon = Glyphs.Bell, detail = "Home needs it to count notifications", onClick = access.ask)
    }
    SwitchRow("Notification marks", look.show) { v -> edit { it.copy(show = v) } }
    if (!look.show) return
    ChoiceRow("Style", BadgeStyle.entries, look.style, { it.title }) { v -> edit { it.copy(style = v) } }
    ChoiceRow("Corner", Corner.entries, look.corner, { it.title }) { v -> edit { it.copy(corner = v) } }
    ChoiceRow("Colour", BadgeColour.entries, look.colour, { it.title }) { v -> edit { it.copy(colour = v) } }
    val sizes = Appearance.SCALE
    SliderRow("Size", look.scale, sizes, 5, { "${(it * 100).roundToInt()}%" }) { v -> edit { it.copy(scale = v) } }
}
