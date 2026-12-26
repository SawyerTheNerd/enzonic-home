package com.enzonic.home.ui.theme

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.enzonic.home.R
import com.enzonic.home.apps.IconLook
import com.enzonic.home.model.Appearance
import com.enzonic.home.model.Backdrop
import com.enzonic.home.model.DrawerMode
import com.enzonic.home.model.FontChoice
import com.enzonic.home.model.IconShape
import com.enzonic.home.model.SearchBarPlace
import com.enzonic.home.model.StyleId
import com.enzonic.home.model.ThemeMode
import java.time.LocalTime
import kotlinx.coroutines.delay

/** What makes one style different from another. Everything a user can override has its default here. */
@Immutable
data class StyleSpec(
    val id: StyleId,
    val title: String,
    val summary: String,
    val shape: IconShape,
    val themedIcons: Boolean,
    val backdrop: Backdrop,
    val labels: Boolean,
    val drawer: DrawerMode,
    val dockSearch: Boolean,
    /** Home shows names instead of icons. */
    val textOnly: Boolean,
    /** Panels sit on solid cards instead of directly on the backdrop. */
    val cards: Boolean,
    val corner: Dp,
    val display: FontFamily,
    val body: FontFamily,
) {
    val searchBar get() = if (dockSearch) SearchBarPlace.BELOW_DOCK else SearchBarPlace.OFF
}

val Onest = FontFamily(
    Font(R.font.onest_light, FontWeight.Light),
    Font(R.font.onest_regular, FontWeight.Normal),
    Font(R.font.onest_medium, FontWeight.Medium),
    Font(R.font.onest_semibold, FontWeight.SemiBold),
)

/** In the order they are offered. */
val Styles: Map<StyleId, StyleSpec> = listOf(
    StyleSpec(
        StyleId.LIST, "List", "Favourites in one line under a clock, the alphabet at the edge",
        IconShape.CIRCLE, themedIcons = false, Backdrop.DIMMED, labels = true, DrawerMode.LIST, dockSearch = false,
        textOnly = false, cards = false, corner = 20.dp, display = Onest, body = Onest,
    ),
    StyleSpec(
        StyleId.ENZONIC, "Enzonic", "A roomy grid with tiles, a dock and search within reach",
        IconShape.SQUIRCLE, themedIcons = false, Backdrop.DIMMED, labels = true, DrawerMode.GRID, dockSearch = true,
        textOnly = false, cards = true, corner = 20.dp, display = Onest, body = Onest,
    ),
    StyleSpec(
        StyleId.MATERIAL_YOU, "Material You", "The grid in your phone's own colours and font, with themed icons",
        IconShape.CIRCLE, themedIcons = true, Backdrop.WALLPAPER, labels = true, DrawerMode.GRID, dockSearch = true,
        textOnly = false, cards = true, corner = 28.dp, display = FontFamily.Default, body = FontFamily.Default,
    ),
    StyleSpec(
        StyleId.MINIMAL, "Minimal", "Names only, ink on paper",
        IconShape.CIRCLE, themedIcons = true, Backdrop.SOLID, labels = true, DrawerMode.LIST, dockSearch = false,
        textOnly = true, cards = false, corner = 8.dp, display = Onest, body = Onest,
    ),
    StyleSpec(
        StyleId.DASHBOARD, "Dashboard", "Tiles for the day first, small icons below",
        IconShape.ROUNDED, themedIcons = false, Backdrop.SOLID, labels = false, DrawerMode.GRID, dockSearch = false,
        textOnly = false, cards = true, corner = 24.dp, display = Onest, body = Onest,
    ),
).associateBy { it.id }

/** The chosen style with the user's own choices applied. */
@Immutable
class Look(val spec: StyleSpec, val choice: Appearance, val dark: Boolean, val icons: IconLook, val onBackdrop: Color) {
    val backdrop = choice.backdrop ?: spec.backdrop
    val labels = choice.labels.show ?: spec.labels
    val drawer = choice.drawer.mode ?: spec.drawer
    val searchBar = choice.pages.searchBar ?: spec.searchBar
    val iconSize: Dp = (if (spec.id == StyleId.DASHBOARD) 48.dp else 56.dp) * choice.iconScale
}

val LocalLook = staticCompositionLocalOf<Look> { error("HomeTheme is missing") }

/** The green of enzonic.com. Text and marks on dark surfaces only: on white it cannot be seen. */
val Lime = Color(0xFFB2FF00)

/** The near-black Home writes with on light, and is built on in the dark. */
val Ink = Color(0xFF0C0E09)

/** What Home writes with in the dark. */
private val Chalk = Color(0xFFF3F4F0)

internal val EnzonicDark = darkColorScheme(
    primary = Lime, onPrimary = Ink,
    primaryContainer = Color(0xFF2F4210), onPrimaryContainer = Color(0xFFECFFB8),
    inversePrimary = Color(0xFF3B5A00),
    secondary = Color(0xFFB9BEAD), onSecondary = Ink,
    secondaryContainer = Color(0xFF30352A), onSecondaryContainer = Chalk,
    tertiary = Lime, onTertiary = Ink,
    background = Ink, onBackground = Chalk,
    surface = Ink, onSurface = Chalk,
    surfaceVariant = Color(0xFF2A2C27), onSurfaceVariant = Color(0xFFB9BEAD),
    surfaceContainerLowest = Color(0xFF070805), surfaceContainerLow = Color(0xFF12140F),
    surfaceContainer = Color(0xFF181A15), surfaceContainerHigh = Color(0xFF1F211C), surfaceContainerHighest = Color(0xFF2A2C27),
    inverseSurface = Chalk, inverseOnSurface = Color(0xFF1F211C),
    outline = Color(0xFF6B7062), outlineVariant = Color(0xFF3A3C37),
    error = Color(0xFFFF9A8F), onError = Color(0xFF3A0906),
)

/** The same green made dark enough to read, and a little brighter for marks, which need less. */
internal val EnzonicLight = lightColorScheme(
    primary = Color(0xFF3B5A00), onPrimary = Color.White,
    primaryContainer = Color(0xFFDDF5A8), onPrimaryContainer = Color(0xFF1F3000),
    inversePrimary = Lime,
    secondary = Color(0xFF4F5547), onSecondary = Color.White,
    secondaryContainer = Color(0xFFE3ECCB), onSecondaryContainer = Color(0xFF1F3000),
    tertiary = Color(0xFF4E7A00), onTertiary = Color.White,
    background = Color(0xFFF3F4F0), onBackground = Ink,
    surface = Color(0xFFFAFBF7), onSurface = Ink,
    surfaceVariant = Color(0xFFE4E7DC), onSurfaceVariant = Color(0xFF4F5547),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFAFBF7),
    surfaceContainer = Color.White, surfaceContainerHigh = Color(0xFFE8EBE0), surfaceContainerHighest = Color(0xFFDEE2D4),
    inverseSurface = Color(0xFF1F211C), inverseOnSurface = Chalk,
    outline = Color(0xFF767C6B), outlineVariant = Color(0xFFCDD2C2),
    error = Color(0xFFB3261E), onError = Color.White,
)

/** Minimal has no accent at all: black on white or white on black. */
private fun monochrome(base: ColorScheme, ink: Color, paper: Color) = base.copy(
    primary = ink, onPrimary = paper, primaryContainer = base.surfaceContainerHighest, onPrimaryContainer = ink,
    tertiary = ink, onTertiary = paper, background = paper, onBackground = ink, surface = paper, onSurface = ink,
    secondaryContainer = base.surfaceContainerHighest, onSecondaryContainer = ink,
)

internal fun colors(style: StyleId, dark: Boolean, context: Context?): ColorScheme {
    val base = if (dark) EnzonicDark else EnzonicLight
    return when (style) {
        StyleId.MATERIAL_YOU -> when {
            Build.VERSION.SDK_INT < 31 || context == null -> if (dark) darkColorScheme() else lightColorScheme()
            dark -> dynamicDarkColorScheme(context)
            else -> dynamicLightColorScheme(context)
        }
        StyleId.MINIMAL -> if (dark) monochrome(base, Chalk, Color.Black) else monochrome(base, Ink, Color.White).copy(surfaceContainer = Color(0xFFEFF1E9))
        StyleId.DASHBOARD -> if (dark) base.copy(background = base.surfaceContainerLowest) else base
        StyleId.ENZONIC, StyleId.LIST -> base
    }
}

private fun device(name: String) = FontFamily(
    listOf(FontWeight.Light, FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold).map { Font(DeviceFontFamilyName(name), it) },
)

/** The chosen font for headings and for text. */
private fun fonts(choice: FontChoice, spec: StyleSpec, context: Context): Pair<FontFamily, FontFamily> {
    val one = when (choice) {
        FontChoice.STYLE -> return spec.display to spec.body
        FontChoice.PHONE -> FontFamily.Default
        FontChoice.LIGHT -> device("sans-serif-light")
        FontChoice.CONDENSED -> device("sans-serif-condensed")
        FontChoice.SERIF -> FontFamily.Serif
        FontChoice.MONO -> FontFamily.Monospace
        FontChoice.CASUAL -> device("casual")
        FontChoice.CURSIVE -> device("cursive")
        // A damaged file would otherwise crash the first text drawn with it.
        FontChoice.OWN -> ownFont(context).takeIf { it.length() > 0 }?.let { file ->
            runCatching { FontFamily(Typeface.Builder(file).build()!!) }.getOrNull()
        } ?: return spec.display to spec.body
    }
    return one to one
}

/** What each role is for is in docs/design.md. */
private fun typography(display: FontFamily, body: FontFamily): Typography {
    fun text(size: Float, line: Float, weight: FontWeight, family: FontFamily = body, spacing: Float = 0f) = TextStyle(
        fontFamily = family, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, letterSpacing = spacing.em,
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    )
    return Typography(
        displayLarge = text(76f, 80f, FontWeight.Light, display, -0.035f),
        displayMedium = text(48f, 52f, FontWeight.Light, display, -0.03f),
        displaySmall = text(36f, 40f, FontWeight.Light, display, -0.02f),
        headlineLarge = text(32f, 38f, FontWeight.Medium, body, -0.02f),
        headlineMedium = text(28f, 34f, FontWeight.Medium, body, -0.02f),
        headlineSmall = text(24f, 30f, FontWeight.Medium, body, -0.015f),
        titleLarge = text(20f, 26f, FontWeight.Medium, body, -0.01f),
        titleMedium = text(16f, 22f, FontWeight.SemiBold),
        titleSmall = text(14f, 20f, FontWeight.Medium),
        bodyLarge = text(16f, 22f, FontWeight.Normal),
        bodyMedium = text(14f, 20f, FontWeight.Normal),
        bodySmall = text(13f, 18f, FontWeight.Normal),
        labelLarge = text(14f, 20f, FontWeight.Medium),
        labelMedium = text(12.5f, 16f, FontWeight.Medium),
        labelSmall = text(11.5f, 14f, FontWeight.Medium),
    )
}

private fun shapes(corner: Dp) = Shapes(
    extraSmall = RoundedCornerShape(corner / 3),
    small = RoundedCornerShape(corner / 2),
    medium = RoundedCornerShape(corner * 3 / 4),
    large = RoundedCornerShape(corner),
    extraLarge = RoundedCornerShape(corner * 5 / 4),
)

@Composable
fun isDark(appearance: Appearance) = when (appearance.theme) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
    ThemeMode.TIMES -> isNight(appearance)
}

@Composable
private fun isNight(appearance: Appearance): Boolean {
    fun now() = LocalTime.now().let { appearance.isNight(it.hour * 60 + it.minute) }
    val owner = LocalLifecycleOwner.current
    val night by produceState(now(), appearance.nightFrom, appearance.nightTo) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = now()
                delay(20_000)
            }
        }
    }
    return night
}

/** Handed down so that previews inside a themed page don't each ask and listen. */
private val LocalWallpaperBright = compositionLocalOf<Boolean?> { null }

/** True when the wallpaper is bright enough that Android recommends dark text on it. */
@Composable
private fun wallpaperIsBright(): Boolean {
    val context = LocalContext.current
    val manager = remember { WallpaperManager.getInstance(context) }
    // Before Android 12 there is no such advice, so go by the wallpaper's main colour.
    fun read(c: android.app.WallpaperColors?) = when {
        c == null -> false
        Build.VERSION.SDK_INT >= 31 -> c.colorHints and android.app.WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0
        else -> textOn(Color(c.primaryColor.toArgb())) != Color.White
    }
    // The wallpaper service can fail, and this runs while Home is drawn: go without its advice rather than close.
    var bright by remember {
        mutableStateOf(read(runCatching { manager.getWallpaperColors(WallpaperManager.FLAG_SYSTEM) }.getOrNull()))
    }
    DisposableEffect(manager) {
        val listener = WallpaperManager.OnColorsChangedListener { colors, which ->
            if (which and WallpaperManager.FLAG_SYSTEM != 0) bright = read(colors)
        }
        runCatching { manager.addOnColorsChangedListener(listener, Handler(Looper.getMainLooper())) }
        onDispose { runCatching { manager.removeOnColorsChangedListener(listener) } }
    }
    return bright
}

@Composable
fun HomeTheme(appearance: Appearance, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val spec = Styles.getValue(appearance.style)
    val dark = isDark(appearance)
    val bright = LocalWallpaperBright.current ?: wallpaperIsBright()
    // Wallpaper colours change without a configuration change on some phones, so key on brightness too.
    // The resources' own configuration is one object changed in place, which would never count as a new key.
    val configuration = LocalConfiguration.current
    val scheme = remember(appearance.style, appearance.accent, dark, bright, configuration) {
        val own = colors(appearance.style, dark, context)
        appearance.accent?.let { own.withAccent(Color(it or 0xFF000000.toInt()), dark) } ?: own
    }
    val (display, body) = remember(spec, appearance.font, ownFontVersion) { fonts(appearance.font, spec, context) }
    val look = remember(appearance, dark, scheme, bright, display, body) {
        val onBackdrop = when (appearance.backdrop ?: spec.backdrop) {
            Backdrop.SOLID -> scheme.onBackground
            Backdrop.DIMMED -> if (dark) Color.White else scheme.onBackground
            Backdrop.WALLPAPER -> if (bright) Ink else Color.White
        }
        val tint = if (appearance.themedIcons ?: spec.themedIcons) {
            scheme.primaryContainer.toArgb() to scheme.onPrimaryContainer.toArgb()
        } else null
        // The clock and page titles take their font from here, so it has to be the chosen one.
        Look(spec.copy(display = display, body = body), appearance, dark, IconLook(appearance.shape ?: spec.shape, tint), onBackdrop)
    }
    MaterialTheme(
        colorScheme = scheme,
        typography = remember(display, body) { typography(display, body) },
        shapes = remember(spec) { shapes(spec.corner) },
    ) {
        CompositionLocalProvider(LocalLook provides look, LocalWallpaperBright provides bright, content = content)
    }
}
