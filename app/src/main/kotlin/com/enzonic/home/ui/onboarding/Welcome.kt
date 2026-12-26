package com.enzonic.home.ui.onboarding

import android.Manifest
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.enzonic.home.apps.arrangeFor
import com.enzonic.home.feed.HERE
import com.enzonic.home.feed.roughPlace
import com.enzonic.home.model.StyleId
import com.enzonic.home.settings.withStyle
import com.enzonic.home.ui.Access
import com.enzonic.home.ui.ActionRow
import com.enzonic.home.ui.BarIcons
import com.enzonic.home.ui.Edge
import com.enzonic.home.ui.FullPage
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.focus.AppRow
import com.enzonic.home.ui.home.HomeState
import com.enzonic.home.ui.home.list.FavouritesPicker
import com.enzonic.home.ui.home.list.rememberFavourites
import com.enzonic.home.ui.rememberHomeRole
import com.enzonic.home.ui.rememberNotificationAccess
import com.enzonic.home.ui.rememberPermission
import com.enzonic.home.ui.theme.LocalLook
import kotlinx.coroutines.launch

private enum class Step { LOOK, FAVOURITES, HOME, ALLOW, ACCOUNT }

/**
 * The first start: choose a look, make Home the home screen, then whatever else is wanted. Every step can be passed
 * over, so nobody is held here.
 */
@Composable
fun Welcome(state: HomeState) {
    val graph = state.graph
    val appearance by graph.appearance.state.collectAsStateWithLifecycle()
    val account by graph.account.state.collectAsStateWithLifecycle()
    val role = rememberHomeRole()
    val notifications = rememberNotificationAccess()
    val calendar = rememberPermission(Manifest.permission.READ_CALENDAR)
    val location = rememberPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
    // Android may restart Home without its saved state, so the step is kept on disk as well.
    val kept = remember { state.activity.getSharedPreferences("welcome", Context.MODE_PRIVATE) }
    var name by rememberSaveable { mutableStateOf(kept.getString("step", null) ?: Step.LOOK.name) }
    // Only the list style asks which apps are favourites.
    val steps = Step.entries.filter { it != Step.FAVOURITES || appearance.style == StyleId.LIST }
    val step = steps.firstOrNull { it.name == name } ?: Step.LOOK
    val at = steps.indexOf(step)

    fun show(step: Step) {
        name = step.name
        kept.edit().putString("step", step.name).apply()
    }
    fun back() {
        show(steps[at - 1])
    }
    fun next() {
        // A layout brought from an account is not to be replaced by a starting one.
        if (step == Step.LOOK && !account.signedIn) arrangeFor(graph, appearance.style)
        if (step == steps.last()) {
            kept.edit().clear().apply()
            graph.device.update { it.copy(onboarded = true) }
        } else {
            show(steps[at + 1])
        }
    }
    BackHandler(at > 0) { back() }
    BarIcons(dark = !LocalLook.current.dark)

    FullPage {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            key(step) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 24.dp)) {
                    when (step) {
                        Step.LOOK -> {
                            Heading("How should your home screen look?", "You can change this at any time in Home settings.")
                            Looks(appearance) { id ->
                                if (id != appearance.style) graph.appearance.update { it.withStyle(id) }
                            }
                        }
                        Step.FAVOURITES -> Favourites(state)
                        Step.HOME -> {
                            Heading(
                                "Make it your home screen",
                                "The Home button then always brings you here. You can switch back in Android settings.",
                            )
                            ActionRow(
                                if (role.granted) "This is your home screen" else "Use as your home screen",
                                icon = if (role.granted) Glyphs.Check else Glyphs.Home,
                                tint = MaterialTheme.colorScheme.primary,
                                onClick = if (role.granted) null else role.ask,
                            )
                        }
                        Step.ALLOW -> {
                            Heading("What Home can show", "All optional. You can allow these later, when you first need them.")
                            Permission("Notifications", "Badges, the notification list and media controls", Glyphs.Bell, notifications)
                            Permission("Calendar", "Your next events. They stay on this phone", Glyphs.Calendar, calendar)
                            Permission(
                                "Location",
                                "Weather where you are. A rounded location is sent to MET Norway for the forecast",
                                Glyphs.Sun,
                                location,
                            )
                            if (location.granted) Area(state)
                        }
                        Step.ACCOUNT -> {
                            Heading(
                                "Keep your layout safe",
                                "An Enzonic account can move your home screen to another phone. Home works fully without an account.",
                            )
                            ActionRow(
                                if (account.signedIn) "Signed in" else "Sign in or create an account",
                                icon = if (account.signedIn) Glyphs.Check else Glyphs.Person,
                                detail = account.email.ifBlank { null },
                                tint = MaterialTheme.colorScheme.primary,
                            ) { state.openSettings("account") }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 12.dp)) {
                if (at > 0) TextButton(::back) { Text("Back") }
                Spacer(Modifier.weight(1f))
                val skips = when (step) {
                    Step.HOME -> !role.granted
                    Step.ALLOW -> !notifications.granted && !calendar.granted && !location.granted
                    else -> false
                }
                Button(::next) {
                    Text(if (step == Step.ACCOUNT) "Start using Home" else if (skips) "Skip" else "Next")
                }
            }
        }
    }
}

/** The apps the list shows, with the chance to tick more. */
@Composable
private fun Favourites(state: HomeState) {
    val graph = state.graph
    val apps by graph.apps.apps.collectAsStateWithLifecycle()
    var picking by rememberSaveable { mutableStateOf(false) }
    val favourites = rememberFavourites(graph)

    Heading("Your favourite apps", "These are on your home screen by name. A few is best.")
    if (apps == null) {
        Text("Loading your apps", Modifier.padding(horizontal = Edge), style = MaterialTheme.typography.bodyMedium)
        return
    }
    ActionRow("Add or remove apps", icon = Glyphs.Plus, tint = MaterialTheme.colorScheme.primary) { picking = true }
    favourites.distinctBy { it.app.key }.forEach { AppRow(graph, it.app) }
    if (picking) FavouritesPicker(graph, { picking = false })
}

/** Once location is allowed, the forecast gets its place, so the first look at the feed has weather in it. */
@Composable
private fun Area(state: HomeState) {
    val feed = state.graph.feed
    val config by feed.config.state.collectAsStateWithLifecycle()
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (feed.config.value.place != null) return@LaunchedEffect
        // The activity's scope, so that moving on does not stop the search.
        state.activity.lifecycleScope.launch {
            val place = roughPlace(state.activity)
            if (place == null) failed = true else feed.config.update { it.copy(place = it.place ?: place) }
        }
    }
    val text = config.place?.let { if (it.name == HERE) "Weather for where you are." else "Weather for ${it.name}." }
        ?: if (failed) "Your location couldn't be found. You can choose a place in feed settings." else "Finding your area"
    Text(
        text,
        Modifier.padding(horizontal = Edge, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun Heading(title: String, text: String) {
    Text(title, Modifier.padding(horizontal = Edge).semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
    Text(
        text,
        Modifier.padding(start = Edge, end = Edge, top = 8.dp, bottom = 20.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun Permission(title: String, detail: String, icon: ImageVector, access: Access) = ActionRow(
    title,
    icon = icon,
    detail = detail,
    trailing = {
        if (access.granted) Text("Allowed", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
        else TextButton(access.ask) { Text("Allow") }
    },
    onClick = if (access.granted) null else access.ask,
)
