package com.enzonic.home.settings

import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.graph
import com.enzonic.home.model.Appearance
import com.enzonic.home.model.Backdrop
import com.enzonic.home.model.FontChoice
import com.enzonic.home.model.MenuStyle
import com.enzonic.home.model.StyleId
import com.enzonic.home.model.ThemeMode
import com.enzonic.home.ui.ActionRow
import com.enzonic.home.ui.ChoiceRow
import com.enzonic.home.ui.Edge
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.SectionTitle
import com.enzonic.home.ui.SwitchRow
import com.enzonic.home.ui.focus.clockTime
import com.enzonic.home.ui.home.toShape
import com.enzonic.home.ui.theme.HomeTheme
import com.enzonic.home.ui.theme.LocalLook
import com.enzonic.home.ui.theme.Styles
import com.enzonic.home.ui.theme.importFont
import com.enzonic.home.ui.theme.ownFont
import com.enzonic.home.ui.theme.textOn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun LookSettings(host: SettingsActivity) {
    val graph = host.graph
    val appearance by graph.appearance.state.collectAsStateWithLifecycle()
    val spec = Styles.getValue(appearance.style)
    fun edit(change: (Appearance) -> Appearance) = graph.appearance.update(change)

    StylePicker(appearance) { id -> edit { it.withStyle(id) } }
    if (appearance != appearance.withStyle(appearance.style)) {
        ActionRow(
            "Go back to the ${spec.title} look", icon = Glyphs.Refresh,
            detail = "Resets colour, font, icons, background, search bar and All apps",
        ) { edit { it.withStyle(it.style) } }
    }

    SectionTitle("Themes")
    ThemeChoices(graph)

    SectionTitle("Light and dark")
    ChoiceRow("When to be dark", ThemeMode.entries, appearance.theme, { it.title }) { t -> edit { it.copy(theme = t) } }
    if (appearance.theme == ThemeMode.TIMES) {
        TimeRow("Dark from", appearance.nightFrom) { minute -> edit { it.copy(nightFrom = minute) } }
        TimeRow("Light from", appearance.nightTo) { minute -> edit { it.copy(nightTo = minute) } }
        if (appearance.nightFrom == appearance.nightTo) {
            Text(
                "The two times are the same, so Home stays light.",
                Modifier.padding(horizontal = Edge).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }

    SectionTitle("Colour")
    AccentChoices(appearance.accent) { accent -> edit { it.copy(accent = accent) } }

    SectionTitle("Font")
    FontChoices(appearance.font) { font -> edit { it.copy(font = font) } }

    SectionTitle("Wallpaper and screen")
    ChoiceRow("Behind the home screen", Backdrop.entries, appearance.backdrop ?: spec.backdrop, { it.title }) { b ->
        edit { it.copy(backdrop = b) }
    }
    SwitchRow("Turn with the phone", appearance.rotate, "Home also works sideways") { on -> edit { it.copy(rotate = on) } }
    ChoiceRow("Press and hold menu", MenuStyle.entries, appearance.menu, { it.title }) { m -> edit { it.copy(menu = m) } }

    SectionTitle("Wallpapers")
    GradientChoices(graph)
}

/** Picking a style starts again from how that style is meant to look. Gestures and light or dark stay. */
fun Appearance.withStyle(id: StyleId) = copy(
    style = id, shape = null, themedIcons = null, backdrop = null, accent = null, font = FontChoice.STYLE,
    labels = labels.copy(show = null), drawer = drawer.copy(mode = null), pages = pages.copy(searchBar = null),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeRow(title: String, minutes: Int, onPick: (Int) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    ActionRow(title, icon = Glyphs.Clock, trailing = { Text(clockTime(minutes)) }) { open = true }
    if (!open) return
    val time = rememberTimePickerState(minutes / 60, minutes % 60, android.text.format.DateFormat.is24HourFormat(context))
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(title) },
        text = { TimeInput(time) },
        confirmButton = {
            TextButton({
                onPick(time.hour * 60 + time.minute)
                open = false
            }) { Text("Save") }
        },
        dismissButton = { TextButton({ open = false }) { Text("Cancel") } },
    )
}

internal val Accents = listOf(
    "Enzonic green" to 0xFFB2FF00, "Amber" to 0xFFFFC46B, "Harbour blue" to 0xFF2F4F8F, "Green" to 0xFF22C55E,
    "Teal" to 0xFF14B8A6, "Violet" to 0xFF8B7CF6, "Rose" to 0xFFE5639B, "Red" to 0xFFE5484D, "Orange" to 0xFFF2762E,
).map { (name, colour) -> name to colour.toInt() }

/** The colours Android made from the wallpaper. Before Android 12 there are none. */
private fun phoneColours(context: Context): List<Pair<String, Int>> =
    if (Build.VERSION.SDK_INT < 31) emptyList() else listOf(
        "Phone's first colour" to context.getColor(android.R.color.system_accent1_500),
        "Phone's second colour" to context.getColor(android.R.color.system_accent2_500),
        "Phone's third colour" to context.getColor(android.R.color.system_accent3_500),
    )

@Composable
private fun AccentChoices(accent: Int?, onPick: (Int?) -> Unit) {
    val context = LocalContext.current
    val phone = remember(LocalConfiguration.current) { phoneColours(context) }
    var mixing by rememberSaveable { mutableStateOf(false) }
    val named = Accents + phone
    val own = accent != null && named.none { it.second == accent }

    ActionRow(
        "The style's own colour",
        Modifier.semantics { selected = accent == null },
        trailing = { if (accent == null) Icon(Glyphs.Check, null, Modifier.size(22.dp)) },
    ) { onPick(null) }
    Swatches(Accents, accent, onPick)
    if (phone.isNotEmpty()) {
        Text("From your phone", Modifier.padding(horizontal = Edge), style = MaterialTheme.typography.bodyLarge)
        Text(
            "As your wallpaper gives them today. They stay if the wallpaper changes.",
            Modifier.padding(horizontal = Edge),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Swatches(phone, accent, onPick)
    }
    ActionRow(
        "Your own colour", icon = Glyphs.Palette, detail = if (own) "In use" else null,
        trailing = { if (own) Box(Modifier.size(24.dp).clip(CircleShape).background(Color(accent!! or -0x1000000))) },
    ) { mixing = true }
    if (mixing) MixColour(accent ?: Accents.first().second, onDismiss = { mixing = false }) {
        onPick(it)
        mixing = false
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Swatches(colours: List<Pair<String, Int>>, picked: Int?, onPick: (Int) -> Unit) {
    FlowRow(Modifier.selectableGroup().padding(horizontal = Edge - 4.dp, vertical = 4.dp)) {
        colours.forEach { (name, colour) ->
            val fill = Color(colour or -0x1000000)
            Box(
                Modifier.size(52.dp).clip(CircleShape)
                    .selectable(picked == colour, role = Role.RadioButton) { onPick(colour) }
                    .semantics { contentDescription = name }
                    .padding(6.dp).clip(CircleShape).background(fill),
                contentAlignment = Alignment.Center,
            ) {
                if (picked == colour) Icon(Glyphs.Check, null, Modifier.size(20.dp), tint = textOn(fill))
            }
        }
    }
}

/** Hue, strength and brightness, with the colour they make shown above. */
@Composable
private fun MixColour(from: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val start = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(from, it) } }
    var hue by rememberSaveable { mutableFloatStateOf(start[0]) }
    var strength by rememberSaveable { mutableFloatStateOf(start[1]) }
    var bright by rememberSaveable { mutableFloatStateOf(start[2]) }
    val colour = android.graphics.Color.HSVToColor(floatArrayOf(hue, strength, bright))
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Your own colour") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Box(Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(12.dp)).background(Color(colour)))
                Spacer(Modifier.height(12.dp))
                Text("Hue")
                Slider(hue, { hue = it }, Modifier.semantics { contentDescription = "Hue" }, valueRange = 0f..360f)
                Text("Strength")
                Slider(strength, { strength = it }, Modifier.semantics { contentDescription = "Strength" })
                Text("Brightness")
                Slider(bright, { bright = it }, Modifier.semantics { contentDescription = "Brightness" })
                Text("Home adjusts it where needed so text stays readable.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton({ onPick(colour) }) { Text("Use") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun FontChoices(font: FontChoice, onPick: (FontChoice) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var failed by rememberSaveable { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val good = withContext(Dispatchers.IO) { importFont(context.applicationContext, uri) }
                failed = !good
                if (good) onPick(FontChoice.OWN)
            }
        }
    }
    // A phone with its file picker turned off has nothing to open.
    fun choose() {
        runCatching { pick.launch(arrayOf("*/*")) }.onFailure { failed = true }
    }

    ChoiceRow("Font", FontChoice.entries, font, { it.title }) { choice ->
        // Choosing your own font before there is a file asks for the file first.
        if (choice == FontChoice.OWN && !ownFont(context).exists()) choose() else onPick(choice)
    }
    ActionRow(
        "Pick a font file", icon = Glyphs.Download,
        detail = "A .ttf or .otf file, up to 10 MB. It leaves this phone only in a backup file you save.",
    ) {
        choose()
    }
    if (failed) {
        Text(
            "That file could not be used as a font.",
            Modifier.padding(horizontal = Edge).semantics { liveRegion = LiveRegionMode.Assertive },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

/** The styles side by side, each drawn in its own colours. */
@Composable
fun StylePicker(appearance: Appearance, onPick: (StyleId) -> Unit) {
    Column(Modifier.selectableGroup().padding(horizontal = Edge), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Styles.keys.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { id -> StyleCard(id, appearance, Modifier.weight(1f)) { onPick(id) } }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun StyleCard(id: StyleId, appearance: Appearance, modifier: Modifier, onPick: () -> Unit) {
    val spec = Styles.getValue(id)
    val picked = appearance.style == id
    val colors = MaterialTheme.colorScheme
    val edge = if (picked) BorderStroke(2.dp, colors.primary) else BorderStroke(1.dp, colors.outlineVariant)
    val shape = RoundedCornerShape(20.dp)
    Column(modifier.clip(shape).border(edge, shape).selectable(picked, role = Role.RadioButton, onClick = onPick).padding(10.dp)) {
        HomeTheme(Appearance(style = id, theme = appearance.theme, nightFrom = appearance.nightFrom, nightTo = appearance.nightTo)) {
            MiniHome(Modifier.fillMaxWidth().aspectRatio(0.95f).clip(RoundedCornerShape(12.dp)))
        }
        Text(spec.title, Modifier.padding(start = 2.dp, top = 10.dp), style = MaterialTheme.typography.titleSmall)
        Text(
            spec.summary,
            Modifier.padding(start = 2.dp, bottom = 2.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** A home page in miniature, in the look around it, on [wallpaper] when there is one to show. */
@Composable
internal fun MiniHome(modifier: Modifier, wallpaper: Gradient? = null) {
    val look = LocalLook.current
    val colors = MaterialTheme.colorScheme
    // The theme's fonts, which may not be the style's own.
    val clock = MaterialTheme.typography.displaySmall.fontFamily
    val words = MaterialTheme.typography.bodyMedium.fontFamily
    val icon = remember(look.icons.shape) { look.icons.shape.toShape() }
    // It is a picture, so its words keep their size when the phone's text is large.
    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1f)) {
        Box(modifier.background(colors.background).clearAndSetSemantics {}) {
            val image = wallpaper?.let { gradientImage(it, 120, 160) }
            if (image != null) Image(image, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
            Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Text("9:41", color = colors.onBackground, fontFamily = clock, fontSize = 20.sp)
                if (look.spec.textOnly) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        listOf("Phone", "Messages", "Camera").forEach {
                            Text(it, color = colors.onBackground, fontFamily = words, fontSize = 13.sp)
                        }
                    }
                } else if (look.spec.id == StyleId.LIST) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Phone" to colors.primary, "Messages" to colors.secondaryContainer, "Camera" to colors.primaryContainer)
                            .forEach { (name, tone) ->
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(18.dp).clip(icon).background(tone))
                                    Text(name, color = colors.onBackground, fontFamily = words, fontSize = 13.sp)
                                }
                            }
                    }
                } else {
                    if (look.spec.cards) {
                        val cards = Modifier.fillMaxWidth().weight(1f).padding(vertical = 8.dp)
                        Row(cards, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            val card = Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(look.spec.corner / 2))
                            Box(card.background(colors.primaryContainer))
                            Box(card.background(colors.surfaceContainerHigh))
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        listOf(colors.primary, colors.secondaryContainer, colors.primaryContainer, colors.surfaceContainerHighest).forEach {
                            Box(Modifier.size(22.dp).clip(icon).background(it))
                        }
                    }
                }
            }
        }
    }
}
