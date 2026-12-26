package com.enzonic.home.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.UUID

/** One launchable activity in one Android user profile. [user] is the profile's serial number, 0 for the owner. */
@Serializable
data class AppKey(val pkg: String, val cls: String, val user: Long = 0) {
    override fun toString() = "$pkg/$cls#$user"
}

/** Panels Home draws itself, as opposed to Android widgets supplied by other apps. Sizes are in whole cells. */
@Serializable
enum class PanelKind(val title: String, val w: Int, val h: Int) {
    CLOCK("Clock", 4, 1),
    WEATHER("Weather", 2, 2),
    AGENDA("Agenda", 2, 2),
    TASKS("Tasks", 2, 2),
    NOTES("Notes", 2, 2),
    MEDIA("Now playing", 4, 1),
    SCREEN_TIME("Screen time", 2, 1),
    BATTERY("Battery", 2, 1),
    SEARCH("Search bar", 4, 1),
}

@Serializable
sealed interface Item {
    val id: String
}

/** Items small enough for the dock or a folder. */
@Serializable
sealed interface IconItem : Item

/** Items that fill a rectangle: they can be stacked, and shown in a folder above its apps. */
@Serializable
sealed interface WideItem : Item

/** [swipe] is what swiping on the icon does; null leaves the swipe to the home screen. */
@Serializable
@SerialName("app")
data class AppItem(
    override val id: String = newId(),
    val app: AppKey,
    val label: String? = null,
    val swipe: Action? = null,
) : IconItem

@Serializable
@SerialName("shortcut")
data class ShortcutItem(
    override val id: String = newId(),
    val pkg: String,
    val shortcutId: String,
    val user: Long = 0,
    val label: String,
) : IconItem

/** One of Home's own actions as an icon. */
@Serializable
@SerialName("action")
data class ActionItem(override val id: String = newId(), val action: Action, val label: String? = null) : IconItem

/**
 * A shortcut an app made the old way, which is an intent. [uri] stays on this phone, since it can hold anything the app
 * put in it; on another phone it is null and the icon asks to be set up again.
 */
@Serializable
@SerialName("link")
data class LinkItem(
    override val id: String = newId(),
    val pkg: String,
    val user: Long = 0,
    val label: String,
    val uri: String? = null,
) : IconItem

/**
 * With [cover], the folder looks like its first app and opens it when tapped; a swipe opens the folder. That is also how an
 * app gets a pop-up. [wide] is shown above the apps.
 */
@Serializable
@SerialName("folder")
data class FolderItem(
    override val id: String = newId(),
    val name: String = "Folder",
    val items: List<IconItem>,
    val wide: List<WideItem> = emptyList(),
    val cover: Boolean = false,
    val swipe: Action? = null,
) : Item

/**
 * [widgetId] belongs to this device and is null when the widget still has to be bound here (after a restore).
 * [user] is the profile the widget comes from, as in [AppKey].
 */
@Serializable
@SerialName("widget")
data class WidgetItem(
    override val id: String = newId(),
    val provider: String,
    val label: String,
    val user: Long = 0,
    val widgetId: Int? = null,
) : WideItem

@Serializable
@SerialName("panel")
data class PanelItem(override val id: String = newId(), val kind: PanelKind) : WideItem

/** Widgets in one place, swiped through one at a time. */
@Serializable
@SerialName("stack")
data class StackItem(override val id: String = newId(), val items: List<WideItem>) : Item

/** What is inside [this]. The only place, with [mapChildren], that knows which items hold others. */
val Item.children: List<Item>
    get() = when (this) {
        is FolderItem -> items + wide
        is StackItem -> items
        else -> emptyList()
    }

/** Changes what is inside [this]; null takes an item out. A change to something that can't be in here is ignored. */
fun Item.mapChildren(change: (Item) -> Item?): Item = when (this) {
    is FolderItem -> copy(
        items = items.mapNotNull { c -> change(c)?.let { it as? IconItem ?: c } },
        wide = wide.mapNotNull { c -> change(c)?.let { it as? WideItem ?: c } },
    )
    is StackItem -> copy(items = items.mapNotNull { c -> change(c)?.let { it as? WideItem ?: c } })
    else -> this
}

/** Icons and folders: they fit the dock, and dropping an icon on one makes or fills a folder. */
val Item.isIcon: Boolean get() = this is IconItem || this is FolderItem

/** [w] and [h] are in the grid's own steps, which are half cells when [Layout.unit] is 2. */
@Serializable
data class Placed(val item: Item, val x: Int, val y: Int, val w: Int = 1, val h: Int = 1) {
    fun overlaps(o: Placed) = x < o.x + o.w && o.x < x + w && y < o.y + o.h && o.y < y + h
}

@Serializable
data class Page(val id: String = newId(), val items: List<Placed> = emptyList())

@Serializable
data class Layout(
    val columns: Int = 4,
    val rows: Int = 6,
    val pages: List<Page> = listOf(Page()),
    val dock: List<Item> = emptyList(),
    /** Steps per cell: 1, or 2 when things may be placed on half cells. An icon always covers a whole cell. */
    val unit: Int = 1,
    /** Widgets may lie on top of each other. */
    val overlap: Boolean = false,
    /** The page the Home button goes to; the first one when null or gone. */
    val main: String? = null,
    val dockColumns: Int = 5,
    val dockPages: Int = 1,
    /** A widget, panel or stack as wide as the dock, above its icons. It stays while the dock's pages turn. */
    val dockWidget: Item? = null,
    /** How tall [dockWidget] is, in rows of its own that don't depend on the grid. */
    val dockWidgetRows: Int = 1,
) {
    val gridW get() = columns * unit
    val gridH get() = rows * unit
    val mainPage get() = pages.indexOfFirst { it.id == main }.coerceAtLeast(0)
    val dockCapacity get() = dockColumns * dockPages

    /** The grid steps [dockWidget] takes when it moves to a page: as wide as the dock, and as tall as it was. */
    fun dockWidgetSpan(): Pair<Int, Int> = gridW to (dockWidgetRows * unit).coerceAtMost(gridH)

    /** Every item, including those inside others. */
    fun allItems(): Sequence<Item> = sequence {
        for (item in pages.asSequence().flatMap { p -> p.items.asSequence().map { it.item } } + dock + listOfNotNull(dockWidget)) {
            yield(item)
            yieldAll(item.children)
        }
    }

    fun find(id: String): Item? = allItems().firstOrNull { it.id == id }

    /** Changes every item, insides first; null takes it out. */
    fun mapItems(change: (Item) -> Item?): Layout {
        val deep = { item: Item -> change(item.mapChildren(change)) }
        return copy(
            pages = pages.map { p -> p.copy(items = p.items.mapNotNull { pl -> deep(pl.item)?.let { pl.copy(item = it) } }) },
            dock = dock.mapNotNull(deep),
            dockWidget = dockWidget?.let(deep),
        )
    }

    companion object {
        val COLUMNS = 3..12
        val ROWS = 4..12
        val DOCK_COLUMNS = 3..9
        val DOCK_PAGES = 1..5
        val DOCK_WIDGET_ROWS = 1..3
    }
}

/** Changes what an item does when used or swiped. */
fun Item.mapActions(change: (Action) -> Action): Item = when (this) {
    is AppItem -> if (swipe == null) this else copy(swipe = change(swipe))
    is FolderItem -> if (swipe == null) this else copy(swipe = change(swipe))
    is ActionItem -> copy(action = change(action))
    else -> this
}

fun newId(): String = UUID.randomUUID().toString().take(13)
