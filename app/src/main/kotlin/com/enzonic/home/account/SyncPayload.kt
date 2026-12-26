package com.enzonic.home.account

import com.enzonic.home.data.HomeJson
import com.enzonic.home.focus.covers
import com.enzonic.home.model.Action
import com.enzonic.home.model.ActionItem
import com.enzonic.home.model.AppItem
import com.enzonic.home.model.AppKey
import com.enzonic.home.model.Appearance
import com.enzonic.home.model.FolderItem
import com.enzonic.home.model.Item
import com.enzonic.home.model.Layout
import com.enzonic.home.model.LayoutOps
import com.enzonic.home.model.LinkItem
import com.enzonic.home.model.ShortcutItem
import com.enzonic.home.model.StackItem
import com.enzonic.home.model.WidgetItem
import com.enzonic.home.model.children
import com.enzonic.home.model.isIcon
import com.enzonic.home.model.mapActions
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/**
 * Raised when a layout can hold something new, so that an older Home asks for an update instead of dropping it:
 * 2 in Home 0.2.0, 3 in 0.3.0. The older ones are still read.
 */
const val PAYLOAD_FORMAT = 3
const val MAX_PAYLOAD_BYTES = 256 * 1024

private const val MAX_PAGES = 30
private const val MAX_ITEMS = 2000
private const val MAX_FOLDER = 200
private const val MAX_STACK = 20
private const val MAX_ON_PAGE = 300
private const val MAX_ID = 64
private const val MAX_TEXT = 300
private const val MAX_LABEL = 200
private const val MAX_SHORTCUT_ID = 1000

/** What layout sync carries, and nothing else. */
@Serializable
data class SyncDoc(val format: Int = PAYLOAD_FORMAT, val layout: Layout, val appearance: Appearance)

sealed interface Parsed {
    data class Ok(val doc: SyncDoc) : Parsed
    /** Written by a newer Home. Neither applied nor overwritten. */
    data object Newer : Parsed
    data object Invalid : Parsed
}

/** The layout as it may leave this phone: no widget ids or intents, nothing from hidden apps. */
fun syncDoc(layout: Layout, appearance: Appearance, hidden: Set<AppKey> = emptySet()): SyncDoc {
    // One shortcut with an id the server refuses would stop the whole layout from syncing.
    fun Action.forSync() = if (app?.let(hidden::covers) == true || shortcut?.canSync() == false || !isComplete) Action.NONE else copy(label = label?.clean())
    val hiddenPackages = hidden.map { it.pkg }.toSet()
    val shown = withoutHidden(layout, hidden).mapItems { item ->
        when {
            item is ShortcutItem && !item.shortcutId.canSync() -> null
            // Its widget stays on this phone's pages, but the copy must not name a hidden app.
            item is WidgetItem && item.provider.substringBefore('/') in hiddenPackages -> null
            else -> item.forSync().mapActions { it.forSync() }
        }
    }
    return SyncDoc(layout = LayoutOps.tidy(shown), appearance = appearance.mapActions { it.forSync() })
}

private fun Char.isControl() = this < ' ' || this == '\u007f'

private fun String.canSync() = length in 1..MAX_SHORTCUT_ID && none { it.isControl() }

/** Names come from other apps, so they may be long or hold line breaks. The server refuses both. */
private fun String.clean() = filterNot { it.isControl() }.take(MAX_LABEL).dropLastWhile { it.isHighSurrogate() }

private fun Item.forSync(): Item = when (this) {
    is AppItem -> copy(label = label?.clean())
    is ShortcutItem -> copy(label = label.clean())
    is ActionItem -> copy(label = label?.clean())
    is LinkItem -> copy(label = label.clean(), uri = null)
    is FolderItem -> copy(name = name.clean())
    is WidgetItem -> copy(label = label.clean(), widgetId = null)
    else -> this
}

/** A saved or earlier layout may still hold an app that has been hidden since. */
fun withoutHidden(layout: Layout, hidden: Set<AppKey>): Layout {
    if (hidden.isEmpty()) return layout
    val packages = hidden.map { it.pkg to it.user }.toSet()
    return LayoutOps.tidy(
        layout.mapItems { item ->
            val unwanted = when (item) {
                is AppItem -> hidden.covers(item.app)
                is ShortcutItem -> item.pkg to item.user in packages
                is LinkItem -> item.pkg to item.user in packages
                is ActionItem -> item.action.app?.let(hidden::covers) == true
                else -> false
            }
            if (unwanted) null else item.mapActions { if (it.app?.let(hidden::covers) == true) Action.NONE else it }
        },
    )
}

fun SyncDoc.encode(): String = HomeJson.encodeToString(SyncDoc.serializer(), this)

fun SyncDoc.hash(): String = encode().sha256Hex()

/** Also the server's checksum: it is taken over exactly the text that was saved. */
fun String.sha256Hex(): String = sha256(this).joinToString("") { "%02x".format(it) }

fun toPayload(layout: Layout, appearance: Appearance, hidden: Set<AppKey> = emptySet()): String =
    syncDoc(layout, appearance, hidden).encode()

fun fromPayload(text: String): Parsed = try {
    val root = HomeJson.parseToJsonElement(text) as? JsonObject
    val format = (root?.get("format") as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull
    when {
        root == null || format == null || format < 1 -> Parsed.Invalid
        // Checked before decoding: a newer format may hold things this one can't read.
        format > PAYLOAD_FORMAT -> Parsed.Newer
        (root["layout"] as? JsonObject)?.containsKey("pages") != true || root["appearance"] !is JsonObject -> Parsed.Invalid
        else -> HomeJson.decodeFromString(SyncDoc.serializer(), text)
            .takeIf { it.isSane() }?.let { Parsed.Ok(syncDoc(it.layout, it.appearance)) } ?: Parsed.Invalid
    }
} catch (e: Exception) {
    Parsed.Invalid
} catch (e: StackOverflowError) {
    Parsed.Invalid
}

/** Whether Home can draw this without surprises. Repeated ids would crash the screen. */
fun SyncDoc.isSane(): Boolean {
    val l = layout
    if (l.columns !in Layout.COLUMNS || l.rows !in Layout.ROWS || l.unit !in 1..2 || l.pages.size !in 1..MAX_PAGES) return false
    if (l.dockColumns !in Layout.DOCK_COLUMNS || l.dockPages !in Layout.DOCK_PAGES) return false
    if (!appearance.isSane()) return false
    val pageIds = l.pages.map { it.id }
    // "feed" and "spare" are the pager's own keys.
    if (pageIds.toSet().size != pageIds.size || pageIds.any { it.length !in 1..MAX_ID || it == "feed" || it == "spare" }) return false
    for (page in l.pages) {
        if (page.items.size > MAX_ON_PAGE) return false
        for ((i, p) in page.items.withIndex()) {
            if (p.w !in 1..l.gridW || p.h !in 1..l.gridH || p.x !in 0..l.gridW - p.w || p.y !in 0..l.gridH - p.h) return false
            if (!l.overlap && page.items.subList(0, i).any(p::overlaps)) return false
        }
    }
    if (l.dock.size > l.dockCapacity || l.dock.any { !it.isIcon }) return false
    if (l.dockWidgetRows !in Layout.DOCK_WIDGET_ROWS || l.dockWidget?.isIcon == true) return false
    val items = l.allItems().take(MAX_ITEMS + 1).toList()
    if (items.size > MAX_ITEMS || items.map { it.id }.toSet().size != items.size) return false
    return items.all { it.isSane() }
}

private fun Item.isSane(): Boolean {
    fun short(vararg text: String) = text.all { it.length <= MAX_TEXT }
    return id.length in 1..MAX_ID && when (this) {
        is AppItem -> short(app.pkg, app.cls, label.orEmpty())
        is ShortcutItem -> short(pkg, label) && shortcutId.length <= MAX_SHORTCUT_ID
        is LinkItem -> short(pkg, label)
        is ActionItem -> action.isComplete && short(label.orEmpty())
        is FolderItem -> short(name) && children.size in 1..MAX_FOLDER
        is StackItem -> items.size in 2..MAX_STACK
        is WidgetItem -> short(provider, label)
        else -> true
    }
}

/**
 * What stays keeps the widget id or intent this phone had for it; the rest shows "Tap to set up on this phone".
 * A widget that works here also keeps its profile: profile numbers differ between phones, and setting the widget up on
 * another phone writes that phone's number.
 */
fun keepWidgets(incoming: Layout, local: Layout): Layout {
    val mine = local.allItems().associateBy { it.id }
    return incoming.mapItems { item ->
        val old = mine[item.id]
        when (item) {
            is WidgetItem -> (old as? WidgetItem)?.takeIf { it.provider == item.provider && it.widgetId != null }
                ?.let { item.copy(user = it.user, widgetId = it.widgetId) } ?: item.copy(widgetId = null)
            is LinkItem -> item.copy(uri = (old as? LinkItem)?.takeIf { it.pkg == item.pkg }?.uri)
            else -> item
        }
    }
}
