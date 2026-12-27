package com.enzonic.home.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.Graph
import com.enzonic.home.data.HomeJson
import com.enzonic.home.model.Appearance
import com.enzonic.home.model.Backdrop
import com.enzonic.home.model.FontChoice
import com.enzonic.home.model.IconShape
import com.enzonic.home.model.MyThemes
import com.enzonic.home.model.SavedTheme
import com.enzonic.home.model.StyleId
import com.enzonic.home.model.ThemeMode
import com.enzonic.home.ui.ActionRow
import com.enzonic.home.ui.Edge
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.SwitchRow
import com.enzonic.home.ui.theme.HomeTheme
import com.enzonic.home.ui.theme.Styles
import kotlinx.coroutines.launch
import java.util.UUID

/** A ready-made look: a style with a few choices made, and perhaps a wallpaper to go with it. */
class Theme(
    val name: String,
    val summary: String,
    val style: StyleId,
    val mode: ThemeMode,
    val accent: Int? = null,
    val font: FontChoice = FontChoice.STYLE,
    val shape: IconShape? = null,
    val themedIcons: Boolean? = null,
    val backdrop: Backdrop? = null,
    val wallpaper: String? = null,
) {
    val gradient get() = Gradients.firstOrNull { it.name == wallpaper }

    /** [to] wearing this theme. Everything about how Home behaves stays. */
    fun applyTo(to: Appearance) = to.withStyle(style).copy(
        theme = mode, accent = accent, font = font, shape = shape, themedIcons = themedIcons, backdrop = backdrop,
    )
}

val Themes = listOf(
    Theme("Enzonic", "The grid in lime on near-black", StyleId.ENZONIC, ThemeMode.DARK, wallpaper = "Enzonic"),
    Theme(
        "Dusk", "The grid at evening, with lamp light", StyleId.ENZONIC, ThemeMode.DARK, accent = 0xFFFFC46B.toInt(),
        wallpaper = "Dusk",
    ),
    Theme(
        "Morning", "Light and clear, with harbour blue", StyleId.ENZONIC, ThemeMode.LIGHT, accent = 0xFF2F4F8F.toInt(),
        backdrop = Backdrop.WALLPAPER, wallpaper = "Morning",
    ),
    Theme(
        "Lamplight", "The list, warm and serif", StyleId.LIST, ThemeMode.DARK, accent = 0xFFFFC46B.toInt(),
        font = FontChoice.SERIF, wallpaper = "Ember",
    ),
    Theme("Forest", "The list in green, rounded icons", StyleId.LIST, ThemeMode.DARK, accent = 0xFF22C55E.toInt(),
        shape = IconShape.ROUNDED, wallpaper = "Forest"),
    Theme("Paper", "Names only, black on white, serif", StyleId.MINIMAL, ThemeMode.LIGHT, font = FontChoice.SERIF),
    Theme("Terminal", "Names only, green monospace on black", StyleId.MINIMAL, ThemeMode.DARK, accent = 0xFF22C55E.toInt(),
        font = FontChoice.MONO),
    Theme(
        "Sorbet", "Round, soft and bright", StyleId.MATERIAL_YOU, ThemeMode.LIGHT, accent = 0xFFE5639B.toInt(),
        shape = IconShape.CIRCLE, themedIcons = true, backdrop = Backdrop.WALLPAPER, wallpaper = "Sorbet",
    ),
    Theme("Night board", "Tiles for the day in violet", StyleId.DASHBOARD, ThemeMode.DARK, accent = 0xFF8B7CF6.toInt()),
)

/**
 * [this] with the look of [from], so that undoing a theme leaves later changes to anything else alone. A ready-made theme
 * touches little; one the owner saved brings [everything] that makes up a look. Whether the dock and badges show at all,
 * and whether the dock goes round, is how Home behaves, so it stays.
 */
fun Appearance.takingLook(from: Appearance, everything: Boolean = false): Appearance {
    val basic = copy(
        style = from.style, theme = from.theme, accent = from.accent, font = from.font, shape = from.shape,
        themedIcons = from.themedIcons, backdrop = from.backdrop, labels = labels.copy(show = from.labels.show),
        drawer = drawer.copy(mode = from.drawer.mode), pages = pages.copy(searchBar = from.pages.searchBar),
    )
    if (!everything) return basic
    return basic.copy(
        iconPack = from.iconPack, iconScale = from.iconScale, labels = from.labels, folders = from.folders,
        dock = from.dock.copy(show = dock.show, endless = dock.endless), badges = from.badges.copy(show = badges.show),
    )
}

const val MAX_MY_THEMES = 30
const val MAX_THEME_NAME = 40

/** Only the look, so that a saved theme and its copy in a backup never name an app that a gesture opens. */
fun lookOnly(of: Appearance) = Appearance().takingLook(of, everything = true)

/** [name] as it is kept: trimmed and cut to length without halving a character. Empty when there is nothing to keep. */
fun themeName(name: String) = name.trim().take(MAX_THEME_NAME).dropLastWhile { it.isHighSurrogate() }.trimEnd()

fun MyThemes.adding(id: String, name: String, look: Appearance): MyThemes {
    val kept = themeName(name)
    if (kept.isEmpty() || themes.size >= MAX_MY_THEMES || themes.any { it.id == id }) return this
    return copy(themes = themes + SavedTheme(id, kept, lookOnly(look)))
}

fun MyThemes.renaming(id: String, name: String): MyThemes {
    val kept = themeName(name)
    return if (kept.isEmpty()) this else copy(themes = themes.map { if (it.id == id) it.copy(name = kept) else it })
}

fun MyThemes.replacing(id: String, look: Appearance) =
    copy(themes = themes.map { if (it.id == id) it.copy(look = lookOnly(look)) else it })

fun MyThemes.without(id: String) = copy(themes = themes.filterNot { it.id == id })

private const val MINE = "mine:"
private const val READY = "ready:"

/**
 * The owner's saved themes and the ready-made ones side by side, each drawn in its own colours, with a way back from the
 * ones used.
 */
@Composable
fun ThemeChoices(graph: Graph) {
    val appearance by graph.appearance.state.collectAsStateWithLifecycle()
    val mine by graph.myThemes.state.collectAsStateWithLifecycle()
    // A prefix keeps a saved theme's id apart from a ready-made theme's name.
    var shown by rememberSaveable { mutableStateOf<String?>(null) }
    var before by rememberSaveable { mutableStateOf<String?>(null) }
    // Set once a saved theme is used, since undoing then has more to put back.
    var everything by rememberSaveable { mutableStateOf(false) }
    // Saved, since a new wallpaper makes Android start this screen again.
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    var done by rememberSaveable { mutableStateOf<String?>(null) }
    var naming by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf<String?>(null) }
    var replacing by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val row = rememberLazyListState()

    fun use(saved: Boolean, change: (Appearance) -> Appearance) {
        before = before ?: HomeJson.encodeToString(Appearance.serializer(), graph.appearance.value)
        everything = everything || saved
        graph.appearance.update(change)
        message = null
        done = null
    }

    LazyRow(
        state = row,
        contentPadding = PaddingValues(horizontal = Edge, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(mine.themes, key = { MINE + it.id }) { saved ->
            ThemeCard(saved.name, appearance.takingLook(saved.look, everything = true), null) { shown = MINE + saved.id }
        }
        items(Themes, key = { READY + it.name }) { theme ->
            ThemeCard(theme.name, theme.applyTo(appearance), theme.visibleGradient()) { shown = READY + theme.name }
        }
    }
    val full = mine.themes.size >= MAX_MY_THEMES
    ActionRow(
        "Save this look", icon = Glyphs.Plus, enabled = !full,
        detail = if (full) "You have $MAX_MY_THEMES saved themes. Delete one to save another."
        else "Keeps how Home looks now as a theme of your own",
    ) { naming = true }
    done?.let {
        Text(
            it,
            Modifier.padding(horizontal = Edge).semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    before?.let { old ->
        ActionRow("Undo the theme", icon = Glyphs.Refresh, detail = message ?: "Brings back the look you had before") {
            val look = runCatching { HomeJson.decodeFromString(Appearance.serializer(), old) }.getOrNull()
            if (look != null) {
                val wide = everything
                graph.appearance.update { it.takingLook(look, wide) }
            }
            before = null
            everything = false
            message = null
        }
    }

    if (naming) {
        NameDialog("Save this look", "", onClose = { naming = false }) { name ->
            graph.myThemes.update { it.adding(UUID.randomUUID().toString(), name, graph.appearance.value) }
            naming = false
            done = "Saved"
            // The new one goes after the other saved ones, so the row shows where it went.
            scope.launch { row.animateScrollToItem((graph.myThemes.value.themes.size - 1).coerceAtLeast(0)) }
        }
    }
    mine.themes.firstOrNull { it.id == renaming }?.let { saved ->
        NameDialog("Rename theme", saved.name, onClose = { renaming = null }) { name ->
            graph.myThemes.update { it.renaming(saved.id, name) }
            renaming = null
            done = "Saved"
        }
    }
    mine.themes.firstOrNull { it.id == replacing }?.let { saved ->
        SureDialog("Replace ${saved.name}?", "It will keep how Home looks now instead.", "Replace", { replacing = null }) {
            graph.myThemes.update { it.replacing(saved.id, graph.appearance.value) }
            replacing = null
            done = "Replaced"
        }
    }
    mine.themes.firstOrNull { it.id == deleting }?.let { saved ->
        SureDialog("Delete ${saved.name}?", "The theme is removed. How Home looks now stays.", "Delete", { deleting = null }) {
            graph.myThemes.update { it.without(saved.id) }
            deleting = null
            done = "Deleted"
        }
    }

    mine.themes.firstOrNull { MINE + it.id == shown }?.let { saved ->
        PreviewDialog(null, onClose = { shown = null }) {
            Text(saved.name, Modifier.padding(bottom = 12.dp), style = MaterialTheme.typography.headlineSmall)
            ThemePicture(appearance.takingLook(saved.look, everything = true), null, Modifier.size(160.dp, 170.dp))
            fun then(next: () -> Unit) {
                shown = null
                done = null
                next()
            }
            Choice("Use this theme") {
                use(saved = true) { it.takingLook(saved.look, everything = true) }
                shown = null
            }
            Choice("Rename") { then { renaming = saved.id } }
            Choice("Replace with the current look") { then { replacing = saved.id } }
            Choice("Delete") { then { deleting = saved.id } }
            Choice("Cancel") { shown = null }
        }
    }

    val theme = Themes.firstOrNull { READY + it.name == shown } ?: return
    var wallpaper by remember(theme) { mutableStateOf(false) }
    PreviewDialog(theme.gradient, onClose = { shown = null }) {
        Text(theme.name, style = MaterialTheme.typography.headlineSmall)
        Text(theme.summary, Modifier.padding(bottom = 12.dp), style = MaterialTheme.typography.bodyMedium)
        ThemePicture(theme.applyTo(appearance), theme.visibleGradient(), Modifier.size(160.dp, 170.dp))
        theme.gradient?.let {
            SwitchRow(
                "Also set its wallpaper", wallpaper,
                "Replaces the home screen wallpaper. Undo does not bring the old one back.",
            ) { on -> wallpaper = on }
        }
        Choice("Use this theme") {
            use(saved = false, theme::applyTo)
            val gradient = theme.gradient.takeIf { wallpaper }
            if (gradient != null) scope.launch { message = setHomeWallpaper(graph, context, gradient) }
            shown = null
        }
        Choice("Cancel") { shown = null }
    }
}

@Composable
private fun Choice(text: String, onClick: () -> Unit) {
    TextButton(onClick, Modifier.fillMaxWidth()) { Text(text) }
}

@Composable
private fun ThemeCard(name: String, look: Appearance, gradient: Gradient?, onClick: () -> Unit) {
    Column(
        Modifier.width(128.dp).clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClickLabel = "Preview", onClick = onClick),
    ) {
        ThemePicture(look, gradient, Modifier.size(128.dp, 136.dp))
        Text(
            name, Modifier.padding(top = 8.dp, bottom = 2.dp), style = MaterialTheme.typography.titleSmall,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun NameDialog(title: String, from: String, onClose: () -> Unit, onSave: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(from) }
    fun save() {
        if (themeName(name).isNotEmpty()) onSave(name)
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                name, { name = it.take(MAX_THEME_NAME) }, label = { Text("Theme name") }, singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { save() }),
            )
        },
        confirmButton = { TextButton(onClick = { save() }, enabled = themeName(name).isNotEmpty()) { Text("Save") } },
        dismissButton = { TextButton(onClose) { Text("Cancel") } },
    )
}

@Composable
internal fun SureDialog(title: String, text: String, confirm: String, onClose: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onConfirm) { Text(confirm) } },
        dismissButton = { TextButton(onClose) { Text("Cancel") } },
    )
}

/** The wallpaper to draw behind a theme's picture, where its style lets one show. */
private fun Theme.visibleGradient() = gradient?.takeIf { (backdrop ?: Styles.getValue(style).backdrop) != Backdrop.SOLID }

/** A look in miniature. */
@Composable
private fun ThemePicture(look: Appearance, gradient: Gradient?, modifier: Modifier) {
    HomeTheme(look) { MiniHome(modifier.clip(RoundedCornerShape(12.dp)), gradient) }
}
