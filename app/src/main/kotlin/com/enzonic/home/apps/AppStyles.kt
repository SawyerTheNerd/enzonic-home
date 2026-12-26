package com.enzonic.home.apps

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.net.Uri
import android.util.Log
import com.enzonic.home.Graph
import com.enzonic.home.settings.isPlainName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File
import java.util.UUID

/**
 * What the owner chose for one app or item. The icon is either [drawable] from the icon pack [pack], or [picture], a file
 * in `files/home/icons`.
 */
@Serializable
data class OwnStyle(val name: String? = null, val pack: String? = null, val drawable: String? = null, val picture: String? = null) {
    val hasIcon get() = picture != null || (pack != null && drawable != null)
    val isEmpty get() = name == null && !hasIcon

    fun withPackIcon(pack: String, drawable: String) = copy(pack = pack, drawable = drawable, picture = null)
    fun withPicture(file: String) = copy(pack = null, drawable = null, picture = file)
    fun withoutIcon() = copy(pack = null, drawable = null, picture = null)
}

/** Keys are an app's [com.enzonic.home.model.AppKey] as text, or an item's id. */
@Serializable
data class OwnStyles(val entries: Map<String, OwnStyle> = emptyMap()) {
    /** The new set, and the picture file nothing uses any more. */
    fun change(id: String, edit: (OwnStyle) -> OwnStyle): Pair<OwnStyles, String?> {
        val before = entries[id] ?: OwnStyle()
        val after = edit(before)
        val next = OwnStyles(if (after.isEmpty) entries - id else entries + (id to after))
        return next to before.picture?.takeIf { old -> next.entries.values.none { it.picture == old } }
    }
}

/** How to decode a picture: at [width] by [height], keeping the square of [side] at [left], [top] of that. */
data class PictureCut(val width: Int, val height: Int, val left: Int, val top: Int, val side: Int)

/** Shrinks a picture until its shorter side is at most [size], and takes the middle square. */
fun pictureCut(width: Int, height: Int, size: Int): PictureCut {
    val shorter = minOf(width, height).coerceAtLeast(1)
    val to = minOf(shorter, size)
    // Long arithmetic, since a panorama's long side times the size overflows an Int.
    val w = (width.toLong() * to / shorter).toInt().coerceAtLeast(1)
    val h = (height.toLong() * to / shorter).toInt().coerceAtLeast(1)
    val side = minOf(w, h)
    return PictureCut(w, h, (w - side) / 2, (h - side) / 2, side)
}

/** A name from a restored file must not reach outside [folder]; such a name points at a picture that isn't there. */
fun pictureIn(folder: File, name: String) = File(folder, if (isPlainName(name)) name else "refused")

/** Icons and names the owner chose for single apps, folders and items. Stays on this phone. */
class AppStyles(private val graph: Graph) {
    private val store = graph.store("app-styles", OwnStyles.serializer(), OwnStyles())
    private val folder = File(graph.app.filesDir, "home/icons")

    val state: StateFlow<OwnStyles> get() = store.state

    fun of(id: String): OwnStyle? = store.value.entries[id]

    fun pictureFile(name: String) = pictureIn(folder, name)

    /** A null or blank [name] goes back to the original one. */
    fun setName(id: String, name: String?) = change(id) { it.copy(name = name?.trim()?.takeIf(String::isNotEmpty)) }

    fun setPackIcon(id: String, pack: String, drawable: String) = change(id) { it.withPackIcon(pack, drawable) }

    fun clearIcon(id: String) = change(id, OwnStyle::withoutIcon)

    fun reset(id: String) = change(id) { OwnStyle() }

    /** Keeps a small square copy of the picture, so the original may move or go. False when it could not be read. */
    suspend fun setPicture(id: String, source: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            // Software memory, since the picture is drawn onto our own canvas later.
            val decoded = ImageDecoder.decodeBitmap(ImageDecoder.createSource(graph.app.contentResolver, source)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val cut = pictureCut(info.size.width, info.size.height, SIZE)
                decoder.setTargetSize(cut.width, cut.height)
                decoder.crop = Rect(cut.left, cut.top, cut.left + cut.side, cut.top + cut.side)
            }
            val scaled = Bitmap.createScaledBitmap(decoded, SIZE, SIZE, true)
            // A new name each time, so icons cached under the old one are not shown again.
            val name = "${UUID.randomUUID()}.png"
            folder.mkdirs()
            pictureFile(name).outputStream().use { check(scaled.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            change(id) { it.withPicture(name) }
            true
        } catch (e: Exception) {
            // Unreadable or unsupported files and a provider that withdrew access surface as several exception types.
            Log.w("AppStyles", "Could not keep the picture", e)
            false
        } catch (e: OutOfMemoryError) {
            // A very long, thin picture can still be too big to open.
            Log.w("AppStyles", "The picture is too big", e)
            false
        }
    }

    private fun change(id: String, edit: (OwnStyle) -> OwnStyle) {
        var orphan: String? = null
        store.update { current ->
            val (next, unused) = current.change(id, edit)
            orphan = unused
            next
        }
        orphan?.let { pictureFile(it).delete() }
    }

    private companion object {
        const val SIZE = 256
    }
}
