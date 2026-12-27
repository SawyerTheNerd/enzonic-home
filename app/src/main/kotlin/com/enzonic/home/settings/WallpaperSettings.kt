package com.enzonic.home.settings

import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.graph
import com.enzonic.home.model.Backdrop
import com.enzonic.home.ui.ActionRow
import com.enzonic.home.ui.ChoiceRow
import com.enzonic.home.ui.DialogBarIcons
import com.enzonic.home.ui.Edge
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.SectionTitle
import com.enzonic.home.ui.theme.Styles

// What the preview shows is kept as text, so it is still there after Android starts the screen again.
private const val PHOTO = "photo:"
private const val DESIGN = "design:"
private const val COLOUR = "colour:"

/** Quiet colours that names and icons stay readable on. */
private val PlainColours = listOf(
    "Black" to 0xFF000000, "Graphite" to 0xFF23272B, "Navy" to 0xFF14213D, "Pine" to 0xFF12372A, "Plum" to 0xFF3A1F3D,
    "Brick" to 0xFF6B2D26, "Steel" to 0xFF4A6274, "Sage" to 0xFF8FA58B, "Sky" to 0xFFA9CCE3, "Blush" to 0xFFE8C4C4,
    "Sand" to 0xFFE3D5B8, "White" to 0xFFFFFFFF,
).map { (name, colour) -> name to colour.toInt() }

private val CutSaver = listSaver<PhotoCut, Float>({ listOf(it.x, it.y, it.zoom) }, { PhotoCut(it[0], it[1], it[2]) })

/** The wallpaper, picked and set without leaving Home. */
@Composable
fun WallpaperSettings(host: SettingsActivity) {
    val graph = host.graph
    val appearance by graph.appearance.state.collectAsStateWithLifecycle()
    val state by graph.wallpaper.state.collectAsStateWithLifecycle()
    val backdrop = appearance.backdrop ?: Styles.getValue(appearance.style).backdrop
    var shown by rememberSaveable { mutableStateOf<String?>(null) }
    var cut by rememberSaveable(stateSaver = CutSaver) { mutableStateOf(PhotoCut()) }
    var problem by remember { mutableStateOf<String?>(null) }
    var mixing by rememberSaveable { mutableStateOf(false) }
    var mixed by rememberSaveable { mutableIntStateOf(PlainColours[2].second) }

    fun show(what: String) {
        graph.wallpaper.forget()
        problem = null
        cut = PhotoCut()
        shown = what
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) show("$PHOTO$uri") }
    LaunchedEffect(state) { if (state.step == WallpaperStep.DONE) shown = null }
    DisposableEffect(host) { onDispose { if (!host.isChangingConfigurations) graph.wallpaper.forget() } }

    ActionRow("Choose a photo", icon = Glyphs.Wallpaper, detail = "Move it and zoom in before you set it") {
        graph.wallpaper.forget()
        problem = null
        runCatching { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            .onFailure { problem = "This phone has no way to choose a photo." }
    }
    val said = problem ?: state.takeIf { shown == null }?.let {
        val hidden = it.step == WallpaperStep.DONE && it.place != WallpaperPlace.LOCK && backdrop == Backdrop.SOLID
        if (hidden) "Wallpaper set. To see it, choose Wallpaper under Behind the home screen." else it.step.message
    }
    if (said != null) {
        // The page may be scrolled down to the colours, with this out of sight above them.
        val view = remember { BringIntoViewRequester() }
        LaunchedEffect(said) {
            withFrameNanos { }
            view.bringIntoView()
        }
        Note(said, problem != null || state.step.wrong, Modifier.bringIntoViewRequester(view).padding(horizontal = Edge, vertical = 4.dp))
    }

    SectionTitle("Designs")
    GradientChoices { show("$DESIGN${it.name}") }

    SectionTitle("Plain colours")
    ColourChoices { show("$COLOUR$it") }
    ActionRow("Mix a colour", icon = Glyphs.Palette) { mixing = true }

    SectionTitle("On the home screen")
    ChoiceRow(
        "Behind the home screen", Backdrop.entries, backdrop, { it.title },
        detail = if (backdrop == Backdrop.SOLID) "Your wallpaper is hidden now" else null,
    ) { choice -> graph.appearance.update { it.copy(backdrop = choice) } }

    SectionTitle("More wallpapers")
    ActionRow("Live wallpapers and other apps", icon = Glyphs.Apps, detail = "Opens your phone's own choice of wallpapers") {
        graph.wallpaper.forget()
        problem = null
        runCatching { host.startActivity(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), null)) }
            .onFailure { problem = "This phone has no other wallpapers to open." }
    }

    if (mixing) MixColour(mixed, "It fills the whole screen.", onDismiss = { mixing = false }) {
        mixing = false
        mixed = it
        show("$COLOUR$it")
    }

    val what = shown ?: return
    val screen = with(LocalContext.current) { remember(LocalConfiguration.current) { screenSize(this) } }
    val close = { shown = null }
    when {
        what.startsWith(PHOTO) -> PhotoPreview(host, what.removePrefix(PHOTO), screen, state, cut, { cut = it }, close) {
            shown = null
            problem = "That photo couldn't be opened. Choose it again, or pick another one."
        }
        what.startsWith(COLOUR) -> {
            val colour = what.removePrefix(COLOUR).toInt()
            WallpaperPreview(
                "Plain colour", screen, state, close,
                onSet = { place -> graph.wallpaper.set(place) { plainWallpaper(colour, screen.first, screen.second) } },
                picture = { Box(it.background(Color(colour or -0x1000000))) },
            )
        }
        else -> Gradients.firstOrNull { it.name == what.removePrefix(DESIGN) }?.let { gradient ->
            WallpaperPreview(
                gradient.name, screen, state, close,
                onSet = { place -> graph.wallpaper.set(place) { gradient.render(screen.first, screen.second) } },
                picture = { GradientPicture(gradient, it, width = 360 * screen.first / screen.second) },
            )
        }
    }
}

private val WallpaperStep.wrong get() = this == WallpaperStep.FAILED || this == WallpaperStep.REFUSED

@Composable
private fun Note(text: String, wrong: Boolean, modifier: Modifier) {
    Text(
        text,
        modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyMedium,
        color = if (wrong) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColourChoices(onPick: (Int) -> Unit) {
    FlowRow(Modifier.padding(horizontal = Edge - 4.dp, vertical = 4.dp)) {
        PlainColours.forEach { (name, colour) ->
            Box(
                Modifier.size(52.dp).clip(CircleShape)
                    .clickable(role = Role.Button, onClickLabel = "Preview") { onPick(colour) }
                    .semantics { contentDescription = name }
                    // The line keeps black and white apart from a page in the same colour.
                    .padding(6.dp).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape).clip(CircleShape).background(Color(colour)),
            )
        }
    }
}

@Composable
private fun PhotoPreview(
    host: SettingsActivity,
    uri: String,
    screen: Pair<Int, Int>,
    state: WallpaperState,
    cut: PhotoCut,
    onCut: (PhotoCut) -> Unit,
    onClose: () -> Unit,
    onUnreadable: () -> Unit,
) {
    var photo by remember(uri) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(uri) {
        val opened = openPhoto(host, uri.toUri(), screen)
        if (opened == null) onUnreadable() else photo = opened
    }
    val open = photo
    val fit = remember(open, screen) { open?.let { PhotoFit(it.width, it.height, screen.first, screen.second) } }
    WallpaperPreview(
        "Your photo", screen, state, onClose,
        onSet = open?.let { bitmap -> { place -> host.graph.wallpaper.set(place) { bitmap.cutOut(cut, screen) } } },
        controls = {
            Text("Drag the photo to move it. Pinch it or use the slider to zoom.", style = MaterialTheme.typography.bodyMedium)
            Slider(
                cut.zoom,
                { zoom -> if (fit != null) onCut(fit.change(cut, zoomBy = zoom / cut.zoom)) },
                Modifier.semantics { contentDescription = "Zoom" },
                enabled = fit != null,
                valueRange = 1f..MOST_ZOOM,
            )
        },
    ) { modifier ->
        if (open != null && fit != null) {
            PhotoFrame(open, fit, cut, onCut, modifier)
        } else {
            Box(modifier.background(MaterialTheme.colorScheme.surfaceContainer), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.semantics { contentDescription = "Opening the photo" })
            }
        }
    }
}

/** The photo as the screen will cut it. Fingers move and zoom it; a screen reader has actions for the same. */
@Composable
private fun PhotoFrame(photo: Bitmap, fit: PhotoFit, cut: PhotoCut, onCut: (PhotoCut) -> Unit, modifier: Modifier) {
    val image = remember(photo) { photo.asImageBitmap() }
    val latest by rememberUpdatedState(cut)
    val change by rememberUpdatedState(onCut)
    val area = fit.area(cut)
    fun move(name: String, byX: Float, byY: Float) = CustomAccessibilityAction(name) {
        change(fit.change(latest, byX = byX, byY = byY))
        true
    }
    Canvas(
        modifier.clipToBounds().background(Color.Black)
            .pointerInput(fit) {
                detectTransformGestures { at, by, zoom, _ ->
                    val (w, h) = size.width.toFloat() to size.height.toFloat()
                    change(fit.change(latest, zoom, by.x / w, by.y / h, at.x / w, at.y / h))
                }
            }
            .semantics {
                contentDescription = "Your photo, as it will fill the screen"
                customActions = buildList {
                    if (area.left > 0.5f) add(move("Show more on the left", 0.2f, 0f))
                    if (area.right < fit.width - 0.5f) add(move("Show more on the right", -0.2f, 0f))
                    if (area.top > 0.5f) add(move("Show more at the top", 0f, 0.2f))
                    if (area.bottom < fit.height - 0.5f) add(move("Show more at the bottom", 0f, -0.2f))
                }
            },
    ) {
        withTransform({
            scale(size.width / area.width, size.height / area.height, androidx.compose.ui.geometry.Offset.Zero)
            translate(-area.left, -area.top)
        }) { drawImage(image) }
    }
}

/**
 * A wallpaper before it is set, in a frame of the screen's shape so that nothing of it is covered, with the choice of
 * where it goes below. [onSet] is null until there is something to set.
 */
@Composable
private fun WallpaperPreview(
    title: String,
    screen: Pair<Int, Int>,
    state: WallpaperState,
    onClose: () -> Unit,
    onSet: ((WallpaperPlace) -> Unit)?,
    controls: @Composable ColumnScope.() -> Unit = {},
    picture: @Composable (Modifier) -> Unit,
) {
    var place by rememberSaveable { mutableStateOf(WallpaperPlace.HOME) }
    val busy = state.step == WallpaperStep.BUSY
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        DialogBarIcons()
        BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()) {
            val room = maxHeight
            val frame: @Composable (Modifier) -> Unit = { modifier ->
                Box(modifier.padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                    val shape = MaterialTheme.shapes.large
                    picture(
                        Modifier.aspectRatio(screen.first.toFloat() / screen.second, matchHeightConstraintsFirst = true)
                            .clip(shape).border(1.dp, MaterialTheme.colorScheme.outline, shape),
                    )
                }
            }
            val choices: @Composable (Modifier) -> Unit = { modifier ->
                // Scrolls so that large text can't push the buttons off the screen.
                Column(modifier.verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
                    Column(Modifier.padding(horizontal = Edge)) {
                        Text(title, Modifier.semantics { heading() }.padding(bottom = 4.dp), style = MaterialTheme.typography.headlineSmall)
                        controls()
                    }
                    ChoiceRow("Where", WallpaperPlace.entries, place, { it.title }) { place = it }
                    Column(Modifier.padding(horizontal = Edge)) {
                        val wrong = state.step.wrong
                        Note(
                            state.step.message?.takeIf { wrong || busy } ?: "It replaces the one you have. Home can't bring the old one back.",
                            wrong, Modifier.padding(bottom = 8.dp),
                        )
                        Button(
                            { onSet?.invoke(place) },
                            Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            enabled = onSet != null && !busy,
                        ) { Text("Set on ${place.title.lowercase()}") }
                        TextButton(onClose, Modifier.fillMaxWidth()) { Text(if (busy) "Close" else "Cancel") }
                    }
                }
            }
            if (maxWidth > room) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    frame(Modifier.weight(1f))
                    choices(Modifier.weight(1f))
                }
            } else {
                Column {
                    frame(Modifier.weight(1f).fillMaxWidth())
                    choices(Modifier.fillMaxWidth().heightIn(max = room * 0.6f))
                }
            }
        }
    }
}
