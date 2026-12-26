package com.enzonic.home.settings

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Build
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.enzonic.home.Graph
import com.enzonic.home.ui.DialogBarIcons
import com.enzonic.home.ui.Edge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A soft round light. [x] and [y] are shares of the width and height, [radius] of the height. */
class Glow(val x: Float, val y: Float, val radius: Float, val colour: Long)

/** A wallpaper drawn in code: [colours] from the top down, with [glows] on them. */
class Gradient(val name: String, val colours: List<Long>, val glows: List<Glow> = emptyList())

val Gradients = listOf(
    // The glow stays low and dim, so white names can be read even where it is brightest.
    Gradient(
        "Enzonic", listOf(0xFF0C0E09, 0xFF0C0E09, 0xFF0A3018),
        listOf(
            Glow(0.8f, 1.02f, 0.55f, 0x80185C2E), Glow(0.85f, 1.04f, 0.4f, 0x331FA86A),
            Glow(0.9f, 1.05f, 0.3f, 0x265EE05A), Glow(0.95f, 1.06f, 0.2f, 0x26C6FF6A),
        ),
    ),
    Gradient(
        "Dusk", listOf(0xFF0F1626, 0xFF222D49, 0xFF4A4470, 0xFF8A5A73),
        listOf(Glow(0.72f, 0.88f, 0.34f, 0xB3FFC46B)),
    ),
    Gradient("Morning", listOf(0xFFBFD0EE, 0xFFE4E9F6, 0xFFFBE6CE), listOf(Glow(0.3f, 0.82f, 0.4f, 0x99FFD9A0))),
    Gradient("Ember", listOf(0xFF140D14, 0xFF3A1C28, 0xFF7A3328), listOf(Glow(0.5f, 1.05f, 0.5f, 0xCCFF9A4A))),
    Gradient("Forest", listOf(0xFF07130F, 0xFF0F2A21, 0xFF1F4A36), listOf(Glow(0.15f, 0.2f, 0.4f, 0x5522C55E))),
    Gradient("Sorbet", listOf(0xFFFFD3C4, 0xFFF7B9D2, 0xFFC7B8F2), listOf(Glow(0.8f, 0.12f, 0.35f, 0x99FFE9B0))),
    Gradient("Deep sea", listOf(0xFF031220, 0xFF06334A, 0xFF0B5C6B), listOf(Glow(0.6f, 1f, 0.45f, 0x662BD9C4))),
    Gradient(
        "Northern lights", listOf(0xFF050A18, 0xFF0B1730, 0xFF0D1F2D),
        listOf(Glow(0.2f, 0.28f, 0.3f, 0x8036E0A0), Glow(0.85f, 0.45f, 0.34f, 0x666F7BFF)),
    ),
    Gradient("Graphite", listOf(0xFF23262D, 0xFF121317, 0xFF08090B)),
    Gradient("Sand", listOf(0xFFF3ECDF, 0xFFE4D3B8, 0xFFC9AE8C)),
    Gradient("Plum", listOf(0xFF160F2A, 0xFF34205A, 0xFF5B2F6E), listOf(Glow(0.85f, 0.8f, 0.4f, 0x66FF7AB0))),
)

/** Draws the wallpaper at [width] by [height]. The same code makes the previews, so they show what will be set. */
fun Gradient.render(width: Int, height: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    // Dithering hides the steps a long, gentle fade would otherwise show.
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    paint.shader = LinearGradient(0f, 0f, 0f, height.toFloat(), IntArray(colours.size) { colours[it].toInt() }, null, Shader.TileMode.CLAMP)
    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    for (glow in glows) {
        val colour = glow.colour.toInt()
        paint.shader = RadialGradient(
            glow.x * width, glow.y * height, glow.radius * height, colour, colour and 0x00FFFFFF, Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    }
    return bitmap
}

/** The whole screen held upright, bars included. */
private fun screenSize(context: Context): Pair<Int, Int> {
    val manager = context.getSystemService(WindowManager::class.java)
    val (w, h) = if (Build.VERSION.SDK_INT >= 30) {
        manager.maximumWindowMetrics.bounds.let { it.width() to it.height() }
    } else {
        @Suppress("DEPRECATION")
        DisplayMetrics().also(manager.defaultDisplay::getRealMetrics).let { it.widthPixels to it.heightPixels }
    }
    return minOf(w, h) to maxOf(w, h)
}

/** Where a wallpaper goes. */
private enum class Target(val title: String, val flags: Int) {
    HOME("Home screen", WallpaperManager.FLAG_SYSTEM),
    LOCK("Lock screen", WallpaperManager.FLAG_LOCK),
    BOTH("Both", WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK),
}

/** Sets the wallpaper and says how it went. Runs on the graph's scope, so leaving the page doesn't stop it halfway. */
private suspend fun setWallpaper(graph: Graph, context: Context, gradient: Gradient, flags: Int): String {
    val (width, height) = screenSize(context)
    val app = graph.app
    return graph.scope.async(Dispatchers.IO) {
        val refused = "This phone doesn't let apps change the wallpaper here"
        val failed = "The wallpaper could not be set. Try again."
        try {
            val manager = WallpaperManager.getInstance(app)
            if (!manager.isWallpaperSupported || !manager.isSetWallpaperAllowed) return@async refused
            val bitmap = gradient.render(width, height)
            val id = manager.setBitmap(bitmap, null, true, flags)
            bitmap.recycle()
            if (id == 0) failed else "Wallpaper set"
        } catch (e: Exception) {
            // Makers add their own failures to the documented IOException and SecurityException.
            Log.w("Wallpaper", "Could not set ${gradient.name}", e)
            failed
        }
    }.await()
}

/** A preview of the wallpaper, drawn off the main thread. */
@Composable
internal fun gradientImage(gradient: Gradient, width: Int = 180, height: Int = 360): ImageBitmap? {
    val image by produceState<ImageBitmap?>(null, gradient.name, width, height) {
        value = withContext(Dispatchers.Default) { gradient.render(width, height).asImageBitmap() }
    }
    return image
}

@Composable
internal fun GradientPicture(gradient: Gradient, modifier: Modifier) {
    val image = gradientImage(gradient)
    Box(modifier) {
        if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

/** The wallpapers side by side. Tapping one shows it large, where it can be set. */
@Composable
fun GradientChoices(graph: Graph) {
    var shown by rememberSaveable { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current

    LazyRow(contentPadding = PaddingValues(horizontal = Edge, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(Gradients, key = { it.name }) { gradient ->
            Column(
                Modifier.width(84.dp).clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button, onClickLabel = "Preview") { shown = gradient.name },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                GradientPicture(gradient, Modifier.size(84.dp, 150.dp).clip(RoundedCornerShape(12.dp)).clearAndSetSemantics {})
                Text(gradient.name, Modifier.padding(top = 6.dp, bottom = 2.dp), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    message?.let {
        Text(
            it,
            Modifier.padding(horizontal = Edge, vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium,
        )
    }

    val gradient = Gradients.firstOrNull { it.name == shown } ?: return
    PreviewDialog(gradient, onClose = { shown = null }) {
        Text("${gradient.name} replaces your wallpaper. Home can't bring the old one back.", style = MaterialTheme.typography.bodyMedium)
        Target.entries.forEach { target ->
            TextButton({
                shown = null
                message = "Setting the wallpaper"
                scope.launch { message = setWallpaper(graph, context, gradient, target.flags) }
            }, Modifier.fillMaxWidth()) { Text("Set on ${target.title.lowercase()}") }
        }
        TextButton({ shown = null }, Modifier.fillMaxWidth()) { Text("Cancel") }
    }
}

/** Sets [gradient] on the home screen only, for a theme that brings one. */
internal suspend fun setHomeWallpaper(graph: Graph, context: Context, gradient: Gradient) =
    setWallpaper(graph, context, gradient, Target.HOME.flags)

/** A full screen showing [gradient] with what can be done about it low down. */
@Composable
internal fun PreviewDialog(gradient: Gradient?, onClose: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val top = gradient?.let { Color(it.colours.first()) } ?: MaterialTheme.colorScheme.background
        DialogBarIcons(statusDark = top.luminance() > 0.4f)
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.BottomCenter) {
            if (gradient != null) GradientPicture(gradient, Modifier.fillMaxSize())
            Surface(
                Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                // Scrolls so that large text can't push the buttons off the screen.
                Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(Edge)) { content() }
            }
        }
    }
}
