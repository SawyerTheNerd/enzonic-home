package com.enzonic.home.settings

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import androidx.core.graphics.createBitmap
import com.enzonic.home.Graph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where a wallpaper goes. */
enum class WallpaperPlace(val title: String, val flags: Int) {
    HOME("Home screen", WallpaperManager.FLAG_SYSTEM),
    LOCK("Lock screen", WallpaperManager.FLAG_LOCK),
    BOTH("Both", WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK),
}

/** How far setting a wallpaper is, and what to say about it. */
enum class WallpaperStep(val message: String?) {
    IDLE(null),
    BUSY("Setting the wallpaper"),
    DONE("Wallpaper set"),
    FAILED("The wallpaper could not be set. Try again."),
    REFUSED("This phone doesn't let apps change the wallpaper here"),
}

/** [quiet] is for a wallpaper nobody waits for any more: it is still set, but nothing is said about it. */
data class WallpaperState(
    val step: WallpaperStep = WallpaperStep.IDLE,
    val place: WallpaperPlace = WallpaperPlace.HOME,
    val quiet: Boolean = false,
)

/**
 * Sets wallpapers and remembers how it went. It is kept with the process, since a new wallpaper changes the phone's
 * colours from Android 12 on, and with those Android starts the settings screen again.
 */
class WallpaperSetter(private val graph: Graph) {
    private val current = MutableStateFlow(WallpaperState())
    val state: StateFlow<WallpaperState> get() = current

    /** Does nothing while another wallpaper is being set. */
    fun set(place: WallpaperPlace, draw: () -> Bitmap) {
        val before = current.value
        if (before.step == WallpaperStep.BUSY || !current.compareAndSet(before, WallpaperState(WallpaperStep.BUSY, place))) return
        graph.scope.launch {
            val step = apply(place, draw)
            current.update { if (it.quiet) WallpaperState() else WallpaperState(step, place) }
        }
    }

    /** Says nothing more about the last wallpaper, also when it is still being set. */
    fun forget() = current.update { if (it.step == WallpaperStep.BUSY) it.copy(quiet = true) else WallpaperState() }

    /** Runs on the graph's scope, so leaving the page doesn't stop it halfway. */
    suspend fun apply(place: WallpaperPlace, draw: () -> Bitmap): WallpaperStep = graph.scope.async(Dispatchers.IO) {
        try {
            val manager = WallpaperManager.getInstance(graph.app)
            if (!manager.isWallpaperSupported || !manager.isSetWallpaperAllowed) return@async WallpaperStep.REFUSED
            val bitmap = draw()
            val id = manager.setBitmap(bitmap, null, true, place.flags)
            bitmap.recycle()
            if (id == 0) WallpaperStep.FAILED else WallpaperStep.DONE
        } catch (e: Exception) {
            // Makers add their own failures to the documented IOException and SecurityException.
            Log.w("Wallpaper", "Could not set it", e)
            WallpaperStep.FAILED
        } catch (e: OutOfMemoryError) {
            Log.w("Wallpaper", "Not enough memory to set it", e)
            WallpaperStep.FAILED
        }
    }.await()
}

/** Sets [gradient] on the home screen only, for a theme that brings one. Says how it went. */
internal suspend fun setHomeWallpaper(graph: Graph, context: Context, gradient: Gradient): String? {
    val (width, height) = screenSize(context)
    return graph.wallpaper.apply(WallpaperPlace.HOME) { gradient.render(width, height) }.message
}

/**
 * The whole screen, bars included. A phone counts as held upright, as its home screen is; a tablet or an unfolded
 * phone as it is held now.
 */
internal fun screenSize(context: Context): Pair<Int, Int> {
    val manager = context.getSystemService(WindowManager::class.java)
    val (w, h) = if (Build.VERSION.SDK_INT >= 30) {
        manager.maximumWindowMetrics.bounds.let { it.width() to it.height() }
    } else {
        @Suppress("DEPRECATION")
        DisplayMetrics().also(manager.defaultDisplay::getRealMetrics).let { it.widthPixels to it.heightPixels }
    }
    val large = minOf(w, h) >= 600 * context.resources.displayMetrics.density
    return if (large) w to h else minOf(w, h) to maxOf(w, h)
}

/** Opens a photo the right way up and no larger than a wallpaper needs. Null when it can't be read. */
internal suspend fun openPhoto(context: Context, uri: Uri, screen: Pair<Int, Int>): Bitmap? = withContext(Dispatchers.IO) {
    try {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            // Software memory, since it is drawn onto our own canvas too.
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val (width, height) = photoSize(info.size.width, info.size.height, screen.first, screen.second)
            decoder.setTargetSize(width, height)
        }.apply { setHasMipMap(true) } // Keeps fine detail from flickering in the small preview.
    } catch (e: Exception) {
        // Unreadable or unsupported files and a provider that withdrew access surface as several exception types.
        Log.w("Wallpaper", "Could not open the photo", e)
        null
    } catch (e: OutOfMemoryError) {
        Log.w("Wallpaper", "The photo is too big", e)
        null
    }
}

/** The part of the photo that [cut] picks, at the size of the [screen]. */
internal fun Bitmap.cutOut(cut: PhotoCut, screen: Pair<Int, Int>): Bitmap {
    val (width, height) = screen
    val area = PhotoFit(this.width, this.height, width, height).area(cut)
    val out = createBitmap(width, height)
    val canvas = Canvas(out)
    // A picture with see-through parts would otherwise turn out differently on each phone.
    canvas.drawColor(android.graphics.Color.BLACK)
    // Moved and scaled as a whole, since the edges of the part rarely fall on whole pixels.
    canvas.scale(width / area.width, height / area.height)
    canvas.translate(-area.left, -area.top)
    canvas.drawBitmap(this, Rect(0, 0, this.width, this.height), RectF(0f, 0f, this.width.toFloat(), this.height.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
    return out
}

internal fun plainWallpaper(colour: Int, width: Int, height: Int): Bitmap =
    createBitmap(width, height).apply { eraseColor(colour or -0x1000000) }
