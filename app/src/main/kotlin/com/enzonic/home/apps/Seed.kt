package com.enzonic.home.apps

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Telephony
import com.enzonic.home.Graph
import com.enzonic.home.focus.takeOut
import com.enzonic.home.model.AppItem
import com.enzonic.home.model.AppKey
import com.enzonic.home.model.FolderItem
import com.enzonic.home.model.Layout
import com.enzonic.home.model.LayoutOps
import com.enzonic.home.model.Page
import com.enzonic.home.model.PanelItem
import com.enzonic.home.model.PanelKind
import com.enzonic.home.model.Placed
import com.enzonic.home.model.StyleId
import kotlinx.coroutines.flow.first

/** Fills the home screen once, on the very first start, with the phone's own calls, messages, web and camera apps. */
suspend fun seedIfNeeded(graph: Graph) {
    if (graph.device.value.seeded) return
    // An empty list means the phone is still starting up.
    val apps = graph.apps.apps.first { !it.isNullOrEmpty() }.orEmpty()
    if (graph.device.value.seeded) return // Choosing a look got there first.
    val seed = seedApps(apps)
    val layout = starterLayout(graph.appearance.value.style, seed, everydayApps(graph.app, seed), graph.app.packageName)
    graph.layout.update { if (it.isBare()) layout else it }
    graph.device.update { it.copy(seeded = true) }
}

/**
 * Called during the first start once a look has been chosen, since the list style and the others begin with different
 * home screens. A layout that someone has changed is left as it is.
 */
fun arrangeFor(graph: Graph, style: StyleId) {
    val apps = graph.apps.apps.value.orEmpty()
    // Not listed yet: [seedIfNeeded] is waiting and fills the screen for this style. Panels added now would stop it.
    if (apps.isEmpty()) return
    val seed = seedApps(apps)
    val everyday = everydayApps(graph.app, seed)
    val self = graph.app.packageName
    graph.layout.update { restarted(it, style, seed, everyday, self) }
    graph.device.update { it.copy(seeded = true) }
    val hasTasks = graph.layout.value.allItems().any { it is PanelItem && it.kind == PanelKind.TASKS }
    // The dashboard style is about panels, so it starts with a page of them.
    if (style == StyleId.DASHBOARD && !hasTasks) graph.layout.update { addDashboard(it).first }
}

class SeedApp(val key: AppKey, val isSystem: Boolean)

/** The packages this phone uses for everyday things. [main] is calls, messages, web and camera, in that order. */
class Everyday(val main: List<String>, val extra: List<String> = emptyList())

private fun seedApps(apps: List<AppInfo>) = apps.filter { !it.isWork }.map { SeedApp(it.key, it.isSystem) }

private fun Layout.isBare() = pages.all { it.items.isEmpty() } && hasNoDock()

private fun Layout.hasNoDock() = dock.isEmpty() && dockWidget == null

/** [main] are the packages for the dock, in order. [extra] go on the page ahead of whatever else is installed. */
fun firstLayout(apps: List<SeedApp>, main: List<String>, self: String, extra: List<String> = emptyList()): Layout {
    val dock = main.distinct().mapNotNull { pkg -> apps.firstOrNull { it.key.pkg == pkg } }.take(4)
    val left = apps.filter { a -> a.key.pkg != self && dock.none { it.key.pkg == a.key.pkg } }
    val named = extra.distinct().mapNotNull { pkg -> left.firstOrNull { it.key.pkg == pkg } }
    // Apps someone chose to install come before the ones that came with the phone.
    val others = left.filter { it !in named }.sortedBy { it.isSystem }
    val icons = (named + others).take(4).mapIndexed { i, a -> Placed(AppItem(app = a.key), i % 4, 5) }
    return Layout(pages = listOf(Page(items = panels() + icons)), dock = dock.map { AppItem(app = it.key) })
}

private fun panels() = listOf(
    Placed(PanelItem(kind = PanelKind.CLOCK), 0, 0, 4, 1),
    Placed(PanelItem(kind = PanelKind.WEATHER), 0, 1, 2, 2),
    Placed(PanelItem(kind = PanelKind.AGENDA), 2, 1, 2, 2),
)

/** What the list style starts with: phone, messages, camera, browser and the rest, whichever this phone has. */
fun listFavourites(apps: List<SeedApp>, everyday: Everyday, self: String): List<AppKey> {
    // The camera goes before the browser here, unlike in the dock.
    val main = everyday.main.toMutableList()
    if (main.size == 4) main.add(2, main.removeAt(3))
    val picks = (main + everyday.extra).distinct()
        .mapNotNull { pkg -> apps.firstOrNull { it.key.pkg == pkg && pkg != self }?.key }
        .take(8)
    return picks.ifEmpty { apps.filter { it.key.pkg != self }.sortedBy { it.isSystem }.take(4).map { it.key } }
}

/**
 * The list style's home: the favourites in this order on the pages and nothing in the dock, which would show them
 * twice. The panels stay for whoever changes to another style later.
 */
fun listLayout(favourites: List<AppKey>): Layout = favourites.distinct()
    .fold(Layout(pages = listOf(Page(items = panels())))) { layout, key -> LayoutOps.add(layout, AppItem(app = key)) }

/** The home screen a new install gets in [style]. */
fun starterLayout(style: StyleId, apps: List<SeedApp>, everyday: Everyday, self: String): Layout = when (style) {
    StyleId.LIST -> listLayout(listFavourites(apps, everyday, self))
    StyleId.DASHBOARD -> addDashboard(firstLayout(apps, everyday.main, self, everyday.extra)).first
    else -> firstLayout(apps, everyday.main, self, everyday.extra)
}

/** [layout] started over for [style] while it is still one Home made itself. */
fun restarted(layout: Layout, style: StyleId, apps: List<SeedApp>, everyday: Everyday, self: String): Layout {
    val starters = listOf(StyleId.ENZONIC, StyleId.DASHBOARD, StyleId.LIST)
        .map { starterLayout(it, apps, everyday, self).outline() }
    // Changed list favourites have no dock, so another style needs a home made for it.
    val untouched = layout.isBare() || layout.outline() in starters || (style != StyleId.LIST && layout.hasNoDock())
    return if (untouched) starterLayout(style, apps, everyday, self) else layout
}

/** A layout without its random ids, to compare two. */
private fun Layout.outline(): List<Any> {
    fun name(item: Any) = when (item) {
        is AppItem -> item.app.toString()
        is PanelItem -> item.kind.name
        else -> item.toString()
    }
    return pages.map { page -> page.items.map { listOf(name(it.item), it.x, it.y, it.w, it.h) } } +
        (dock + listOfNotNull(dockWidget)).map { name(it) }
}

/** The apps that are favourites, those in folders too. */
fun favouriteApps(layout: Layout): Set<AppKey> = LayoutOps.favourites(layout)
    .flatMap { if (it is FolderItem) it.items else listOf(it) }
    .filterIsInstance<AppItem>().map { it.app }.toSet()

/** Makes [key] the last favourite, or takes it out wherever it is, along with a page that leaves empty. */
fun withFavourite(layout: Layout, key: AppKey, on: Boolean): Layout = when {
    !on -> layout.takeOut { it is AppItem && it.app == key }
    key in favouriteApps(layout) -> layout
    else -> LayoutOps.add(layout, AppItem(app = key))
}

/** Adds a page filled with panels, for the dashboard style. Returns the layout and the new page's number. */
fun addDashboard(layout: Layout): Pair<Layout, Int> {
    val at = layout.pages.size
    val kinds = PanelKind.entries - setOf(PanelKind.SEARCH, PanelKind.MEDIA)
    val filled = kinds.fold(layout.copy(pages = layout.pages + Page())) { l, kind -> LayoutOps.add(l, kind, at) }
    return filled to at
}

private fun everydayApps(context: Context, apps: List<SeedApp>): Everyday {
    val launchable = apps.map { it.key.pkg }.toSet()
    // The default handler can be Android's chooser or a part of the system with no icon, so take the first with one.
    fun handler(intent: Intent): String? = runCatching {
        val pm = context.packageManager
        (listOfNotNull(pm.resolveActivity(intent, 0)) + pm.queryIntentActivities(intent, 0))
            .mapNotNull { it.activityInfo?.packageName }.firstOrNull { it in launchable }
    }.getOrNull()
    fun category(name: String) = handler(Intent(Intent.ACTION_MAIN).addCategory(name))
    return Everyday(
        main = listOfNotNull(
            handler(Intent(Intent.ACTION_DIAL)),
            runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull()?.takeIf { it in launchable }
                ?: handler(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:"))),
            handler(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE)),
            handler(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)),
        ),
        extra = listOfNotNull(
            category(Intent.CATEGORY_APP_CALENDAR),
            handler(Intent(AlarmClock.ACTION_SHOW_ALARMS)),
            category(Intent.CATEGORY_APP_GALLERY),
            category(Intent.CATEGORY_APP_MAPS),
        ),
    )
}
