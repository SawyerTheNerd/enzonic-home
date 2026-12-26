package com.enzonic.home.settings

import com.enzonic.home.account.SyncDoc
import com.enzonic.home.account.isSane
import com.enzonic.home.account.syncDoc
import com.enzonic.home.account.withoutHidden
import com.enzonic.home.apps.HeadphonePrefs
import com.enzonic.home.data.HomeJson
import com.enzonic.home.feed.FeedConfig
import com.enzonic.home.feed.FeedLists
import com.enzonic.home.feed.normaliseFeedUrl
import com.enzonic.home.focus.BreakPrefs
import com.enzonic.home.focus.FocusConfig
import com.enzonic.home.focus.covers
import com.enzonic.home.model.Action
import com.enzonic.home.model.Appearance
import com.enzonic.home.model.Layout
import com.enzonic.home.model.MyThemes
import com.enzonic.home.model.SavedTheme
import com.enzonic.home.notifications.DigestPrefs
import com.enzonic.home.notifications.NotificationPrefs
import com.enzonic.home.search.SearchSettingsData
import com.enzonic.home.ui.theme.MAX_FONT_BYTES
import com.enzonic.home.ui.theme.looksLikeFont
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import java.util.Base64

/** 2 since 0.3.0, and only for a layout with a widget above the dock, which older versions would drop without a word. */
const val BACKUP_FORMAT = 2
const val MAX_BACKUP_BYTES = 20 * 1024 * 1024
private const val APP_ID = "enzonic-home"
private const val MAX_APPS = 5000
private const val MAX_NAME = 300
private const val MINUTES = 24 * 60
private const val MAX_ID = 64
private const val MAX_ENTRIES = 10_000
// The editors set no limit of their own, so these only stop what no one typed.
private const val MAX_TASK = 100_000
private const val MAX_NOTE = 1_000_000
/** The days the date picker offers, 1900 to 2100. It throws on one outside them. */
private val DUE_DAYS = -25_567L..47_846L
/** The same limit as picking a font file has. */
const val MAX_BACKUP_FONT_BYTES = MAX_FONT_BYTES.toInt()

/** The parts of a backup that can be restored one by one. [key] is the name in the file. */
enum class Part(val key: String, val title: String, val detail: String) {
    LAYOUT("layout", "Home pages and dock", "Icons, folders and widgets"),
    LOOK("appearance", "Look and settings", "Style, gestures, all apps and the rest"),
    FEED("feed", "Daily feed", "Cards, weather place, calendars and news sources"),
    PRIVACY("focus", "Focus and privacy", "Replaces your hidden, locked and limited apps and your focus modes"),
    APPS("appStyles", "App names and icons", "Your own names, icons and pictures"),
    GROUPS("groups", "App tabs and folders", "How all apps is sorted into groups"),
    REMINDERS("reminders", "Notifications and search", "Batches, break reminders, headphone apps and what search covers"),
    MINE("mine", "My themes and font", "Looks you saved and your own font file"),
    LISTS("lists", "Tasks and notes", "Replaces what your feed's task and note cards hold"),
}

/** [Part.MINE] as the file holds it. [font] is in base64. */
@Serializable
private data class Mine(val themes: List<SavedTheme>? = null, val font: String? = null)

/** Settings of small parts of Home that each keep their own store. Null: never changed. */
@Serializable
data class Reminders(
    val notifications: NotificationPrefs? = null,
    val digest: DigestPrefs? = null,
    val breaks: BreakPrefs? = null,
    val headphones: HeadphonePrefs? = null,
    val search: SearchSettingsData? = null,
)

/** What a file holds. A part that is null was not in it, or is in [damaged]. */
data class Contents(
    val created: String = "",
    val layout: Layout? = null,
    val appearance: Appearance? = null,
    val feed: FeedConfig? = null,
    val focus: FocusConfig? = null,
    val appStyles: JsonElement? = null,
    val groups: JsonElement? = null,
    val reminders: Reminders? = null,
    /** Pictures for [appStyles], by file name. */
    val pictures: Map<String, ByteArray> = emptyMap(),
    val themes: MyThemes? = null,
    /** The owner's own font file. */
    val font: ByteArray? = null,
    /** The file held a font that can't be used, beside themes that can. */
    val badFont: Boolean = false,
    val lists: FeedLists? = null,
    val damaged: Set<Part> = emptySet(),
) {
    val parts: List<Part>
        get() = Part.entries.filter {
            when (it) {
                Part.LAYOUT -> layout != null
                Part.LOOK -> appearance != null
                Part.FEED -> feed != null
                Part.PRIVACY -> focus != null
                Part.APPS -> appStyles != null
                Part.GROUPS -> groups != null
                Part.REMINDERS -> reminders != null
                Part.MINE -> themes != null || font != null
                Part.LISTS -> lists != null
            }
        }
}

sealed interface ReadResult {
    data class Ok(val contents: Contents) : ReadResult

    /** Written by a newer Home, which may mean things by it that this one would get wrong. */
    data object Newer : ReadResult
    data object TooBig : ReadResult
    data object Invalid : ReadResult
}

/** A file name that stays inside the folder it is put in. */
fun isPlainName(name: String) =
    name.length in 1..200 && name != "." && name != ".." && name.none { it == '/' || it == '\\' || it < ' ' }

/** [styles] without the entries whose picture name could reach outside the pictures folder. */
private fun withPlainPictures(styles: JsonObject): JsonObject {
    val entries = styles["entries"] as? JsonObject ?: return styles
    val kept = entries.filterValues { entry ->
        val picture = (entry as? JsonObject)?.get("picture") as? JsonPrimitive
        picture?.contentOrNull?.let(::isPlainName) != false
    }
    return JsonObject(styles + ("entries" to JsonObject(kept)))
}

/** Focus settings without what only lasts for now: the mode that is on, and passes for today. */
private fun FocusConfig.lasting() = copy(on = null, offUntil = emptyMap(), passes = emptyList())

fun encodeBackup(contents: Contents): String {
    // Widget ids and shortcut intents mean nothing anywhere else, and an intent can hold anything.
    val doc = syncDoc(
        contents.layout ?: Layout(4, 5, emptyList()), contents.appearance ?: Appearance(), contents.focus?.hidden.orEmpty(),
    )
    val root = buildJsonObject {
        put("format", if (contents.layout?.dockWidget != null) BACKUP_FORMAT else 1)
        put("app", APP_ID)
        put("created", contents.created)
        fun <T> part(part: Part, serializer: KSerializer<T>, value: T) {
            put(part.key, HomeJson.encodeToJsonElement(serializer, value))
        }
        if (contents.layout != null) part(Part.LAYOUT, Layout.serializer(), doc.layout)
        if (contents.appearance != null) part(Part.LOOK, Appearance.serializer(), doc.appearance)
        contents.feed?.let { part(Part.FEED, FeedConfig.serializer(), it) }
        contents.focus?.let { part(Part.PRIVACY, FocusConfig.serializer(), it.lasting()) }
        contents.appStyles?.let { put(Part.APPS.key, it) }
        contents.groups?.let { put(Part.GROUPS.key, it) }
        contents.reminders?.let { part(Part.REMINDERS, Reminders.serializer(), it) }
        val themes = contents.themes?.themes?.takeIf { it.isNotEmpty() }?.map { it.copy(look = lookOnly(it.look)) }
        val font = contents.font?.let { Base64.getEncoder().encodeToString(it) }
        if (themes != null || font != null) part(Part.MINE, Mine.serializer(), Mine(themes, font))
        contents.lists?.let { part(Part.LISTS, FeedLists.serializer(), it) }
        put(
            "pictures",
            buildJsonObject {
                contents.pictures.forEach { (name, bytes) -> put(name, Base64.getEncoder().encodeToString(bytes)) }
            },
        )
    }
    return root.toString()
}

private fun FeedConfig.checked(): FeedConfig? {
    val placeFine = place?.let { it.lat in -90.0..90.0 && it.lon in -180.0..180.0 && it.name.length <= MAX_NAME } ?: true
    if (!placeFine || hiddenCalendars.size > 1000 || sources.size > 100) return null
    val clean = sources.map { source ->
        val url = normaliseFeedUrl(source.url)
        if (url == null || source.title.length > MAX_NAME) return null
        source.copy(url = url)
    }
    // An http and an https address of one feed become the same one.
    return copy(sources = clean.distinctBy { it.url })
}

private fun FocusConfig.checked(): FocusConfig? {
    val apps = hidden.size + locked.size + limits.size + modes.sumOf { it.allowed.size }
    if (apps > MAX_APPS || modes.size > 100) return null
    if (modes.map { it.id }.toSet().size != modes.size) return null
    val modesFine = modes.all { mode ->
        val schedule = mode.schedule
        val timesFine = schedule == null ||
            schedule.days.all { it in 1..7 } && schedule.start in 0 until MINUTES && schedule.end in 0 until MINUTES
        mode.id.length in 1..64 && mode.name.length <= MAX_NAME && timesFine
    }
    val limitsFine = limits.all { it.minutes in 0..MINUTES }
    return if (modesFine && limitsFine) lasting() else null
}

private fun Reminders.checked(): Reminders? {
    val apps = notifications?.ignored.orEmpty().size + digest?.apps.orEmpty().size + headphones?.apps.orEmpty().size
    val digestFine = digest == null || digest.everyHours in 0..24 && digest.times.all { it in 0 until MINUTES }
    val breaksFine = breaks == null || breaks.minutes in 1..MINUTES
    return takeIf { apps <= MAX_APPS && digestFine && breaksFine }
}

private fun List<SavedTheme>.checked(): List<SavedTheme>? {
    val fine = size <= MAX_MY_THEMES && map { it.id }.toSet().size == size && all {
        it.id.length in 1..MAX_ID && it.name.length <= MAX_THEME_NAME && it.name.isNotBlank() &&
            it.look.isSane() && (it.look.iconPack?.length ?: 0) <= MAX_NAME
    }
    return if (fine) map { it.copy(look = lookOnly(it.look)) } else null
}

/** The font's bytes, or null when they are too many or not a TrueType or OpenType file. */
private fun fontIn(text: String, isFont: (ByteArray) -> Boolean): ByteArray? {
    // Checked before decoding, so an outsized one is never held twice.
    if (text.length > (MAX_BACKUP_FONT_BYTES + 2) / 3 * 4) return null
    val bytes = runCatching { Base64.getDecoder().decode(text) }.getOrNull() ?: return null
    return bytes.takeIf { it.size <= MAX_BACKUP_FONT_BYTES && looksLikeFont(it) && isFont(it) }
}

private fun FeedLists.checked(): FeedLists? {
    // A repeated id would take down the list that draws them.
    val tasksFine = tasks.size <= MAX_ENTRIES && tasks.map { it.id }.toSet().size == tasks.size &&
        tasks.all { task ->
            task.id.length in 1..MAX_ID && task.text.length <= MAX_TASK && task.due.let { it == null || it in DUE_DAYS }
        }
    val notesFine = notes.size <= MAX_ENTRIES && notes.map { it.id }.toSet().size == notes.size &&
        notes.all { it.id.length in 1..MAX_ID && it.text.length <= MAX_NOTE }
    return takeIf { tasksFine && notesFine }
}

/**
 * Reads a backup file and checks every part with the rules layout sync uses, so nothing that could upset the screen gets
 * through. A bad part is left out and named, so the rest can still be restored. [isPicture] says whether bytes are an image,
 * and [isFont] whether this phone can draw with bytes that start as a font does.
 */
fun readBackup(text: String, isFont: (ByteArray) -> Boolean = { true }, isPicture: (ByteArray) -> Boolean): ReadResult = try {
    val root = HomeJson.parseToJsonElement(text) as? JsonObject
    val format = (root?.get("format") as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull
    when {
        root == null || format == null || format < 1 || (root["app"] as? JsonPrimitive)?.contentOrNull != APP_ID -> ReadResult.Invalid
        format > BACKUP_FORMAT -> ReadResult.Newer
        else -> ReadResult.Ok(contentsOf(root, isFont, isPicture))
    }
} catch (e: Exception) {
    ReadResult.Invalid
} catch (e: StackOverflowError) {
    ReadResult.Invalid
}

private fun contentsOf(root: JsonObject, isFont: (ByteArray) -> Boolean, isPicture: (ByteArray) -> Boolean): Contents {
    val damaged = mutableSetOf<Part>()
    fun <T> part(part: Part, read: (JsonElement) -> T?): T? {
        val element = root[part.key] ?: return null
        val value = try {
            read(element)
        } catch (e: Exception) {
            null
        } catch (e: StackOverflowError) {
            null
        }
        if (value == null) damaged += part
        return value
    }

    fun <T> decode(serializer: KSerializer<T>, element: JsonElement) = HomeJson.decodeFromJsonElement(serializer, element)

    val layout = part(Part.LAYOUT) { element ->
        decode(Layout.serializer(), element)
            // An object with none of the fields would otherwise pass as an empty home screen.
            .takeIf { (element as? JsonObject)?.containsKey("pages") == true && SyncDoc(layout = it, appearance = Appearance()).isSane() }
            // Cleaned as sync cleans it: no widget ids, shortcut intents or half-made actions from a file.
            ?.let { syncDoc(it, Appearance()).layout }
    }
    val appearance = part(Part.LOOK) { element ->
        decode(Appearance.serializer(), element).takeIf { it.isSane() }?.let { syncDoc(Layout(4, 5, emptyList()), it).appearance }
    }
    val feed = part(Part.FEED) { decode(FeedConfig.serializer(), it).checked() }
    val focus = part(Part.PRIVACY) { decode(FocusConfig.serializer(), it).checked() }
    val appStyles = part(Part.APPS) { (it as? JsonObject)?.let(::withPlainPictures) }
    val groups = part(Part.GROUPS) { it as? JsonObject }
    val reminders = part(Part.REMINDERS) { decode(Reminders.serializer(), it).checked() }
    var badFont = false
    var themes: MyThemes? = null
    var font: ByteArray? = null
    part(Part.MINE) { element ->
        val mine = decode(Mine.serializer(), element)
        // An empty list says nothing, and taking it over would remove the themes on this phone.
        val saved = mine.themes?.takeIf { it.isNotEmpty() }
        val kept = saved?.checked()
        if (saved != null && kept == null) return@part null
        font = mine.font?.let { fontIn(it, isFont) }
        themes = kept?.let(::MyThemes)
        badFont = mine.font != null && font == null && themes != null
        Unit.takeIf { themes != null || font != null }
    }
    val lists = part(Part.LISTS) { element ->
        // Without both fields an empty object would pass, and restoring it would remove every task and note.
        val keys = (element as? JsonObject)?.keys.orEmpty()
        if ("tasks" in keys && "notes" in keys) decode(FeedLists.serializer(), element).checked() else null
    }
    val pictures = buildMap {
        (root["pictures"] as? JsonObject)?.forEach { (name, value) ->
            if (!isPlainName(name)) return@forEach
            val bytes = runCatching { Base64.getDecoder().decode((value as JsonPrimitive).content) }.getOrNull()
            if (bytes != null && isPicture(bytes)) put(name, bytes)
        }
    }
    val created = (root["created"] as? JsonPrimitive)?.contentOrNull.orEmpty().take(40)
    return Contents(
        created, layout, appearance, feed, focus, appStyles, groups, reminders, pictures,
        themes = themes, font = font, badFont = badFont, lists = lists, damaged = damaged,
    )
}

/** [layout] as it goes back onto this phone: nothing from apps that are hidden by the settings in force afterwards. */
fun restorable(layout: Layout, focusAfter: FocusConfig) = withoutHidden(layout, focusAfter.hidden)

/** The same for gestures and swipes, which may not open a hidden app either. */
fun restorable(appearance: Appearance, focusAfter: FocusConfig) =
    appearance.mapActions { if (it.app?.let(focusAfter.hidden::covers) == true) Action.NONE else it }
