package com.enzonic.home.settings

import android.Manifest
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.graph
import com.enzonic.home.model.GestureAction
import com.enzonic.home.model.ListAlign
import com.enzonic.home.model.ListLook
import com.enzonic.home.model.Side
import com.enzonic.home.ui.ActionChoice
import com.enzonic.home.ui.ActionRow
import com.enzonic.home.ui.ChoiceRow
import com.enzonic.home.ui.SectionTitle
import com.enzonic.home.ui.SwitchRow
import com.enzonic.home.ui.home.list.FavouritesPicker
import com.enzonic.home.ui.home.list.allAppsHint
import com.enzonic.home.ui.rememberNotificationAccess
import com.enzonic.home.ui.rememberPermission
import com.enzonic.home.ui.rememberUsageAccess

/** How the letters at the edge look and feel. All apps uses the same letters in every style: see [DrawerAlphabetRows]. */
@Composable
private fun AlphabetRows(look: ListLook, offDetail: String, edit: ((ListLook) -> ListLook) -> Unit) {
    SwitchRow("Letters at the side", look.letters, offDetail.takeIf { !look.letters }) { on -> edit { it.copy(letters = on) } }
    if (look.letters) DrawerAlphabetRows(look, edit)
}

/** The same for all apps, which has its own switch for the letters. */
@Composable
internal fun DrawerAlphabetRows(look: ListLook, edit: ((ListLook) -> ListLook) -> Unit) {
    ChoiceRow("Edge", Side.entries, look.alphabet, { it.title }) { side -> edit { it.copy(alphabet = side) } }
    LetterFeelRows(look, edit)
}

@Composable
private fun LetterFeelRows(look: ListLook, edit: ((ListLook) -> ListLook) -> Unit) {
    SwitchRow("Bend letters away from your thumb", look.wave) { on -> edit { it.copy(wave = on) } }
    SwitchRow("Tick at each letter", look.haptics) { on -> edit { it.copy(haptics = on) } }
}

@Composable
fun ListSettings(host: SettingsActivity) {
    val graph = host.graph
    val appearance by graph.appearance.state.collectAsStateWithLifecycle()
    val look = appearance.list
    fun edit(change: (ListLook) -> ListLook) = graph.appearance.update { it.copy(list = change(it.list)) }
    val calendar = rememberPermission(Manifest.permission.READ_CALENDAR)
    val notifications = rememberNotificationAccess()
    val usage = rememberUsageAccess()

    val groups by graph.groups.state.collectAsStateWithLifecycle()
    var picking by rememberSaveable { mutableStateOf(false) }
    val allApps = allAppsHint(appearance.gestures.up.kind == GestureAction.DRAWER)

    SectionTitle("Alphabet")
    AlphabetRows(look, allApps, ::edit)
    if (look.letters) {
        SwitchRow("Star for favourites", look.star, "A star above the letters that shows your favourites") { on ->
            edit { it.copy(star = on) }
        }
    }

    SectionTitle("Favourites")
    ActionRow("Favourite apps", detail = "Choose them and change their order") { picking = true }
    if (picking) FavouritesPicker(graph, { picking = false })
    val layout by graph.layout.state.collectAsStateWithLifecycle()
    WidgetHeight(graph, layout)
    ChoiceRow("Position", ListAlign.entries, look.align, { it.title }) { align -> edit { it.copy(align = align) } }
    SwitchRow("Show icons", look.icons) { on -> edit { it.copy(icons = on) } }
    SwitchRow("Most used first", look.sortByUse, "Turns off reordering by hand") { on -> edit { it.copy(sortByUse = on) } }
    if (look.sortByUse && !usage.granted) {
        ActionRow("Allow usage access", detail = "Needed to know which apps you use most. It stays on this phone.") { usage.ask() }
    }
    SwitchRow("Show notifications under apps", look.notices) { on -> edit { it.copy(notices = on) } }
    if ((look.notices || look.media) && !notifications.granted) {
        ActionRow("Allow notification access", detail = "Needed to show notifications and what is playing") { notifications.ask() }
    }
    SwitchRow("Suggested apps", look.suggestions, "Up to five apps you open most. Hold one to leave it out.") { on ->
        edit { it.copy(suggestions = on) }
    }
    if (look.suggestions && groups.unsuggested.isNotEmpty()) {
        ActionRow("Suggest left-out apps again", detail = "Brings back the ones you held to leave out") {
            graph.groups.update { it.copy(unsuggested = emptyList()) }
        }
    }

    SectionTitle("Header")
    SwitchRow("Clock", look.clock) { on -> edit { it.copy(clock = on) } }
    SwitchRow("Date", look.date) { on -> edit { it.copy(date = on) } }
    SwitchRow("Weather", look.weather, "Choose your place in the daily feed settings") { on -> edit { it.copy(weather = on) } }
    SwitchRow("Next event", look.event) { on -> edit { it.copy(event = on) } }
    if (look.event && !calendar.granted) {
        ActionRow("Allow calendar access", detail = "Needed to show your next event") { calendar.ask() }
    }
    SwitchRow("Next alarm", look.alarm) { on -> edit { it.copy(alarm = on) } }
    SwitchRow("Battery", look.battery) { on -> edit { it.copy(battery = on) } }
    SwitchRow("Music and podcasts", look.media) { on -> edit { it.copy(media = on) } }

    SectionTitle("Corner button")
    SwitchRow("Show the corner button", look.showCorner, allApps.takeIf { !look.letters }) { on ->
        edit { it.copy(showCorner = on) }
    }
    if (look.showCorner) {
        ActionChoice(graph, "Tap", look.corner) { action -> edit { it.copy(corner = action) } }
        ActionChoice(graph, "Swipe up", look.cornerUp) { action -> edit { it.copy(cornerUp = action) } }
    }
}
