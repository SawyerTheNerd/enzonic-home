package com.enzonic.home.apps

import android.annotation.SuppressLint
import android.content.Intent
import android.content.res.Resources
import android.graphics.drawable.Drawable
import android.util.Log
import android.util.Xml
import com.enzonic.home.Graph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.text.Collator

data class IconPack(val pkg: String, val label: String)

/** What a pack's `appfilter.xml` says. Keys are `package/class`. */
data class PackFilter(
    val icons: Map<String, String> = emptyMap(),
    /** Calendar apps: the drawable for a day is this prefix and the day of the month. */
    val calendars: Map<String, String> = emptyMap(),
    /** Drawn under, cut from and drawn over the icons of apps the pack doesn't know. */
    val backs: List<String> = emptyList(),
    val masks: List<String> = emptyList(),
    val upons: List<String> = emptyList(),
    val scale: Float = 1f,
) {
    val dresses get() = backs.isNotEmpty() || masks.isNotEmpty() || upons.isNotEmpty()
}

/** One group of a pack's pictures, for browsing. [title] is empty when the pack doesn't group them. */
data class PackSection(val title: String, val drawables: List<String>)

/** `ComponentInfo{pkg/cls}` as `pkg/cls`, with a leading dot in the class filled in. Null for anything else. */
fun componentKey(raw: String?): String? {
    val inner = raw?.substringAfter("ComponentInfo{", "")?.substringBefore('}', "")?.trim().orEmpty()
    val pkg = inner.substringBefore('/', "").trim()
    val cls = inner.substringAfter('/', "").trim()
    if (pkg.isEmpty() || cls.isEmpty()) return null
    return if (cls.startsWith('.')) "$pkg/$pkg$cls" else "$pkg/$cls"
}

/** Packs are written by hand and often broken somewhere, so whatever was read before the mistake is kept. */
private inline fun XmlPullParser.forEachTag(onTag: XmlPullParser.() -> Unit) {
    try {
        var event = eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) onTag()
            event = next()
        }
    } catch (e: Exception) {
        // XmlPullParser and IO exceptions, and the runtime ones Android's parser adds.
        Log.w("IconPacks", "A pack file is broken part of the way through", e)
    }
}

fun parseAppFilter(parser: XmlPullParser): PackFilter {
    val icons = LinkedHashMap<String, String>()
    val calendars = LinkedHashMap<String, String>()
    val backs = mutableListOf<String>()
    val masks = mutableListOf<String>()
    val upons = mutableListOf<String>()
    var scale = 1f

    fun XmlPullParser.value(name: String) = getAttributeValue(null, name)?.trim()?.takeIf { it.isNotEmpty() }
    fun XmlPullParser.images(into: MutableList<String>) {
        for (i in 0 until attributeCount) if (getAttributeName(i).startsWith("img")) {
            getAttributeValue(i)?.trim()?.takeIf { it.isNotEmpty() }?.let(into::add)
        }
    }

    parser.forEachTag {
        when (name) {
            "item" -> {
                val key = componentKey(value("component"))
                val drawable = value("drawable")
                if (key != null && drawable != null) icons.putIfAbsent(key, drawable)
            }
            "calendar" -> {
                val key = componentKey(value("component"))
                val prefix = value("prefix")
                if (key != null && prefix != null) calendars.putIfAbsent(key, prefix)
            }
            "iconback" -> images(backs)
            "iconmask" -> images(masks)
            "iconupon" -> images(upons)
            "scale" -> value("factor")?.toFloatOrNull()?.takeIf { it > 0f && it <= 2f }?.let { scale = it }
        }
    }
    return PackFilter(icons, calendars, backs, masks, upons, scale)
}

/** Reads `drawable.xml`: `category` titles followed by their `item`s. */
fun parseDrawableList(parser: XmlPullParser): List<PackSection> {
    val sections = mutableListOf<Pair<String, LinkedHashSet<String>>>()
    parser.forEachTag {
        when (name) {
            "category" -> sections += getAttributeValue(null, "title").orEmpty().trim() to LinkedHashSet()
            "item" -> getAttributeValue(null, "drawable")?.trim()?.takeIf { it.isNotEmpty() }?.let {
                if (sections.isEmpty()) sections += "" to LinkedHashSet()
                sections.last().second += it
            }
        }
    }
    return sections.filter { it.second.isNotEmpty() }.map { PackSection(it.first, it.second.toList()) }
}

/** A pack whose files have been read. */
class LoadedPack(
    val pkg: String,
    private val resources: Resources,
    val filter: PackFilter,
    private val listed: () -> List<PackSection>,
) {
    /** Every picture the pack offers. Packs without a list show what their filter uses. */
    val sections: List<PackSection> by lazy {
        listed().ifEmpty {
            val used = (filter.icons.values.toSet()).toList()
            if (used.isEmpty()) emptyList() else listOf(PackSection("", used))
        }
    }

    // The names come out of another app's files, so they can only be looked up by name.
    @SuppressLint("DiscouragedApi")
    fun drawable(name: String, density: Int): Drawable? = runCatching {
        var id = resources.getIdentifier(name, "drawable", pkg)
        if (id == 0) id = resources.getIdentifier(name, "mipmap", pkg)
        if (id == 0) null else resources.getDrawableForDensity(id, density, null)
    }.getOrNull()
}

/** Icon packs installed on this phone and the pictures they hold. */
class IconPacks(private val graph: Graph) {
    /** A null value is a pack that could not be opened, so that it isn't tried for every icon. */
    private val opened = HashMap<String, LoadedPack?>()

    suspend fun installed(): List<IconPack> = withContext(Dispatchers.IO) {
        val manager = graph.app.packageManager
        val collator = Collator.getInstance()
        ACTIONS.flatMap { runCatching { manager.queryIntentActivities(Intent(it), 0) }.getOrDefault(emptyList()) }
            .mapNotNull { it.activityInfo?.applicationInfo }
            .distinctBy { it.packageName }
            .map { IconPack(it.packageName, manager.getApplicationLabel(it).toString()) }
            .sortedWith { a, b -> collator.compare(a.label, b.label) }
    }

    /** Reads the pack the first time it is asked for. Reads files, so never call this on the main thread. */
    @Synchronized
    fun open(pkg: String): LoadedPack? {
        if (opened.containsKey(pkg)) return opened[pkg]
        val pack = runCatching {
            val resources = graph.app.packageManager.getResourcesForApplication(pkg)
            val filter = read(resources, pkg, "appfilter", ::parseAppFilter) ?: PackFilter()
            LoadedPack(pkg, resources, filter) { read(resources, pkg, "drawable", ::parseDrawableList).orEmpty() }
        }.onFailure { Log.w("IconPacks", "Could not open the icon pack $pkg", it) }.getOrNull()
        opened[pkg] = pack
        return pack
    }

    /** Drops what was read of [pkg], or of every pack. Returns whether anything had been read. */
    @Synchronized
    fun forget(pkg: String? = null): Boolean {
        if (pkg == null) return opened.isNotEmpty().also { opened.clear() }
        return opened.containsKey(pkg).also { opened.remove(pkg) }
    }

    /** From `res/xml`, or else from `assets`. */
    @SuppressLint("DiscouragedApi")
    private fun <T> read(resources: Resources, pkg: String, name: String, parse: (XmlPullParser) -> T): T? = runCatching {
        val id = resources.getIdentifier(name, "xml", pkg)
        if (id != 0) {
            resources.getXml(id).use { parse(it) }
        } else {
            resources.assets.open("$name.xml").use { stream -> parse(Xml.newPullParser().apply { setInput(stream, null) }) }
        }
    }.getOrNull()

    private companion object {
        val ACTIONS = listOf("org.adw.launcher.THEMES", "com.gau.go.launcherex.theme", "com.novalauncher.THEME")
    }
}

/** The pictures whose names hold every word of [query], as one untitled group. A blank query keeps the pack's groups. */
fun searchDrawables(sections: List<PackSection>, query: String): List<PackSection> {
    val words = query.lowercase().split(' ', '_').filter(String::isNotBlank)
    if (words.isEmpty()) return sections
    val found = sections.asSequence().flatMap { it.drawables }.distinct()
        .filter { name -> words.all { name.lowercase().contains(it) } }
        .toList()
    return if (found.isEmpty()) emptyList() else listOf(PackSection("", found))
}
