package com.enzonic.home.ui.theme

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import java.io.File

const val MAX_FONT_BYTES = 10L * 1024 * 1024

/** Goes up when another font file is picked, so text already on screen is drawn again in it. */
var ownFontVersion by mutableIntStateOf(0)
    private set

/** Where a font file the user picked is kept. Backup files copy it. Android's own backup and sync do not. */
fun ownFont(context: Context) = File(context.filesDir, "home/fonts/own")

/** Whether these first bytes are those of a TrueType or OpenType file. */
fun looksLikeFont(head: ByteArray): Boolean {
    if (head.size < 4) return false
    val tag = String(head, 0, 4, Charsets.ISO_8859_1)
    return tag == "OTTO" || tag == "true" || tag == "ttcf" || tag == "\u0000\u0001\u0000\u0000"
}

/** Copies the picked file in, if Android can load it as a font. The old one stays when it can't. Call off the main thread. */
fun importFont(context: Context, uri: Uri): Boolean {
    val target = ownFont(context)
    val temp = File(target.path + ".new")
    return try {
        target.parentFile?.mkdirs()
        val copied = context.contentResolver.openInputStream(uri)?.use { input ->
            temp.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (total <= MAX_FONT_BYTES) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                    total += read
                }
                total <= MAX_FONT_BYTES
            }
        } ?: false
        val good = copied && looksLikeFont(temp.inputStream().use { it.readNBytesUpTo(4) }) &&
            Typeface.Builder(temp).build() != null && temp.renameTo(target)
        if (good) ownFontVersion++
        good
    } catch (e: Exception) {
        // A picker can hand over anything, and its provider can fail in its own ways.
        Log.w("Font", "Could not use that file", e)
        false
    } finally {
        temp.delete()
    }
}

/** `InputStream.readNBytes` needs Android 13. */
private fun java.io.InputStream.readNBytesUpTo(count: Int): ByteArray {
    val bytes = ByteArray(count)
    var at = 0
    while (at < count) {
        val read = read(bytes, at, count - at)
        if (read < 0) break
        at += read
    }
    return bytes.copyOf(at)
}
