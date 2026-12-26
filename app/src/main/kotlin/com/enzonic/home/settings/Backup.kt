package com.enzonic.home.settings

import android.appwidget.AppWidgetManager
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.net.Uri
import android.util.Log
import com.enzonic.home.Graph
import com.enzonic.home.account.keepWidgets
import com.enzonic.home.apps.HeadphonePrefs
import com.enzonic.home.data.HomeJson
import com.enzonic.home.feed.FeedConfig
import com.enzonic.home.feed.FeedLists
import com.enzonic.home.focus.BreakPrefs
import com.enzonic.home.focus.FocusConfig
import com.enzonic.home.model.Appearance
import com.enzonic.home.model.FontChoice
import com.enzonic.home.model.Layout
import com.enzonic.home.model.MyThemes
import com.enzonic.home.model.WidgetItem
import com.enzonic.home.notifications.DigestPrefs
import com.enzonic.home.notifications.NotificationPrefs
import com.enzonic.home.search.SearchSettingsData
import com.enzonic.home.ui.theme.importFont
import com.enzonic.home.ui.theme.looksLikeFont
import com.enzonic.home.ui.theme.ownFont
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonElement
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.LocalDate
import java.util.Base64

/** The stores of other parts of Home that travel as they are, by the name of their file. */
private val RawStores = mapOf(
    Part.APPS to listOf("app-styles"),
    Part.GROUPS to listOf("app-groups"),
    Part.REMINDERS to listOf("notifications", "digest", "breaks", "headphones", "search"),
)

/** The font file as it was, in base64. [data] is null when there was none. */
@Serializable
internal data class FontCopy(val data: String? = null)

/** What a restore replaced, as it was, so it can be put back. It never leaves this phone. */
@Serializable
internal data class UndoCopy(
    val layout: Layout? = null,
    val appearance: Appearance? = null,
    val feed: FeedConfig? = null,
    val focus: FocusConfig? = null,
    val themes: MyThemes? = null,
    val lists: FeedLists? = null,
    /** Null when the font file was left alone. */
    val font: FontCopy? = null,
    /** Store name to what its file held; null when there was no file. */
    val stores: Map<String, String?> = emptyMap(),
    /** Picture name to what it held, in base64; null when there was no such picture. */
    val pictures: Map<String, String?> = emptyMap(),
)

/** All of [first], then what only [now] has. Of two versions of one item [newest] picks. */
private fun <T> joined(first: List<T>, now: List<T>, id: (T) -> String, newest: (T, T) -> T = { old, _ -> old }): List<T> {
    val later = now.associateBy(id)
    val known = first.map(id).toSet()
    return first.map { old -> later[id(old)]?.let { newest(old, it) } ?: old } + now.filter { id(it) !in known }
}

/**
 * The copy to keep when a restore follows one that did not finish: what [first] holds is from before either, so it
 * wins, and this one only adds what [first] left alone. Themes, tasks and notes made in between are kept too.
 */
internal fun UndoCopy.yieldingTo(first: UndoCopy) = UndoCopy(
    layout = first.layout ?: layout,
    appearance = first.appearance ?: appearance,
    feed = first.feed ?: feed,
    focus = first.focus ?: focus,
    themes = first.themes?.let { old -> MyThemes(joined(old.themes, themes?.themes.orEmpty(), { it.id })) } ?: themes,
    lists = first.lists?.let { old ->
        FeedLists(
            joined(old.tasks, lists?.tasks.orEmpty(), { it.id }),
            joined(old.notes, lists?.notes.orEmpty(), { it.id }) { was, now -> if (now.edited > was.edited) now else was },
        )
    } ?: lists,
    font = first.font ?: font,
    stores = stores + first.stores,
    pictures = pictures + first.pictures,
)

/** Runs each step on its own, so that one that fails does not stop the others. */
internal class Steps {
    /** The parts whose step failed, which are all that is still to be put back. */
    var left = UndoCopy()
        private set

    /** [part] is what [work] puts back. */
    fun step(part: UndoCopy, work: () -> Unit) {
        runCatching(work).onFailure {
            left = left.yieldingTo(part)
            Log.w("Backup", "Could not put something back", it)
        }
    }
}

/** How a restore or an undo went. */
data class BackupOutcome(val message: String, val worked: Boolean, val restart: Boolean)

/** Writes [bytes] and waits until they are on disk, so that losing power can't leave a file moved but empty. */
private fun File.writeSafely(bytes: ByteArray) = outputStream().use {
    it.write(bytes)
    it.fd.sync()
}

/** Moves [from] over [to] in one step. */
internal fun replaceFile(from: File, to: File) {
    to.parentFile?.mkdirs()
    Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
}

/**
 * Writes what will replace each target into [folder], so that a full phone shows before anything is changed. Returns
 * each written file with its target, ready for [replaceFile].
 */
internal fun stageFiles(folder: File, files: Map<File, ByteArray>): List<Pair<File, File>> {
    folder.mkdirs()
    return files.map { (target, bytes) -> File.createTempFile("new", null, folder).also { it.writeSafely(bytes) } to target }
}

private fun InputStream.readAtMost(limit: Int): ByteArray? {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    while (true) {
        val read = read(buffer)
        if (read < 0) return out.toByteArray()
        if (out.size() + read > limit) return null
        out.write(buffer, 0, read)
    }
}

private fun isPicture(bytes: ByteArray): Boolean {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    return bounds.outWidth > 0 && bounds.outHeight > 0
}

private const val NOT_ALL_BACK = "Not everything could be put back. Free some space, then try again."

/** Writes the whole setup to a file and reads it back. Account sign-in is never part of it. */
class Backup(private val graph: Graph) {
    /**
     * Makes an open store take what was put in its file, null meaning the file is gone. False when that can't be done,
     * and then Home has to restart to show it.
     */
    var reload: (name: String, text: String?) -> Boolean = { _, _ -> false }

    private val pictures get() = File(graph.app.filesDir, "home/icons")

    // Outside files/home so that Android's own backup doesn't copy the privacy lists in it.
    private val undoFile get() = File(graph.app.noBackupFilesDir, "restore-undo.json")

    // There from the first change of a restore or an undo until all of it is done, so also after one that stopped half
    // way. It then holds the way back, and [undoFile] is not written over with a half-changed setup.
    private val unfinishedFile get() = File(graph.app.noBackupFilesDir, "restore-unfinished.json")

    // Also outside files/home: what is left here after Home is stopped can name apps.
    private val scratch get() = File(graph.app.noBackupFilesDir, "restore-temp")

    private fun storeFile(name: String) = File(graph.app.filesDir, "home/$name.json")

    fun canUndo() = copyFile() != null

    /** Whether a restore or an undo stopped with only part of the setup changed. */
    fun unfinished() = unfinishedFile.isFile

    private fun copyFile() = listOf(unfinishedFile, undoFile).firstOrNull { it.isFile }

    /** Whether undoing would put back the focus and privacy settings, which needs the owner's say. */
    suspend fun undoTouchesPrivacy(): Boolean = io(false) { copyFile()?.let(::readCopy)?.focus != null }

    private val running = MutableStateFlow(false)
    private val ended = MutableStateFlow<BackupOutcome?>(null)

    /** Whether a restore or an undo is going on. It carries on when its page is closed. */
    val busy: StateFlow<Boolean> = running.asStateFlow()

    /** How the last restore or undo went, until a page has shown it. */
    val outcome: StateFlow<BackupOutcome?> = ended.asStateFlow()

    fun outcomeShown() {
        ended.value = null
    }

    /** One at a time: a second restore would take the half-restored setup for the way back. */
    private fun start(work: suspend () -> BackupOutcome) {
        if (!running.compareAndSet(false, true)) return
        graph.scope.launch {
            try {
                ended.value = work()
            } finally {
                running.value = false
            }
        }
    }

    /** Replaces the ticked [parts] with those of [contents]. [outcome] says how it went. */
    fun startRestore(contents: Contents, parts: Set<Part>) = start {
        val restart = restore(contents, parts)
        val message = when {
            restart != null -> "Restored"
            unfinished() -> "That could not be restored. Free some space, then tap Undo the last restore."
            else -> "That could not be restored. Nothing was changed."
        }
        BackupOutcome(message, restart != null, restart == true)
    }

    /** Puts back what the last restore replaced. [outcome] says how it went. */
    fun startUndo() = start {
        io(null) { undo() } ?: BackupOutcome(
            if (unfinished()) NOT_ALL_BACK else "That could not be undone.",
            worked = false,
            restart = false,
        )
    }

    /** Everything a restore changes in memory, put on disk. A full phone must not pass for a restore that worked. */
    private fun saveStores() {
        val stores = listOf(graph.layout, graph.appearance, graph.myThemes, graph.feed.config, graph.feed.lists, graph.focus.config)
        if (stores.map { it.flush() }.contains(false)) throw IOException("Could not save everything")
    }

    /** Runs on the graph's scope, so leaving the page doesn't stop it halfway. Anything that goes wrong gives [fallback]. */
    private suspend fun <T> io(fallback: T, work: () -> T): T = graph.scope.async(Dispatchers.IO) {
        try {
            work()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Files and document providers fail in their own ways.
            Log.w("Backup", "Failed", e)
            fallback
        } catch (e: OutOfMemoryError) {
            Log.w("Backup", "Too big for this phone", e)
            fallback
        }
    }.await()

    private fun storedJson(name: String): JsonElement? = storeFile(name).takeIf { it.isFile }
        ?.let { runCatching { HomeJson.parseToJsonElement(it.readText()) }.getOrNull() }

    private fun <T> stored(name: String, serializer: KSerializer<T>): T? =
        storedJson(name)?.let { runCatching { HomeJson.decodeFromJsonElement(serializer, it) }.getOrNull() }

    private fun reminders() = Reminders(
        stored("notifications", NotificationPrefs.serializer()),
        stored("digest", DigestPrefs.serializer()),
        stored("breaks", BreakPrefs.serializer()),
        stored("headphones", HeadphonePrefs.serializer()),
        stored("search", SearchSettingsData.serializer()),
    )

    /** The stores that [contents] fills for [part], as text. */
    private fun incoming(contents: Contents, part: Part): Map<String, String> {
        fun <T> json(serializer: KSerializer<T>, value: T?) = value?.let { HomeJson.encodeToString(serializer, it) }
        val texts = when (part) {
            Part.APPS -> listOf(contents.appStyles?.toString())
            Part.GROUPS -> listOf(contents.groups?.toString())
            Part.REMINDERS -> contents.reminders.let {
                listOf(
                    json(NotificationPrefs.serializer(), it?.notifications),
                    json(DigestPrefs.serializer(), it?.digest),
                    json(BreakPrefs.serializer(), it?.breaks),
                    json(HeadphonePrefs.serializer(), it?.headphones),
                    json(SearchSettingsData.serializer(), it?.search),
                )
            }
            else -> return emptyMap()
        }
        return RawStores.getValue(part).zip(texts).mapNotNull { (name, text) -> text?.let { name to it } }.toMap()
    }

    /** The owner's own font file, or null when there is none worth carrying. */
    private fun fontBytes(): ByteArray? = ownFont(graph.app)
        .takeIf { it.isFile && it.length() <= MAX_BACKUP_FONT_BYTES }?.readBytes()?.takeIf(::looksLikeFont)

    /** [use] gets [bytes] as a file, which is how Android takes a font. */
    private fun <T> asFile(bytes: ByteArray, use: (File) -> T): T {
        val file = File.createTempFile("font", null, graph.app.cacheDir)
        return try {
            file.writeBytes(bytes)
            use(file)
        } finally {
            file.delete()
        }
    }

    private fun isFont(bytes: ByteArray) = asFile(bytes) { runCatching { Typeface.Builder(it).build() }.getOrNull() != null }

    /** Goes through the same door as picking a file, which also has text on screen drawn again. */
    private fun installFont(bytes: ByteArray) = asFile(bytes) {
        if (!importFont(graph.app, Uri.fromFile(it))) throw IOException("Could not use the font")
    }

    /** Writes the file at [uri] and says how it went. */
    suspend fun export(uri: Uri): String {
        val failed = "The file could not be saved."
        val tooBig = "Your pictures and notes make the file larger than 20 MB, so it was not saved."
        return io(failed) {
            val saved = pictures.listFiles().orEmpty().filter { it.isFile && isPlainName(it.name) }
            if (saved.sumOf { it.length() } > MAX_BACKUP_BYTES) return@io tooBig
            val contents = Contents(
                created = LocalDate.now().toString(),
                layout = graph.layout.value,
                appearance = graph.appearance.value,
                feed = graph.feed.config.value,
                focus = graph.focus.config.value,
                appStyles = storedJson("app-styles"),
                groups = storedJson("app-groups"),
                reminders = reminders(),
                pictures = saved.associate { it.name to it.readBytes() },
                themes = graph.myThemes.value.takeIf { it.themes.isNotEmpty() },
                font = fontBytes(),
                lists = graph.feed.lists.value.takeIf { it.tasks.isNotEmpty() || it.notes.isNotEmpty() },
            )
            var bytes = encodeBackup(contents).toByteArray()
            // A large font is left behind rather than losing the rest.
            val withoutFont = bytes.size > MAX_BACKUP_BYTES && contents.font != null
            if (withoutFont) bytes = encodeBackup(contents.copy(font = null)).toByteArray()
            if (bytes.size > MAX_BACKUP_BYTES) return@io tooBig
            // "wt" empties a file that is being written over.
            val output = graph.app.contentResolver.openOutputStream(uri, "wt") ?: return@io failed
            output.use { it.write(bytes) }
            if (withoutFont) "Saved without your font file, which would make the file larger than 20 MB." else "Saved"
        }
    }

    suspend fun read(uri: Uri): ReadResult = io<ReadResult>(ReadResult.Invalid) {
        val stream = graph.app.contentResolver.openInputStream(uri) ?: return@io ReadResult.Invalid
        val bytes = stream.use { it.readAtMost(MAX_BACKUP_BYTES) } ?: return@io ReadResult.TooBig
        readBackup(String(bytes), ::isFont, ::isPicture)
    }

    /**
     * Replaces the ticked [parts] after keeping a copy of them. Null when that did not work, and then everything is put
     * back as it was; true when Home has to restart.
     */
    private suspend fun restore(contents: Contents, parts: Set<Part>): Boolean? = io<Boolean?>(null) {
        val chosen = contents.parts.filter { it in parts }.toSet()
        val newPictures = if (Part.APPS in chosen) contents.pictures else emptyMap()
        val texts = chosen.fold(emptyMap<String, String>()) { all, part -> all + incoming(contents, part) }
        val now = UndoCopy(
            layout = graph.layout.value.takeIf { Part.LAYOUT in chosen || Part.PRIVACY in chosen },
            appearance = graph.appearance.value.takeIf { Part.LOOK in chosen || Part.PRIVACY in chosen },
            feed = graph.feed.config.value.takeIf { Part.FEED in chosen },
            focus = graph.focus.config.value.takeIf { Part.PRIVACY in chosen },
            themes = graph.myThemes.value.takeIf { Part.MINE in chosen && contents.themes != null },
            lists = graph.feed.lists.value.takeIf { Part.LISTS in chosen },
            font = if (Part.MINE in chosen && contents.font != null) {
                FontCopy(ownFont(graph.app).takeIf { it.isFile }?.let { Base64.getEncoder().encodeToString(it.readBytes()) })
            } else {
                null
            },
            stores = chosen.flatMap { RawStores[it].orEmpty() }
                .associateWith { name -> storeFile(name).takeIf { it.isFile }?.readText() },
            pictures = newPictures.keys.associateWith { name ->
                File(pictures, name).takeIf { it.isFile }?.let { Base64.getEncoder().encodeToString(it.readBytes()) }
            },
        )
        scratch.deleteRecursively()
        try {
            // What can fail for lack of room comes first, while nothing has been touched.
            val staged = stageFiles(
                scratch,
                newPictures.mapKeys { File(pictures, it.key) } +
                    texts.entries.associate { storeFile(it.key) to it.value.toByteArray() },
            )
            // Only a copy that makes no sense counts as none. One that can't be read right now must not be written over.
            val first = unfinishedFile.takeIf { it.isFile }?.let {
                try {
                    readCopy(it)
                } catch (e: SerializationException) {
                    null
                }
            }
            val copy = first?.let(now::yieldingTo) ?: now
            // Nothing is touched until the way back is on disk.
            write(unfinishedFile, HomeJson.encodeToString(UndoCopy.serializer(), copy).toByteArray())
            var done = false
            val restart = try {
                apply(contents, chosen, staged, texts).also { done = true }
            } finally {
                if (!done) keepOnly(rollBack(now), first)
            }
            // Should this fail, the copy is still found where it is.
            runCatching { replaceFile(unfinishedFile, undoFile) }.onFailure { Log.w("Backup", "Could not move the copy", it) }
            restart
        } finally {
            scratch.deleteRecursively()
        }
    }

    /** The files that can still fail go first, then what only has to be taken over. True when Home has to restart. */
    private fun apply(contents: Contents, chosen: Set<Part>, staged: List<Pair<File, File>>, texts: Map<String, String>): Boolean {
        // The font also has to be there before a look that uses it.
        if (Part.MINE in chosen) contents.font?.let(::installFont)
        staged.forEach { (file, target) -> replaceFile(file, target) }
        var restart = false
        texts.forEach { (name, text) -> restart = !reload(name, text) || restart }
        if (Part.MINE in chosen) contents.themes?.let { themes -> graph.myThemes.update { themes } }
        if (Part.LISTS in chosen) contents.lists?.let { lists -> graph.feed.lists.update { lists } }
        val focus = contents.focus.takeIf { Part.PRIVACY in chosen }
        if (focus != null) {
            graph.focus.config.update { now ->
                // What is running now carries on, so that a restore is not a way round a limit.
                focus.copy(
                    on = now.on?.takeIf { on -> focus.modes.any { it.id == on.mode } },
                    offUntil = now.offUntil,
                    passes = now.passes,
                )
            }
        }
        if (Part.FEED in chosen) contents.feed?.let { feed -> graph.feed.config.update { feed } }
        val layout = contents.layout.takeIf { Part.LAYOUT in chosen }
        val after = graph.focus.config.value
        val look = contents.appearance.takeIf { Part.LOOK in chosen }
        if (look != null || focus != null) graph.appearance.update { restorable(look ?: it, after) }
        if (layout != null) {
            graph.layout.update { local -> restorable(keepWidgets(layout, local), after) }
        } else if (focus != null) {
            graph.layout.update { restorable(it, after) }
        }
        saveStores()
        return restart
    }

    /**
     * Leaves in [unfinishedFile] only what is still to be put back: [left], and [first] from an earlier restore that did
     * not finish. What is already back must not replace newer changes later.
     */
    private fun keepOnly(left: UndoCopy, first: UndoCopy? = null) {
        val copy = first?.let(left::yieldingTo) ?: left
        if (copy == UndoCopy()) {
            unfinishedFile.delete()
        } else {
            // Should this fail, the fuller copy stays, which still holds all of it.
            runCatching { write(unfinishedFile, HomeJson.encodeToString(UndoCopy.serializer(), copy).toByteArray()) }
                .onFailure { Log.w("Backup", "Could not trim the copy", it) }
        }
    }

    /** The parts of [copy] that stores hold in memory. */
    private fun inMemory(copy: UndoCopy) = copy.copy(font = null, stores = emptyMap(), pictures = emptyMap())

    /** Puts the setup back exactly as [before] has it, after a restore that failed. Gives what did not go back. */
    private fun rollBack(before: UndoCopy): UndoCopy {
        // What was staged and not used makes room for putting things back.
        scratch.deleteRecursively()
        val steps = Steps()
        steps.putFilesBack(before)
        steps.step(inMemory(before)) {
            before.themes?.let { themes -> graph.myThemes.update { themes } }
            before.lists?.let { lists -> graph.feed.lists.update { lists } }
            before.focus?.let { focus -> graph.focus.config.update { focus } }
            before.feed?.let { feed -> graph.feed.config.update { feed } }
            before.appearance?.let { look -> graph.appearance.update { look } }
            before.layout?.let { layout -> graph.layout.update { layout } }
            saveStores()
        }
        steps.step(UndoCopy(font = before.font)) { removeAddedFont(before) }
        return steps.left
    }

    /** The pictures, font and raw stores of [copy]. True when Home has to restart to show them. */
    private fun Steps.putFilesBack(copy: UndoCopy): Boolean {
        var restart = false
        // What was not there goes first, which makes room for the rest.
        copy.pictures.entries.filter { isPlainName(it.key) }.sortedBy { it.value != null }.forEach { (name, data) ->
            step(UndoCopy(pictures = mapOf(name to data))) { putFile(File(pictures, name), data?.let { Base64.getDecoder().decode(it) }) }
        }
        step(UndoCopy(font = copy.font)) {
            val old = copy.font?.data?.let { Base64.getDecoder().decode(it) }
            if (old != null && !holds(ownFont(graph.app), old)) installFont(old)
        }
        copy.stores.filterKeys { name -> RawStores.values.any { name in it } }.forEach { (name, text) ->
            step(UndoCopy(stores = mapOf(name to text))) {
                putFile(storeFile(name), text?.toByteArray())
                if (!reload(name, text)) restart = true
            }
        }
        return restart
    }

    /** Takes away a font where there was none before. True when Home has to restart to let go of it. */
    private fun removeAddedFont(copy: UndoCopy): Boolean {
        val file = ownFont(graph.app)
        if (copy.font == null || copy.font.data != null || !file.exists()) return false
        if (!file.delete()) throw IOException("Could not remove the font")
        // Text already drawn in it only lets go when Home starts again.
        return graph.appearance.value.font == FontChoice.OWN
    }

    private fun readCopy(file: File): UndoCopy = HomeJson.decodeFromString(UndoCopy.serializer(), file.readText())

    /** Null when there is nothing to put back. */
    private fun undo(): BackupOutcome? {
        val source = copyFile() ?: return null
        val copy = readCopy(source)
        // Until all of it is back, the next restore must not replace this copy.
        if (source != unfinishedFile) replaceFile(source, unfinishedFile)
        val steps = Steps()
        var restart = steps.putFilesBack(copy)
        steps.step(inMemory(copy)) {
            copy.themes?.let { themes -> graph.myThemes.update { themes } }
            copy.lists?.let { lists -> graph.feed.lists.update { lists } }
            copy.focus?.let { focus -> graph.focus.config.update { focus } }
            copy.feed?.let { feed -> graph.feed.config.update { feed } }
            // Apps hidden since the restore stay hidden.
            val after = graph.focus.config.value
            copy.appearance?.let { look -> graph.appearance.update { restorable(look, after) } }
            copy.layout?.let { layout ->
                // A widget taken off since then may have had its id released. It then asks to be set up again.
                val manager = AppWidgetManager.getInstance(graph.app)
                val alive = layout.mapItems { item ->
                    val id = (item as? WidgetItem)?.widgetId
                    if (item is WidgetItem && id != null && manager.getAppWidgetInfo(id) == null) item.copy(widgetId = null) else item
                }
                graph.layout.update { restorable(alive, after) }
            }
            saveStores()
        }
        steps.step(UndoCopy(font = copy.font)) { if (removeAddedFont(copy)) restart = true }
        scratch.deleteRecursively()
        keepOnly(steps.left)
        scratch.delete() // Empty by now, but writing that copy made it again.
        val worked = steps.left == UndoCopy()
        return BackupOutcome(if (worked) "Put back as it was" else NOT_ALL_BACK, worked, restart)
    }

    private fun holds(file: File, bytes: ByteArray) = file.isFile && file.readBytes().contentEquals(bytes)

    /** Makes [file] hold [bytes], null meaning no file. One that already does is left alone, which needs no room. */
    private fun putFile(file: File, bytes: ByteArray?) {
        if (bytes == null) {
            if (file.exists() && !file.delete()) throw IOException("Could not remove ${file.name}")
        } else if (!holds(file, bytes)) {
            write(file, bytes)
        }
    }

    private fun write(file: File, bytes: ByteArray) {
        scratch.mkdirs()
        val temp = File(scratch, file.name)
        try {
            temp.writeSafely(bytes)
            replaceFile(temp, file)
        } finally {
            temp.delete()
        }
    }
}
