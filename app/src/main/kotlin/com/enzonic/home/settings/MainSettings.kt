package com.enzonic.home.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.BuildConfig
import com.enzonic.home.graph
import com.enzonic.home.model.Layout
import com.enzonic.home.model.StyleId
import com.enzonic.home.ui.ActionRow
import com.enzonic.home.ui.Edge
import com.enzonic.home.ui.EmptyNote
import com.enzonic.home.ui.FullPage
import com.enzonic.home.ui.GlyphButton
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.PageHeader
import com.enzonic.home.ui.SectionTitle
import com.enzonic.home.ui.openAppDetails
import com.enzonic.home.ui.openWeb
import com.enzonic.home.ui.rememberHomeRole
import com.enzonic.home.ui.theme.Styles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun MainSettings(host: SettingsActivity) {
    val appearance by host.graph.appearance.state.collectAsStateWithLifecycle()
    BackHandler(host.query.isNotEmpty()) { host.query = "" }
    OutlinedTextField(
        host.query,
        { host.query = it },
        Modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 4.dp),
        placeholder = { Text("Find a setting") },
        leadingIcon = { Icon(Glyphs.Search, null) },
        trailingIcon = if (host.query.isEmpty()) null else ({ GlyphButton(Glyphs.Close, "Clear", { host.query = "" }) }),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        singleLine = true,
        shape = MaterialTheme.shapes.medium,
    )
    if (isSearch(host.query)) Found(host, appearance.style) else Links(host, appearance.style)
}

@Composable
private fun Found(host: SettingsActivity, style: StyleId) {
    val focus = LocalFocusManager.current
    val found = remember(host.query, style) { findSettings(host.query, style) }
    if (found.isEmpty()) EmptyNote("No setting by that name. Try fewer letters.")
    found.forEach {
        ActionRow(it.title, detail = if (it.row == null) null else it.place) {
            focus.clearFocus()
            host.open(it.page, it.row?.stops().orEmpty())
        }
    }
}

@Composable
private fun Links(host: SettingsActivity, style: StyleId) {
    val role = rememberHomeRole()
    if (!role.granted) {
        ActionRow(
            "Use as your home screen",
            icon = Glyphs.Home,
            detail = "The Home button doesn't bring you here yet",
            tint = MaterialTheme.colorScheme.primary,
            onClick = role.ask,
        )
    }

    @Composable
    fun Link(page: SettingsPage, icon: ImageVector, detail: String) {
        if (page.shownIn(style)) ActionRow(page.title, icon = icon, detail = detail) { host.open(page) }
    }
    SectionTitle("Look")
    Link(SettingsPage.LOOK, Glyphs.Palette, Styles.getValue(style).title)
    Link(SettingsPage.WALLPAPER, Glyphs.Wallpaper, "Your photos, designs and plain colours")
    Link(SettingsPage.ICONS, Glyphs.Palette, "Icon pack, shape, size and own icons")
    Link(SettingsPage.BADGES, Glyphs.Bell, "Numbers or dots, colour and place")
    Link(SettingsPage.MOTION, Glyphs.Gesture, "Speed and how apps open")
    SectionTitle("Home")
    Link(SettingsPage.LIST, Glyphs.Tasks, "Header, alphabet, notifications and corner button")
    Link(
        SettingsPage.HOME,
        Glyphs.Apps,
        if (style == StyleId.LIST) "Space, scroll effect, search bar and screen" else "Grid size, labels, page effects and search bar",
    )
    Link(SettingsPage.DOCK, Glyphs.Home, "Icons, pages and background")
    Link(SettingsPage.DRAWER, Glyphs.Apps, "Layout, order, tabs and folders")
    Link(SettingsPage.FOLDERS, Glyphs.Apps, "Preview, background and window")
    Link(SettingsPage.GESTURES, Glyphs.Gesture, "Swipes, taps, pinches and turns")
    Link(SettingsPage.FEED, Glyphs.News, "Weather, calendar, tasks and news")
    Link(SettingsPage.SEARCH, Glyphs.Search, "What search looks through")
    SectionTitle("Attention")
    Link(SettingsPage.NOTIFICATIONS, Glyphs.Bell, "Notification centre and players")
    Link(SettingsPage.FOCUS, Glyphs.Lock, "Hidden and locked apps, limits, focus modes")
    Link(SettingsPage.ATTENTION, Glyphs.Timer, "Break reminders and notifications in batches")
    SectionTitle("Your setup")
    Link(SettingsPage.ACCOUNT, Glyphs.Person, "Sign in and keep your layout in sync")
    Link(SettingsPage.BACKUP, Glyphs.Note, "Save your setup to a file or bring it back")
    Link(SettingsPage.ABOUT, Glyphs.Info, "Version ${BuildConfig.VERSION_NAME}")
}

@Composable
fun AboutSettings(host: SettingsActivity) {
    ActionRow("Enzonic Home", icon = Glyphs.Home, detail = "Version ${BuildConfig.VERSION_NAME}", onClick = null)
    ActionRow("Permissions", icon = Glyphs.Lock, detail = "Opens app info, where Android lists them") { host.openAppDetails() }
    SectionTitle("What Home uses")
    ActionRow("Weather data", detail = "MET Norway, CC BY 4.0") { host.openWeb("https://api.met.no/") }
    var licence by rememberSaveable { mutableStateOf<Licence?>(null) }
    ActionRow("Onest typeface", detail = "SIL Open Font License 1.1") { licence = Licence.ONEST }
    ActionRow("AndroidX, Kotlin and OkHttp", detail = "Apache License 2.0") { licence = Licence.APACHE }
    // OkHttp carries this list in the app.
    ActionRow("Public Suffix List", detail = "Mozilla Public License 2.0") { host.openWeb("https://publicsuffix.org/list/") }
    licence?.let { LicencePage(it) { licence = null } }
}

/** A line break inside a paragraph of a licence text; those are set for 80 columns. Centred headings and lists keep theirs. */
private val WRAP = Regex("(?<=[^\\n]{45}[^\\s\\-]|[^\\s\\-A-Z])\\r?\\n(?![ \\t]{20})[ \\t]*(?!\\([a-z]\\) )(?=[^\\s\\-])")

private enum class Licence(val title: String, val file: String) {
    ONEST("SIL Open Font License", "licences/onest.txt"),
    APACHE("Apache License", "licences/apache-2.0.txt"),
}

/** The whole licence from inside the app, so it can be read without a connection. */
@Composable
private fun LicencePage(licence: Licence, onClose: () -> Unit) {
    val context = LocalContext.current
    val text by produceState("", licence) {
        value = withContext(Dispatchers.IO) { context.assets.open(licence.file).bufferedReader().use { it.readText() }.replace(WRAP, " ") }
    }
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        FullPage {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                PageHeader(licence.title, onClose)
                Text(
                    text,
                    Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Edge, vertical = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

/** The one main button of a page that needs something first. */
@Composable
fun MainButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick, Modifier.padding(horizontal = Edge, vertical = 8.dp), enabled = enabled) { Text(text) }
}
