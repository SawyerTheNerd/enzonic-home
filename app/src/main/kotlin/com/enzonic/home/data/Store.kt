package com.enzonic.home.data

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

val HomeJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    encodeDefaults = true
}

/**
 * One JSON document on disk with its current value in memory.
 *
 * [update] changes the value at once, so a dropped icon never jumps back while the file is written.
 * A file that can't be read is kept beside the new one as `<name>.json.bad` rather than thrown away.
 */
class Store<T>(
    private val file: File,
    private val serializer: KSerializer<T>,
    private val default: T,
    scope: CoroutineScope,
) {
    private var saved: T = read() ?: default
    private val current = MutableStateFlow(saved)
    val state: StateFlow<T> = current.asStateFlow()
    val value: T get() = current.value

    init {
        // StateFlow is conflated: a slow write only ever skips to the newest value.
        scope.launch(Dispatchers.IO) {
            current.collect { flush() }
        }
    }

    fun update(change: (T) -> T) = current.update(change)

    /** Puts the current value on disk now, if it isn't there yet. False when that did not work. */
    @Synchronized
    fun flush(): Boolean {
        val now = current.value
        // After a failed write the file still holds [saved], so the next change tries again.
        if (now != saved && !write(now)) return false
        saved = now
        return true
    }

    /** Takes over a restored document, or the starting value for null. False when [text] can't be read. */
    fun replace(text: String?): Boolean = try {
        current.value = text?.let { HomeJson.decodeFromString(serializer, it) } ?: default
        true
    } catch (e: IllegalArgumentException) {
        Log.w("Store", "Could not take over ${file.name}", e)
        false
    }

    private fun read(): T? = try {
        if (file.exists()) HomeJson.decodeFromString(serializer, file.readText()) else null
    } catch (e: Exception) {
        // Anything thrown here would stop Home from starting, every time.
        Log.w("Store", "${file.name} is unreadable, starting fresh", e)
        file.renameTo(File(file.path + ".bad"))
        null
    }

    private fun write(value: T): Boolean {
        val temp = File(file.path + ".tmp")
        return try {
            file.parentFile?.mkdirs()
            temp.outputStream().use {
                it.write(HomeJson.encodeToString(serializer, value).toByteArray())
                it.fd.sync()
            }
            if (!temp.renameTo(file)) throw IOException("Could not replace ${file.name}")
            true
        } catch (e: Exception) {
            // Not only IOException: a value that can't be written must not take Home down.
            Log.e("Store", "Could not save ${file.name}", e)
            temp.delete()
            false
        }
    }
}
