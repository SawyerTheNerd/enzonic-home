package com.enzonic.home.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.graph
import com.enzonic.home.model.AppSort
import com.enzonic.home.model.Gesture
import com.enzonic.home.model.StyleId
import com.enzonic.home.ui.ActionChoice
import com.enzonic.home.ui.ActionRow
import com.enzonic.home.ui.Edge
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.SectionTitle
import com.enzonic.home.ui.rememberScreenControl

/** Every gesture and button, with what it does now. */
@Composable
fun GestureSettings(host: SettingsActivity) {
    val graph = host.graph
    val appearance by graph.appearance.state.collectAsStateWithLifecycle()

    @Composable
    fun choices(vararg gestures: Gesture) = gestures.forEach { gesture ->
        ActionChoice(graph, gesture.title, appearance.gestures[gesture]) { action ->
            graph.appearance.update { it.copy(gestures = it.gestures.with(gesture, action)) }
        }
    }
    SectionTitle("One finger")
    choices(Gesture.UP, Gesture.DOWN, Gesture.DOUBLE_TAP, Gesture.DOUBLE_TAP_UP, Gesture.DOUBLE_TAP_DOWN)
    SectionTitle("Two fingers")
    choices(Gesture.TWO_UP, Gesture.TWO_DOWN, Gesture.PINCH_IN, Gesture.PINCH_OUT, Gesture.TWIST_LEFT, Gesture.TWIST_RIGHT)
    SectionTitle("Buttons")
    choices(Gesture.HOME)
    // The alphabet only exists in the list style and in all apps in name order, and each can go without it.
    val inDrawer = appearance.drawer.letters && appearance.drawer.sort == AppSort.NAME
    val onHome = appearance.style == StyleId.LIST && appearance.list.letters
    if (onHome || inDrawer) choices(Gesture.ALPHABET)

    val control = rememberScreenControl()
    SectionTitle("Locking and recent apps")
    ActionRow(
        "Screen control",
        icon = Glyphs.Lock,
        detail = if (control.granted) "On. Home can lock the screen and open recent apps."
        else "Off. Locking the screen and opening recent apps need this accessibility service. It can't read your screen.",
        onClick = control.ask,
    )
    Text(
        "A swipe on one icon is set from that icon's menu. All apps always opens from the page dots and from the home screen's menu.",
        Modifier.padding(horizontal = Edge, vertical = 8.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
